package de.reuschlerit.familyplaner.kiosk

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import de.reuschlerit.familyplaner.shared.InfoscreenConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * 0.19.7: Display des Infoscreens aus- und einschalten – auf Befehl der Eltern oder zu festen Zeiten (Nachtmodus).
 *
 * Mit Geräteverwaltung geht der Bildschirm sofort aus. Ohne sie zeigt der Infoscreen Schwarz bei kleinster Helligkeit
 * und lässt den Bildschirm nicht mehr wach: Android schaltet ihn dann nach seiner eigenen Wartezeit aus.
 * Die Verbindung zum Server bleibt bestehen, deshalb kommt „Display an“ auch bei ausgeschaltetem Bildschirm an.
 */
object ScreenPower {
    private const val PREFS = "screen_power"
    /** So lange bleibt das Display nach Antippen oder der Einschalttaste an. */
    private const val PEEK_MS = 2 * 60_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _off = MutableStateFlow(false)
    val off: StateFlow<Boolean> = _off.asStateFlow()

    /** Ist der Infoscreen gerade sichtbar? Feste Zeiten schalten nur dann den Bildschirm aus. */
    @Volatile var visible = false
    private var awakeUntil = 0L
    private var started = false

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun times(c: Context) = prefs(c).let { InfoscreenConfig(screenOffFrom = it.getInt("from", -1), screenOffTo = it.getInt("to", -1)) }

    /** Vom Infoscreen aufgerufen, sobald seine Einstellungen da sind oder sich ändern. */
    fun configure(c: Context, cfg: InfoscreenConfig) {
        prefs(c).edit().putBoolean("active", true).putInt("from", cfg.screenOffFrom).putInt("to", cfg.screenOffTo).apply()
        start(c)
    }

    /** Ist dieses Gerät ein Infoscreen? */
    fun isInfoscreen(c: Context) = Kiosk.isInfoscreen(c)

    /** Nach einem Neustart des Geräts weitermachen. */
    fun restore(c: Context) { if (prefs(c).getBoolean("active", false)) start(c) }

    /** Gerät ist kein Infoscreen mehr. Liefert true, wenn etwas zurückzunehmen war. */
    fun stop(c: Context): Boolean {
        if (!prefs(c).getBoolean("active", false)) return false
        prefs(c).edit().clear().apply()
        c.getSystemService(AlarmManager::class.java).cancel(alarm(c))
        _off.value = false
        return true
    }

    fun command(c: Context, off: Boolean) = scope.launch {
        prefs(c).edit().putBoolean("active", true).putBoolean("manualOff", off).putLong("manualAt", System.currentTimeMillis()).apply()
        awakeUntil = 0
        start(c)
        if (!off) wake(c)
        else if (Kiosk.canLock(c)) Kiosk.lockNow(c)
        // Ohne Geräteverwaltung muss der Infoscreen vorne sein, damit er dunkel werden kann
        else if (!visible && isScreenOn(c) && RemoteControl.canStartFromBackground(c)) RemoteControl.bringToFront(c, null)
    }

    /** Angetippt oder Einschalttaste gedrückt: kurz zeigen, danach geht das Display wieder aus. */
    fun peek(c: Context) { awakeUntil = System.currentTimeMillis() + PEEK_MS; tick(c) }

    private fun start(c: Context) {
        val app = c.applicationContext
        if (!started) {
            started = true
            ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) { if (_off.value) peek(app) }
            }, IntentFilter(Intent.ACTION_SCREEN_ON), ContextCompat.RECEIVER_NOT_EXPORTED)
            scope.launch { while (true) { delay(10_000); if (prefs(app).getBoolean("active", false)) tick(app) } }
        }
        tick(app)
        schedule(app)
    }

    /** Soll-Zustand berechnen und bei einem Wechsel anwenden. */
    fun tick(c: Context) {
        val p = prefs(c)
        val now = System.currentTimeMillis()
        val manual = if (p.contains("manualOff")) p.getBoolean("manualOff", false) else null
        val want = now >= awakeUntil && times(c).isScreenOff(now, ZoneId.systemDefault(), manual, p.getLong("manualAt", 0))
        if (want == _off.value) return
        _off.value = want
        if (!want) wake(c) else if (visible && Kiosk.canLock(c)) Kiosk.lockNow(c)
    }

    private fun isScreenOn(c: Context) = c.getSystemService(PowerManager::class.java).isInteractive

    private fun wake(c: Context) {
        if (isScreenOn(c)) return
        @Suppress("DEPRECATION")
        val flags = PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE
        runCatching { c.getSystemService(PowerManager::class.java).newWakeLock(flags, "familyplaner:infoscreen").acquire(15_000) }
    }

    private fun alarm(c: Context) = PendingIntent.getBroadcast(c, 4921, Intent(c, ScreenPowerReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Wecker für den nächsten Wechsel – auch wenn das Gerät schläft. */
    internal fun schedule(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java)
        val at = times(c).nextScreenSwitch(System.currentTimeMillis(), ZoneId.systemDefault())
        if (at == null) { am.cancel(alarm(c)); return }
        runCatching {
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm(c))
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm(c))
        }
    }
}

class ScreenPowerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = ScreenPower.restore(context)
}
