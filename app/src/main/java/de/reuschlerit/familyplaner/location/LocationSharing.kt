package de.reuschlerit.familyplaner.location

import android.Manifest
import android.annotation.SuppressLint
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import de.reuschlerit.familyplaner.Notifications
import de.reuschlerit.familyplaner.data.ApiClient
import de.reuschlerit.familyplaner.data.SessionStore
import de.reuschlerit.familyplaner.data.SyncRepository
import de.reuschlerit.familyplaner.push.UnifiedPush
import de.reuschlerit.familyplaner.shared.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Standort teilen (Abschnitt 10): Entscheidet, ob der Dienst laufen soll, puffert Punkte ohne Netz
 * und sendet sie an den eigenen Server.
 */
@Singleton
class LocationSharing @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: ApiClient,
    private val store: SessionStore,
) {
    private val prefs = context.getSharedPreferences("location_sharing", Context.MODE_PRIVATE)
    private val uploadMutex = Mutex()

    /** Vom Server zuletzt gemeldet: Soll dieses Mitglied teilen? */
    var sharingEnabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        private set(v) = prefs.edit().putBoolean("enabled", v).apply()

    var lastUpload: Long
        get() = prefs.getLong("last_upload", 0)
        set(v) = prefs.edit().putLong("last_upload", v).apply()

    fun hasForegroundPermission() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun hasBackgroundPermission() = Build.VERSION.SDK_INT < 29 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun isIgnoringBatteryOptimizations(): Boolean =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    /** Einstellungen vom Server holen und den Dienst passend starten oder beenden. */
    suspend fun refresh() {
        val me = store.session.value?.memberId ?: return stop()
        runCatching { api.locationSettings() }.onSuccess { list ->
            val mine = list.firstOrNull { it.memberId == me }
            sharingEnabled = mine != null && mine.sharing && (mine.pausedUntil ?: 0) <= System.currentTimeMillis()
        }
        ensureRunning()
    }

    fun ensureRunning() {
        if (store.session.value != null && sharingEnabled && hasForegroundPermission()) start() else stop()
    }

    private fun start() {
        runCatching { ContextCompat.startForegroundService(context, Intent(context, LocationService::class.java)) }
    }

    fun stop() {
        context.stopService(Intent(context, LocationService::class.java))
    }

    // ---------- Puffer ----------

    private val listSer = ListSerializer(LocationPoint.serializer())

    private fun queued(): List<LocationPoint> =
        prefs.getString("queue", null)?.let { runCatching { FamilyJson.decodeFromString(listSer, it) }.getOrNull() } ?: emptyList()

    private fun setQueue(points: List<LocationPoint>) =
        prefs.edit().putString("queue", FamilyJson.encodeToString(listSer, points.takeLast(500))).apply()

    /** Punkt merken und (wenn möglich) alles Gepufferte senden. */
    suspend fun submit(point: LocationPoint?) = uploadMutex.withLock {
        val all = queued() + listOfNotNull(point)
        if (all.isEmpty()) return@withLock
        setQueue(all)
        runCatching { api.reportLocation(all) }.onSuccess { res ->
            setQueue(emptyList())
            lastUpload = System.currentTimeMillis()
            if (!res.sharing) {
                sharingEnabled = false
                stop()
            }
        }
    }

    fun battery(): Pair<Int?, Boolean> {
        val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null to false
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else null
        return pct to (status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL)
    }

    /** Aktuelle Position einmalig bestimmen (z. B. für SOS), höchstens [timeoutMs] warten. */
    @SuppressLint("MissingPermission")
    suspend fun currentLocation(timeoutMs: Long = 8_000): Location? {
        if (!hasForegroundPermission()) return null
        val lm = context.getSystemService(LocationManager::class.java)
        val provider = bestProvider(lm) ?: return lastKnown(lm)
        val fix = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val signal = androidx.core.os.CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                LocationManagerCompat.getCurrentLocation(lm, provider, signal, Executors.newSingleThreadExecutor()) { cont.resume(it) }
            }
        }
        return fix ?: lastKnown(lm)
    }

    @SuppressLint("MissingPermission")
    fun lastKnown(lm: LocationManager = context.getSystemService(LocationManager::class.java)): Location? =
        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, "fused")
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }

    companion object {
        /** Fused (Google-Dienste) wenn vorhanden, sonst GPS bzw. Netzwerk – funktioniert auch ohne Google. */
        fun bestProvider(lm: LocationManager): String? = when {
            Build.VERSION.SDK_INT >= 31 && lm.hasProvider(LocationManager.FUSED_PROVIDER) -> LocationManager.FUSED_PROVIDER
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            else -> null
        }
    }
}

/**
 * Vordergrund-Dienst mit dauerhaftem Hinweis „Standort wird mit der Familie geteilt“.
 * Akkuschonend: in Bewegung höchstens alle 5 Minuten senden, im Stillstand alle 15 Minuten.
 * Sicherheitszonen werden auch auf dem Gerät geprüft: Beim Betreten/Verlassen wird sofort gesendet.
 */
