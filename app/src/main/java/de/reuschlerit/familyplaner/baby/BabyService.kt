package de.reuschlerit.familyplaner.baby

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import de.reuschlerit.familyplaner.R
import de.reuschlerit.familyplaner.call.CallNotifier
import de.reuschlerit.familyplaner.shared.BabyState
import javax.inject.Inject

/** Hält das Babyfon bei ausgeschaltetem Bildschirm am Laufen – am Babygerät (Mikrofon, Kamera) und am Elterngerät (Ton). */
@AndroidEntryPoint
class BabyService : Service() {
    @Inject lateinit var station: BabyStation
    @Inject lateinit var rooms: BabyRooms
    private var cpu: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Von Android nach dem Beenden neu gestartet: Am Elterngerät weiter zuhören
        if (intent == null) rooms.resume()
        val baby = station.active
        val type = if (Build.VERSION.SDK_INT < 30) 0 else if (baby) {
            // Kamera gleich mit anmelden: Später, bei ausgeschaltetem Bildschirm, erlaubt Android das nicht mehr
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                (if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA else 0)
        } else ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        val ok = runCatching { ServiceCompat.startForeground(this, BabyNotifier.ID_RUNNING, BabyNotifier.running(this, station, rooms), type) }
            .onFailure { android.util.Log.w("FpBaby", "Dienst startet nicht: ${it.message}") }.isSuccess
        if (!ok || !(baby || rooms.active)) { stopSelf(); return START_NOT_STICKY }
        if (cpu == null) {
            running = true
            quietDevice = baby
            cpu = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "familyplaner:babyfon").also { it.acquire(24 * 3600_000L) }
            @Suppress("DEPRECATION")
            wifi = applicationContext.getSystemService(WifiManager::class.java).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "familyplaner:babyfon").also { it.acquire() }
        }
        return if (baby) START_NOT_STICKY else START_STICKY
    }

    override fun onDestroy() {
        running = false
        quietDevice = false
        runCatching { cpu?.release() }; cpu = null
        runCatching { wifi?.release() }; wifi = null
        super.onDestroy()
    }

    companion object {
        /** Läuft auf diesem Gerät gerade ein Babyfon (egal auf welcher Seite)? */
        @Volatile var running = false
            private set
        /** Steht dieses Gerät gerade beim Baby? Dann darf hier nichts klingeln. */
        @Volatile var quietDevice = false
            private set

        fun start(context: Context) {
            val i = Intent(context, BabyService::class.java)
            runCatching { if (running) context.startService(i) else ContextCompat.startForegroundService(context, i) }
        }

        fun stop(context: Context) { runCatching { context.stopService(Intent(context, BabyService::class.java)) } }
    }
}

object BabyNotifier {
    const val ID_RUNNING = 4951
    private const val ID_NOISE = 4952
    private const val ID_ALARM = 4953
    private const val ID_INFO = 4954
    private const val RUNNING = "babyfon_running"
    /** Bis 0.32.1 vibrierte dieser Kanal selbst; Android lässt das nachträglich nicht ändern, deshalb ein neuer. */
    private const val OLD_NOISE = "babyfon_noise"
    private const val NOISE = "babyfon_noise_2"
    private const val ALARM = "babyfon_alarm"

