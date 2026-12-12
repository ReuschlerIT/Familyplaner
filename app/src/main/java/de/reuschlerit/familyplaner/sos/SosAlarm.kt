package de.reuschlerit.familyplaner.sos

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import de.reuschlerit.familyplaner.MainActivity
import de.reuschlerit.familyplaner.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.PI
import kotlin.math.sin

/**
 * Lauter SOS-Alarm auf dem Kindgerät. Der Ton wird von der App selbst erzeugt (Sirene, Rechteckwelle),
 * läuft über den Alarm-Kanal mit voller Lautstärke (auch bei lautlos gestelltem Handy) und endet erst,
 * wenn [stop] aufgerufen wird (kurzer Druck auf den SOS-Knopf). Läuft als Vordergrunddienst weiter,
 * auch während der Notruf-Anruf die App verdeckt.
 */
object SosAlarm {
    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active
    /** true = „Handy suchen“ (Klingelton, endet nach 3 Minuten oder mit „Gefunden“), false = SOS-Sirene. */
    private val _finding = MutableStateFlow(false)
    val finding: StateFlow<Boolean> = _finding
    /** Startzeit des laufenden Alarms (für die PIN-Pflicht nach 5 Sekunden). */
    @Volatile var startedAt: Long = 0L
        private set

    fun start(context: Context, find: Boolean = false, fromAlarm: Boolean = false) {
        // Läuft schon etwas: Suchton ändert nichts; SOS ersetzt einen laufenden Suchton.
        if (_active.value && (find || !_finding.value)) return
        _active.value = true
        _finding.value = find
        startedAt = System.currentTimeMillis()
        try {
            ContextCompat.startForegroundService(context, Intent(context, SosAlarmService::class.java).putExtra("find", find))
        } catch (e: Exception) {
            // Android verbietet Vordergrunddienste aus dem Hintergrund (z. B. nach einem Push-Weckruf).
            // Ausweg: einen exakten Wecker für „gleich“ stellen – dessen Empfänger darf den Dienst starten.
            _active.value = false
            _finding.value = false
            if (fromAlarm) fallbackNotification(context, find) else startViaAlarm(context, find)
        }
    }

    private fun startViaAlarm(context: Context, find: Boolean) {
        val am = context.getSystemService(android.app.AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(context, 4713, Intent(context, AlarmStartReceiver::class.java).putExtra("find", find),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (exact) {
            val show = PendingIntent.getActivity(context, 4714, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            runCatching { am.setAlarmClock(android.app.AlarmManager.AlarmClockInfo(System.currentTimeMillis() + 500, show), pi) }
                .onFailure { fallbackNotification(context, find) }
        } else fallbackNotification(context, find)
    }

    /** Letzter Ausweg: dringende Benachrichtigung mit Vollbild-Aufruf; beim Öffnen startet der Ton. */
    private fun fallbackNotification(context: Context, find: Boolean) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("find_urgent", "Handy suchen / SOS", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Weckt das Handy, wenn der Suchton nicht direkt starten kann"
            setSound(android.provider.Settings.System.DEFAULT_ALARM_ALERT_URI, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            enableVibration(true)
        })
        val open = PendingIntent.getActivity(context, 4715, Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(EXTRA_START_ALARM, if (find) "find" else "sos"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, "find_urgent")
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (find) "📳 Handy wird gesucht" else "SOS-Alarm")
            .setContentText("Tippen, um den Ton zu starten bzw. zu bestätigen.")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setFullScreenIntent(open, true)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        n.flags = n.flags or Notification.FLAG_INSISTENT
        runCatching { nm.notify(4716, n) }
    }

    const val EXTRA_START_ALARM = "start_alarm"

    fun stop(context: Context) {
        _active.value = false
        _finding.value = false
        context.stopService(Intent(context, SosAlarmService::class.java))
    }

    internal fun markStopped() { _active.value = false; _finding.value = false }
}

class SosAlarmService : Service() {
    private var track: AudioTrack? = null
    private var previousVolume = -1
    private var find = false
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val autoStop = Runnable { SosAlarm.stop(this) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { SosAlarm.stop(this); return START_NOT_STICKY }
        val newFind = intent?.getBooleanExtra("find", false) ?: false
        if (track != null && newFind != find) { track?.runCatching { stop(); release() }; track = null }
        find = newFind
        handler.removeCallbacks(autoStop)
        if (find) handler.postDelayed(autoStop, 3 * 60_000L)
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 29) startForeground(4712, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(4712, notification)
        if (track == null) startSound()
        startVibration()
        return START_NOT_STICKY
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "SOS-Alarm", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Wird angezeigt, solange der laute SOS-Alarm läuft"
            setSound(null, null)
        })
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val b = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFFC62828.toInt())
            .setOngoing(true)
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
        if (find) {
            val stop = PendingIntent.getService(this, 1, Intent(this, SosAlarmService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
            b.setContentTitle("📳 Handy wird gesucht").setContentText("Gefunden? Tippe auf „Ton aus“.")
                .addAction(0, "Ton aus", stop)
        } else {
            b.setContentTitle("SOS-Alarm läuft").setContentText("Zum Beenden in der App einmal kurz auf SOS drücken.")
        }
        return b.build()
    }

    /** Sirene: Rechteckwelle, die in 0,6 s von 650 auf 1600 Hz steigt und wieder fällt; endlos geschleift. */
    private fun startSound() {
        val am = getSystemService(AudioManager::class.java)
        if (previousVolume < 0) previousVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
        runCatching { am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0) }

        val rate = 44_100
        val samples = if (find) ringSamples(rate) else sirenSamples(rate)
        playLoop(samples, rate)
    }