@AndroidEntryPoint
class LocationService : Service(), LocationListener {
    @Inject lateinit var sharing: LocationSharing
    @Inject lateinit var sync: SyncRepository
    @Inject lateinit var store: SessionStore

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val handler = Handler(Looper.getMainLooper())
    private var lastSent: Location? = null
    private var lastSentAt = 0L
    @Volatile private var zoneState = mapOf<String, Boolean>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        val ok = runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, Notifications.locationServiceNotification(this), type)
        }.isSuccess
        if (!ok || !sharing.hasForegroundPermission()) {
            stopSelf()
            return START_NOT_STICKY
        }
        requestUpdates()
        handler.removeCallbacks(heartbeat)
        handler.postDelayed(heartbeat, STILL_INTERVAL)
        return START_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun requestUpdates() {
        val lm = getSystemService(LocationManager::class.java)
        runCatching { lm.removeUpdates(this) }
        val provider = LocationSharing.bestProvider(lm) ?: return
        // Alle 60 s bzw. ab 25 m Bewegung eine Messung; gesendet wird gedrosselt (siehe onLocationChanged).
        runCatching { lm.requestLocationUpdates(provider, 60_000L, 25f, this, Looper.getMainLooper()) }
        if (provider != LocationManager.NETWORK_PROVIDER && lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
            runCatching { lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 120_000L, 50f, this, Looper.getMainLooper()) }
        }
    }

    /** Auch im Stillstand regelmäßig ein Lebenszeichen (sonst meldet der Server „Funkstille“). */
    private val heartbeat = object : Runnable {
        override fun run() {
            scope.launch {
                if (System.currentTimeMillis() - lastSentAt >= STILL_INTERVAL - 30_000) {
                    sharing.currentLocation()?.let { send(it) } ?: sharing.submit(null)
                }
            }
            handler.postDelayed(this, STILL_INTERVAL)
        }
    }

    override fun onLocationChanged(location: Location) {
        if (location.hasAccuracy() && location.accuracy > 500) return
        scope.launch {
            val now = System.currentTimeMillis()
            val moved = lastSent?.distanceTo(location)?.let { it > 100 } ?: true
            val zoneChanged = checkZones(location)
            val due = when {
                zoneChanged -> true
                moved -> now - lastSentAt >= MOVING_INTERVAL
                else -> now - lastSentAt >= STILL_INTERVAL
            }
            if (due) send(location)
        }
    }

    private suspend fun send(location: Location) {
        lastSent = location
        lastSentAt = System.currentTimeMillis()
        val (battery, charging) = sharing.battery()
        sharing.submit(
            LocationPoint(location.latitude, location.longitude, if (location.hasAccuracy()) location.accuracy else null, battery, charging, location.time.takeIf { it > 0 } ?: lastSentAt),
        )
    }

    /** Zonen auf dem Gerät prüfen (ohne Google-Dienste). Liefert true, wenn sich ein Zustand geändert hat. */
    private suspend fun checkZones(location: Location): Boolean {
        val me = store.session.value?.memberId ?: return false
        val zones = runCatching { sync.items(RecordTypes.ZONE, ZoneData.serializer()) }.getOrDefault(emptyList())
            .filter { me in it.data.rules }
        val now = zones.associate { it.id to it.data.contains(location.latitude, location.longitude) }
        val changed = zoneState.isNotEmpty() && now.any { (id, inside) -> zoneState[id] != null && zoneState[id] != inside }
        zoneState = now
        return changed
    }

    override fun onProviderEnabled(provider: String) = Unit
    override fun onProviderDisabled(provider: String) = Unit
    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit

    override fun onDestroy() {
        handler.removeCallbacks(heartbeat)
        runCatching { getSystemService(LocationManager::class.java).removeUpdates(this) }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val NOTIFICATION_ID = 4712
        const val MOVING_INTERVAL = 5 * 60_000L
        const val STILL_INTERVAL = 15 * 60_000L
    }
}

/** Nach dem Neustart des Handys bzw. nach einem App-Update: Standort-Teilen und Push wieder aufnehmen (11.1). */
@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {
    @Inject lateinit var sharing: LocationSharing
    @Inject lateinit var store: SessionStore

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (store.session.value == null) return
        if (store.session.value?.gamesOnly == true) { de.reuschlerit.familyplaner.SyncWorker.schedulePeriodic(context); return } // Spiele-Tablet
        // Hintergrund-Start eines Standort-Dienstes erlaubt Android nur mit Hintergrund-Berechtigung.
        if (sharing.hasBackgroundPermission()) sharing.ensureRunning()
        UnifiedPush.register(context)
        de.reuschlerit.familyplaner.push.LiveService.ensure(context)
        de.reuschlerit.familyplaner.SyncWorker.schedulePeriodic(context)
        de.reuschlerit.familyplaner.automation.RoutineScheduler.restore(context)
        de.reuschlerit.familyplaner.kiosk.ScreenPower.restore(context)
        // 0.19.8: Infoscreen nach einem Update wieder nach vorn holen
        if (de.reuschlerit.familyplaner.kiosk.ScreenPower.isInfoscreen(context)) {
            if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) de.reuschlerit.familyplaner.kiosk.RemoteControl.bringToFront(context, null)
            else if (de.reuschlerit.familyplaner.kiosk.Kiosk.mustKeepHome(context)) de.reuschlerit.familyplaner.kiosk.RemoteControl.openAfterBoot(context)
        }
    }
}
