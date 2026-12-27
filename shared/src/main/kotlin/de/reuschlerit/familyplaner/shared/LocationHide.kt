package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

// ============================================================================
// 0.23.0: Elternstandort zeitweise vor Kindern verbergen. Zwei Arten von Regeln, eine zutreffende genügt:
// - nach Ort des Kindes: solange das Kind in einer Zone ist (betreten) oder nicht in ihr ist (verlassen)
// - nach Rhythmus: z. B. alle zwei Wochen von Freitag 15 Uhr bis Montag 8 Uhr
// Der Server wendet die Regeln an; das Kind bekommt den Standort dann gar nicht erst geschickt.
// ============================================================================

/** [whenInside] = solange das Kind in der Zone ist, sonst solange es nicht dort ist. [children] leer = alle Kinder. */
@Serializable
data class HideZoneRule(val zoneId: String, val whenInside: Boolean = true, val children: List<String> = emptyList())

/** Beginnt erstmals am [start] (JJJJ-MM-TT) um [fromMinute], endet [days] Tage später um [toMinute], wiederholt sich alle [everyWeeks] Wochen. */
@Serializable
data class HideSchedule(
    val start: String,
    val fromMinute: Int,
    val days: Int,
    val toMinute: Int,
    val everyWeeks: Int = 2,
    val children: List<String> = emptyList(),
) {
    private fun first(): LocalDate? = runCatching { LocalDate.parse(start) }.getOrNull()
    private fun span(day: LocalDate): Pair<LocalDateTime, LocalDateTime> =
        day.atStartOfDay().plusMinutes(fromMinute.toLong()) to day.plusDays(days.toLong()).atStartOfDay().plusMinutes(toMinute.toLong())

    fun valid(): Boolean = first() != null && fromMinute in 0..1439 && toMinute in 0..1439 && everyWeeks in 1..8 &&
        days >= 0 && days * 1440 + toMinute - fromMinute in 1 until everyWeeks * 7 * 1440

    fun activeAt(t: LocalDateTime): Boolean = next(t, 1).firstOrNull()?.first?.let { !it.isAfter(t) } == true

    /** Der laufende und die nächsten Zeiträume ab [t] (Beginn einschließlich, Ende ausschließlich). */
    fun next(t: LocalDateTime, count: Int): List<Pair<LocalDateTime, LocalDateTime>> {
        val f = first() ?: return emptyList()
        if (!valid()) return emptyList()
        val period = everyWeeks * 7L
        val k = (Math.floorDiv(ChronoUnit.DAYS.between(f, t.toLocalDate()), period) - 1).coerceAtLeast(0)
        return generateSequence(k) { it + 1 }.map { span(f.plusDays(it * period)) }.filter { it.second.isAfter(t) }.take(count).toList()
    }
}

@Serializable
data class LocationHide(val zones: List<HideZoneRule> = emptyList(), val schedules: List<HideSchedule> = emptyList()) {
    val isEmpty get() = zones.isEmpty() && schedules.isEmpty()

    fun valid(): Boolean = zones.size <= 20 && schedules.size <= 10 && zones.all { it.zoneId.length in 1..36 } && schedules.all { it.valid() } &&
        (zones.map { it.children } + schedules.map { it.children }).all { c -> c.size <= 30 && c.all { it.length <= 36 } }

    /**
     * Ist der Standort für [childId] gerade verborgen? [insideOf]: Ist das Kind in dieser Zone (null = noch nie gemeldet)?
     * Unbekannt zählt als „nicht in der Zone“. Gelöschte Zonen ([knownZones]) werden nicht beachtet.
     */
    fun hiddenFor(childId: String, now: LocalDateTime, knownZones: Set<String>, insideOf: (zoneId: String) -> Boolean?): Boolean {
        fun mine(c: List<String>) = c.isEmpty() || childId in c
        return schedules.any { mine(it.children) && it.activeAt(now) } ||
            zones.any { mine(it.children) && it.zoneId in knownZones && (insideOf(it.zoneId) == true) == it.whenInside }
    }
}