    private fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)

    private fun channels(c: Context) {
        nm(c).deleteNotificationChannel(OLD_NOISE)
        nm(c).createNotificationChannel(NotificationChannel(RUNNING, "Babyfon läuft", NotificationManager.IMPORTANCE_LOW).apply { setSound(null, null); setShowBadge(false) })
        nm(c).createNotificationChannel(NotificationChannel(NOISE, "Babyfon: Geräusch", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Wenn das Babyfon etwas hört. Vibration und Piepton stellst du im Babyfon ein."
            setSound(null, null); enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        })
        nm(c).createNotificationChannel(NotificationChannel(ALARM, "Babyfon: Verbindung und Akku", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Verbindung abgerissen, Akku fast leer oder Mikrofon stumm"
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            enableVibration(true); vibrationPattern = longArrayOf(0, 800, 300, 800, 300, 800)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        })
    }

    /** Jeder Raum hat eigene Meldungen, damit sie sich nicht gegenseitig ersetzen. */
    private fun tag(room: Int) = "babyfon_$room"

    private fun open(c: Context, code: Int, wake: Boolean = false, room: Int = 0) =
        PendingIntent.getActivity(c, code + room * 100, BabyActivity.intent(c, wake, room = room), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun running(c: Context, station: BabyStation, rooms: BabyRooms): Notification {
        channels(c)
        val text = if (station.active) (if (station.state.value.state == BabyState.PAUSED) "Pause" else "Hört zu – dieses Gerät ist stumm")
            else rooms.all.value.filter { it.active }.map { it.state.value }.let { l ->
                val s = l.firstOrNull() ?: BabyListener.State()
                val ok = l.filter { it.route != null && it.status?.state == BabyState.RUNNING }
                when {
                    l.size > 1 && ok.size == l.size -> "${l.size} Räume verbunden: " + l.joinToString { it.babyName }
                    l.size > 1 -> "${ok.size} von ${l.size} Räumen verbunden"
                    s.run == BabyListener.Run.PAUSED -> "Pause"
                    s.route == null -> "Wartet auf das Babygerät …"
                    s.status?.state == BabyState.RUNNING -> "Verbunden über ${s.route.label}"
                    else -> "Babygerät ist noch nicht gestartet"
                }
            }
        return NotificationCompat.Builder(c, RUNNING).setSmallIcon(R.drawable.ic_notification).setContentTitle("🌙 Babyfon").setContentText(text)
            .setOngoing(true).setSilent(true).setShowWhen(false).setContentIntent(open(c, 4951))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE).build()
    }

    private fun post(c: Context, room: Int, id: Int, b: NotificationCompat.Builder) { runCatching { nm(c).notify(tag(room), id, b.build()) } }

    /** Geräusch: vibrieren und – wenn gewünscht – die Ansicht mit der Kamera öffnen, auch über dem Sperrbildschirm. */
    fun noise(c: Context, room: Int, name: String, openCamera: Boolean) {
        channels(c)
        val pi = open(c, 4952, wake = true, room = room)
        val direct = openCamera && CallNotifier.canOpenDirectly(c)
        post(c, room, ID_NOISE, NotificationCompat.Builder(c, NOISE).setSmallIcon(R.drawable.ic_notification).setContentTitle("👶 Geräusch: $name")
            .setContentText(if (openCamera) "Antippen und nachsehen" else "Das Babyfon hat etwas gehört").setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setAutoCancel(true).setTimeoutAfter(120_000).setContentIntent(pi)
            .apply { if (openCamera) setFullScreenIntent(pi, true) })
        if (direct) runCatching { c.startActivity(BabyActivity.intent(c, true, room = room)) }
    }

    fun alarm(c: Context, room: Int, title: String, text: String) {
        channels(c)
        post(c, room, ID_ALARM, NotificationCompat.Builder(c, ALARM).setSmallIcon(R.drawable.ic_notification).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setAutoCancel(true).setContentIntent(open(c, 4953, room = room)))
    }

    fun info(c: Context, room: Int, title: String, text: String) {
        channels(c)
        post(c, room, ID_INFO, NotificationCompat.Builder(c, NOISE).setSmallIcon(R.drawable.ic_notification).setContentTitle(title).setContentText(text)
            .setAutoCancel(true).setContentIntent(open(c, 4954, room = room)))
    }

    fun cancelNoise(c: Context, room: Int) = nm(c).cancel(tag(room), ID_NOISE)
    fun cancelAlarm(c: Context, room: Int) = nm(c).cancel(tag(room), ID_ALARM)
    fun clear(c: Context, room: Int) { cancelNoise(c, room); cancelAlarm(c, room); nm(c).cancel(tag(room), ID_INFO) }
}
