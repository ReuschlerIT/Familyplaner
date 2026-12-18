package de.reuschlerit.familyplaner.ui.components

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Kurzes Vibrieren als Rückmeldung (z. B. beim Schalten von Smart-Home-Geräten).
 * Nutzt den Vibrationsmotor direkt, damit es auch bei ausgeschaltetem „Tastenfeedback“ spürbar ist.
 * Geräte ohne Vibrationsmotor (viele Tablets) bleiben still.
 */
object Haptics {
    private fun vibrator(ctx: Context): Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= 31) (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        else @Suppress("DEPRECATION") (ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
    }.getOrNull()?.takeIf { it.hasVibrator() }

    private fun play(ctx: Context, predefined: Int?, pattern: LongArray) {
        val v = vibrator(ctx) ?: return
        runCatching {
            if (predefined != null && Build.VERSION.SDK_INT >= 29) v.vibrate(VibrationEffect.createPredefined(predefined))
            else if (pattern.size == 1) v.vibrate(VibrationEffect.createOneShot(pattern[0], VibrationEffect.DEFAULT_AMPLITUDE))
            else v.vibrate(VibrationEffect.createWaveform(pattern, -1))
        }
    }

    /** Sofort beim Antippen: kurzer Klick. */
    fun tap(ctx: Context) = play(ctx, if (Build.VERSION.SDK_INT >= 29) VibrationEffect.EFFECT_CLICK else null, longArrayOf(25))

    /** Gerät hat geschaltet: deutlicher Doppelklick. */
    fun success(ctx: Context) = play(ctx, if (Build.VERSION.SDK_INT >= 29) VibrationEffect.EFFECT_DOUBLE_CLICK else null, longArrayOf(0, 30, 70, 30))

    /** Schalten fehlgeschlagen: längeres Brummen. */
    fun error(ctx: Context) = play(ctx, null, longArrayOf(0, 180, 90, 180))
}
