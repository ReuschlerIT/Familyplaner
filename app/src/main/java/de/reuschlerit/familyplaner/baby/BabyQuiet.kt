package de.reuschlerit.familyplaner.baby

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.os.Build

/** Babygerät stumm schalten („Bitte nicht stören“ mit totaler Stille) und danach alles wieder so einstellen, wie es war. */
object BabyQuiet {
    private fun prefs(c: Context) = c.getSharedPreferences("babyfon_quiet", Context.MODE_PRIVATE)
    private fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)
    private fun am(c: Context) = c.getSystemService(AudioManager::class.java)

    fun allowed(c: Context) = nm(c).isNotificationPolicyAccessGranted

    /** Liegt ein gemerkter Zustand vor (Babyfon läuft oder wurde unsanft beendet)? */
    fun active(c: Context) = prefs(c).contains("filter")

    fun enter(c: Context): Boolean {
        if (!allowed(c)) return false
        if (!active(c)) prefs(c).edit().putInt("ringer", am(c).ringerMode).putInt("filter", nm(c).currentInterruptionFilter).commit()
        // „Lautlos“ hier nicht zusätzlich setzen: Android macht daraus ein eigenes „Nicht stören“ mit Ausnahmen, das die
        // totale Stille abschwächt und nach dem Beenden an bliebe. Totale Stille schaltet Klingeln und Vibration schon ab.
        val ok = runCatching { nm(c).setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE) }.isSuccess
        if (!ok) runCatching { am(c).ringerMode = AudioManager.RINGER_MODE_SILENT }
        return true
    }

    fun exit(c: Context) {
        val p = prefs(c)
        if (!active(c)) return
        // Ab Android 15 beendet „alles zulassen“ nur unsere eigene Regel; ein „Nicht stören“ der Nutzenden bleibt davon unberührt
        val filter = if (Build.VERSION.SDK_INT >= 35) NotificationManager.INTERRUPTION_FILTER_ALL
            else p.getInt("filter", 0).takeIf { it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN } ?: NotificationManager.INTERRUPTION_FILTER_ALL
        val ringer = p.getInt("ringer", AudioManager.RINGER_MODE_NORMAL)
        if (allowed(c)) {
            runCatching { nm(c).setInterruptionFilter(filter) }
            if (am(c).ringerMode != ringer && filter == NotificationManager.INTERRUPTION_FILTER_ALL) runCatching { am(c).ringerMode = ringer }
        }
        p.edit().clear().apply()
    }
}
