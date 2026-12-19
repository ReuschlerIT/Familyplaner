package de.reuschlerit.familyplaner.push

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import de.reuschlerit.familyplaner.MainActivity
import de.reuschlerit.familyplaner.R
import de.reuschlerit.familyplaner.data.SyncRepository
import javax.inject.Inject

/**
 * Dauerverbindung zum Familien-Server, auch wenn die App geschlossen oder das Handy gesperrt ist.
 * So kommen App-Anrufe, Chats und SOS sofort an – auch ohne ntfy oder wenn ntfy vom Handy schlafen gelegt wird.
 * Android verlangt dafür eine dauerhafte (stumme) Benachrichtigung.
 */
@AndroidEntryPoint
class LiveService : Service() {
    @Inject lateinit var sync: SyncRepository

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 0.16.2: Android verlangt startForeground() nach jedem startForegroundService() – auch wenn der Dienst
        // gleich wieder endet. Sonst stürzt die App ab (ForegroundServiceDidNotStartInTimeException, Infoscreen).
        val ok = runCatching {
            val type = when {
                Build.VERSION.SDK_INT >= 34 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING
                Build.VERSION.SDK_INT >= 29 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                else -> 0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(this), type)
        }.isSuccess
        if (!ok || intent?.action == ACTION_STOP || !enabled(this)) {
            if (ok) ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        sync.setKeepAlive(true)
        return START_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Nur bei „dataSync“ (Android 15) gibt es eine Zeitgrenze; dann beendet Android den Dienst.
        stopSelf()
    }

    override fun onDestroy() {
        sync.setKeepAlive(false)
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "live_connection"
        private const val NOTIFICATION_ID = 4901
        private const val ACTION_STOP = "de.reuschlerit.familyplaner.LIVE_STOP"
        private const val PREFS = "live_connection"

        /** Dauerverbindung gewünscht? (Standard an) */
        fun enabled(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enabled", true)

        fun setEnabled(context: Context, on: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", on).apply()
            if (on) ensure(context, foreground = true) else stop(context)
        }

        @Volatile private var pending = false

        /**
         * Dienst starten, falls gewünscht. Aus dem Hintergrund erlaubt Android das nicht immer; dann beim nächsten Öffnen.
         * 0.16.2: erst, wenn der Haupt-Thread frei ist. Android gibt dem Dienst ab startForegroundService() nur
         * 10 Sekunden; auf langsamen Tablets dauert allein der App-Start länger (Absturz am Infoscreen).
         * Ist die App sichtbar ([foreground]), genügt startService() – ganz ohne diese Frist.
         */
        fun ensure(context: Context, foreground: Boolean = false) {
            if (!enabled(context) || pending) return
            val app = context.applicationContext
            val start = {
                pending = false
                val i = Intent(app, LiveService::class.java)
                runCatching { if (foreground) app.startService(i) else ContextCompat.startForegroundService(app, i) }
                    .recoverCatching { ContextCompat.startForegroundService(app, i) }
                    .onFailure { android.util.Log.i("FpLive", "Dauerverbindung jetzt nicht startbar: ${it.message}") }
            }
            val main = android.os.Looper.getMainLooper()
            pending = true
            if (android.os.Looper.myLooper() == main) {
                android.os.Looper.myQueue().addIdleHandler { start(); false }
            } else {
                android.os.Handler(main).post { android.os.Looper.myQueue().addIdleHandler { start(); false } }
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, LiveService::class.java)) }
        }

        private fun notification(context: Context): Notification {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Verbindung für Anrufe", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Hält die Verbindung zum Familien-Server, damit Anrufe und Nachrichten sofort ankommen. Kann ausgeblendet werden."
                setShowBadge(false)
                setSound(null, null)
            })
            val open = PendingIntent.getActivity(context, 4901, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            return NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Bereit für Anrufe")
                .setContentText("Verbunden mit dem Familien-Server")
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setOngoing(true)
                .setSilent(true)
                .setShowWhen(false)
                .setContentIntent(open)
                .build()
        }
    }
}
