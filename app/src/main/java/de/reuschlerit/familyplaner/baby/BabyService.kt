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
    @Inject lateinit var listener: BabyListener
    private var cpu: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Von Android nach dem Beenden neu gestartet: Am Elterngerät weiter zuhören
        if (intent == null && listener.store.role == BabyRole.PARENT && listener.store.listening && !listener.active) listener.start()
        val baby = station.active
        val type = if (Build.VERSION.SDK_INT < 30) 0 else if (baby) {
            // Kamera gleich mit anmelden: Später, bei ausgeschaltetem Bildschirm, erlaubt Android das nicht mehr
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                (if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA else 0)
        } else ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        val ok = runCatching { ServiceCompat.startForeground(this, BabyNotifier.ID_RUNNING, BabyNotifier.running(this, station, listener), type) }
            .onFailure { android.util.Log.w("FpBaby", "Dienst startet nicht: ${it.message}") }.isSuccess
        if (!ok || !(baby || listener.active)) { stopSelf(); return START_NOT_STICKY }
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

        fun start(context: Context, onlyIfRunning: Boolean = false) {
            if (onlyIfRunning && !running) return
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
    private const val NOISE = "babyfon_noise"
    private const val ALARM = "babyfon_alarm"

    private fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)

    private fun channels(c: Context) {
        nm(c).createNotificationChannel(NotificationChannel(RUNNING, "Babyfon läuft", NotificationManager.IMPORTANCE_LOW).apply { setSound(null, null); setShowBadge(false) })
        nm(c).createNotificationChannel(NotificationChannel(NOISE, "Babyfon: Geräusch", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Wenn das Babyfon etwas hört. Den Ton spielt die App selbst ab, deshalb nur Vibration."
            setSound(null, null); enableVibration(true); vibrationPattern = longArrayOf(0, 400, 200, 400)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        })
        nm(c).createNotificationChannel(NotificationChannel(ALARM, "Babyfon: Verbindung und Akku", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Verbindung abgerissen, Akku fast leer oder Mikrofon stumm"
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            enableVibration(true); vibrationPattern = longArrayOf(0, 800, 300, 800, 300, 800)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        })
    }

    private fun open(c: Context, code: Int, wake: Boolean = false) =
        PendingIntent.getActivity(c, code, BabyActivity.intent(c, wake), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun running(c: Context, station: BabyStation, listener: BabyListener): Notification {
        channels(c)
        val text = if (station.active) (if (station.state.value.state == BabyState.PAUSED) "Pause" else "Hört zu – dieses Gerät ist stumm")
            else listener.state.value.let { s ->
                when {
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

    private fun post(c: Context, id: Int, b: NotificationCompat.Builder) { runCatching { nm(c).notify(id, b.build()) } }

    /** Geräusch: vibrieren und – wenn gewünscht – die Ansicht mit der Kamera öffnen, auch über dem Sperrbildschirm. */
    fun noise(c: Context, name: String, openCamera: Boolean) {
        channels(c)
        val pi = open(c, 4952, wake = true)
        val direct = openCamera && CallNotifier.canOpenDirectly(c)
        post(c, ID_NOISE, NotificationCompat.Builder(c, NOISE).setSmallIcon(R.drawable.ic_notification).setContentTitle("👶 Geräusch im Kinderzimmer")
            .setContentText(if (openCamera) "Antippen und nachsehen" else name).setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setAutoCancel(true).setTimeoutAfter(120_000).setContentIntent(pi)
            .apply { if (openCamera) setFullScreenIntent(pi, true) })
        if (direct) runCatching { c.startActivity(BabyActivity.intent(c, true)) }
    }

    fun alarm(c: Context, title: String, text: String) {
        channels(c)
        post(c, ID_ALARM, NotificationCompat.Builder(c, ALARM).setSmallIcon(R.drawable.ic_notification).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setAutoCancel(true).setContentIntent(open(c, 4953)))
    }

    fun info(c: Context, title: String, text: String) {
        channels(c)
        post(c, ID_INFO, NotificationCompat.Builder(c, NOISE).setSmallIcon(R.drawable.ic_notification).setContentTitle(title).setContentText(text)
            .setAutoCancel(true).setContentIntent(open(c, 4954)))
    }

    fun cancelNoise(c: Context) = nm(c).cancel(ID_NOISE)
    fun cancelAlarm(c: Context) = nm(c).cancel(ID_ALARM)
    fun clear(c: Context) { cancelNoise(c); cancelAlarm(c); nm(c).cancel(ID_INFO) }
}