    /** Suchton: zwei kurze helle Doppel-Pieptöne, dann Pause (gut zu orten, sehr laut). */
    private fun ringSamples(rate: Int): ShortArray {
        val total = (rate * 1.6).toInt()
        val out = ShortArray(total)
        val beeps = listOf(0.0 to 0.18, 0.25 to 0.43, 0.7 to 0.88, 0.95 to 1.13)
        var phase = 0.0
        for (i in 0 until total) {
            val t = i.toDouble() / rate
            val on = beeps.any { (a, e) -> t in a..e }
            val freq = if (beeps.indexOfFirst { (a, e) -> t in a..e } % 2 == 0) 1760.0 else 1318.5
            phase += 2 * PI * freq / rate
            if (phase > 2 * PI) phase -= 2 * PI
            out[i] = if (on) ((sin(phase) * 3).coerceIn(-1.0, 1.0) * Short.MAX_VALUE * 0.98).toInt().toShort() else 0
        }
        return out
    }

    private fun sirenSamples(rate: Int): ShortArray {
        val half = (rate * 0.6).toInt()
        val samples = ShortArray(half * 2)
        var phase = 0.0
        for (i in samples.indices) {
            val pos = if (i < half) i.toDouble() / half else 1.0 - (i - half).toDouble() / half
            val freq = 650.0 + (1600.0 - 650.0) * pos
            phase += 2 * PI * freq / rate
            if (phase > 2 * PI) phase -= 2 * PI
            // Rechteck mit leicht abgerundeten Flanken: sehr laut, aber ohne Übersteuerungs-Knacken
            val s = sin(phase)
            val v = (s * 4).coerceIn(-1.0, 1.0)
            samples[i] = (v * Short.MAX_VALUE * 0.98).toInt().toShort()
        }
        return samples
    }

    private fun playLoop(samples: ShortArray, rate: Int) {
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .setFlags(AudioAttributes.FLAG_AUDIBILITY_ENFORCED)
                .build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * 2)
            .build()
        t.write(samples, 0, samples.size)
        t.setLoopPoints(0, samples.size, -1)
        t.setVolume(AudioTrack.getMaxVolume())
        t.play()
        track = t
    }

    private fun vibrator(): Vibrator =
        if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java).defaultVibrator
        else @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)

    private fun startVibration() {
        runCatching { vibrator().vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 300), 0)) }
    }

    override fun onDestroy() {
        handler.removeCallbacks(autoStop)
        track?.runCatching { stop(); release() }
        track = null
        runCatching { vibrator().cancel() }
        if (previousVolume >= 0) runCatching {
            getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, previousVolume, 0)
        }
        SosAlarm.markStopped()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "sos_alarm"
        const val ACTION_STOP = "de.reuschlerit.familyplaner.ALARM_STOP"
    }
}

/** Empfänger des „Gleich“-Weckers aus [SosAlarm.start]; darf den Vordergrunddienst starten. */
class AlarmStartReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val find = intent.getBooleanExtra("find", false)
        runCatching { SosAlarm.start(context, find, fromAlarm = true) }
    }
}
