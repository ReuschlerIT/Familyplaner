package de.reuschlerit.familyplaner.call

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import de.reuschlerit.familyplaner.shared.Calls

/**
 * Klingelton und Vibration für eingehende App-Anrufe – wie beim normalen Telefon:
 * Klingeln = Ton + Vibration, Vibrieren = nur Vibration, Lautlos = nichts.
 * Läuft selbst (nicht über den Benachrichtigungskanal), damit es zuverlässig und durchgehend klingelt.
 */
object CallRinger {
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private val main = Handler(Looper.getMainLooper())
    private val timeout = Runnable { stopNow() }

    @Synchronized
    fun start(context: Context) {
        stopNow()
        val app = context.applicationContext
        val am = app.getSystemService(AudioManager::class.java)
        // „Bitte nicht stören“ an, Familyplaner-Anrufe aber als Ausnahme erlaubt: Der Klingelton-Kanal ist dann
        // vom System stummgeschaltet, deshalb über den Wecker-Kanal klingeln (den lässt „Bitte nicht stören“ meist durch).
        val dndBypass = CallNotifier.bypassesDnd(app)
        val mode = if (dndBypass) AudioManager.RINGER_MODE_NORMAL else am.ringerMode
        val usage = if (dndBypass) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_NOTIFICATION_RINGTONE
        val volumeOk = if (dndBypass) am.getStreamVolume(AudioManager.STREAM_ALARM) > 0 else am.getStreamVolume(AudioManager.STREAM_RING) > 0
        if (mode == AudioManager.RINGER_MODE_NORMAL && volumeOk) {
            player = runCatching {
                val uri = RingtoneManager.getActualDefaultRingtoneUri(app, RingtoneManager.TYPE_RINGTONE)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(usage)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                    setDataSource(app, uri)
                    isLooping = true
                    prepare()
                    start()
                }
            }.getOrNull()
        }
        if (mode != AudioManager.RINGER_MODE_SILENT) {
            val v = if (Build.VERSION.SDK_INT >= 31) app.getSystemService(VibratorManager::class.java).defaultVibrator
                else @Suppress("DEPRECATION") app.getSystemService(Vibrator::class.java)
            if (v != null && v.hasVibrator()) {
                val effect = VibrationEffect.createWaveform(longArrayOf(0, 900, 700), 1)
                runCatching {
                    if (Build.VERSION.SDK_INT >= 33) v.vibrate(effect, VibrationAttributes.createForUsage(if (dndBypass) VibrationAttributes.USAGE_ALARM else VibrationAttributes.USAGE_RINGTONE))
                    else @Suppress("DEPRECATION") v.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build())
                }
                vibrator = v
            }
        }
        main.postDelayed(timeout, Calls.RING_TIMEOUT_MS + 5_000)
    }

    @Synchronized
    fun stop() = stopNow()

    private fun stopNow() {
        main.removeCallbacks(timeout)
        player?.runCatching { stop(); release() }
        player = null
        vibrator?.runCatching { cancel() }
        vibrator = null
    }

    val ringing: Boolean get() = player != null || vibrator != null
}
