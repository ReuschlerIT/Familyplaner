package de.reuschlerit.familyplaner.guard

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import androidx.core.app.NotificationCompat
import de.reuschlerit.familyplaner.R

/**
 * Bedienungshilfe „Familyplaner Kinderschutz“: meldet nur, welche App gerade im Vordergrund ist
 * (keine Bildschirminhalte, keine Texteingaben). Auf Wunsch der Eltern sperrt sie die Lautstärketasten (0.24.0). Damit greifen Sperren und Bildschirmzeit sofort.
 */
class GuardAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        GuardEngine.service = this
        KeyLock.applyVolume()
        GuardEngine.refreshProtection()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        // 0.24.0: Ausschaltmenü geöffnet (Geräte ohne Fixierung) – schließen und nach der Eltern-PIN fragen
        if (KeyLock.onWindow(this, pkg, event.className?.toString(), event.text?.joinToString(" "))) return
        // Nur ganze Fenster (Apps), keine Einblendungen wie Toasts
        if (event.className?.toString()?.startsWith("android.widget.") == true) return
        runCatching { GuardEngine.onForeground(pkg) }
    }

    /** 0.24.0: nur eingeschaltet, solange „Lautstärketasten nur mit PIN“ gilt; andere Tasten gehen unverändert weiter. */
    override fun onKeyEvent(event: android.view.KeyEvent): Boolean = KeyLock.onKey(this, event)

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        if (GuardEngine.service === this) GuardEngine.service = null
        GuardEngine.refreshProtection()
        return super.onUnbind(intent)
    }
}

/** „Klingeln lassen“: 30 Sekunden laut (auch bei lautlos), z. B. um das Handy zu finden. */
object GuardRing {
    private const val ID = 4903
    private var player: MediaPlayer? = null
    private val handler = Handler(Looper.getMainLooper())

    fun start(context: Context, from: String) {
        stop(context)
        val am = context.getSystemService(AudioManager::class.java)
        runCatching { am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0) }
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                setDataSource(context, uri)
                isLooping = true
                prepare()
                start()
            }
        }.getOrNull()
        val stop = PendingIntent.getBroadcast(context, ID, Intent(context, GuardActionReceiver::class.java).setAction(GuardActionReceiver.STOP_RING),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, GuardEngine.CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("🔔 $from lässt dein Handy klingeln").setContentText("Antippen zum Ausschalten")
            .setContentIntent(stop).setDeleteIntent(stop).addAction(0, "Ausschalten", stop).setOngoing(true).build()
        runCatching { context.getSystemService(NotificationManager::class.java).notify(ID, n) }
        handler.postDelayed({ stop(context) }, 30_000)
    }

    fun stop(context: Context) {
        handler.removeCallbacksAndMessages(null)
        player?.runCatching { stop(); release() }
        player = null
        runCatching { context.getSystemService(NotificationManager::class.java).cancel(ID) }
    }
}

class GuardActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            STOP_RING -> GuardRing.stop(context)
            STOP_LIVE -> GuardLiveService.stop(context, "Am Kindgerät beendet.")
        }
    }

    companion object {
        const val STOP_RING = "de.reuschlerit.familyplaner.guard.STOP_RING"
        const val STOP_LIVE = "de.reuschlerit.familyplaner.guard.STOP_LIVE"
    }
}
