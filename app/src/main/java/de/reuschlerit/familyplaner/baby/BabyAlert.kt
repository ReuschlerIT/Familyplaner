package de.reuschlerit.familyplaner.baby

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 0.33.0: Kurzes Zeichen am Elterngerät, wenn das Babyfon etwas hört: Vibration und Piepton, getrennt schaltbar.
 * Beides läuft als Wecker, damit es auch bei stumm geschaltetem Handy ankommt.
 */
object BabyAlert {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun vibrate(c: Context) {
        val v = c.getSystemService(Vibrator::class.java) ?: return
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400), -1)
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
            else @Suppress("DEPRECATION") v.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
    }

    fun beep() {
        scope.launch {
            val t = runCatching { ToneGenerator(AudioManager.STREAM_ALARM, 90) }.getOrNull() ?: return@launch
            try { t.startTone(ToneGenerator.TONE_PROP_BEEP2, 400); delay(600) } finally { t.release() }
        }
    }
}
