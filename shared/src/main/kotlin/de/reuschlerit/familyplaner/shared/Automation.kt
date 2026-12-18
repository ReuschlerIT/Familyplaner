package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Routine: wiederkehrende Erinnerung zu einer Uhrzeit an bestimmten Wochentagen,
 * z. B. „Schwimmsachen einpacken“ Mo 7:00 oder „Hausaufgabenheft vorschreiben“ So–Do 19:30.
 * Erinnert werden die Mitglieder in [memberIds] auf ihrem eigenen Handy.
 */
@Serializable
data class RoutineData(
    val title: String,
    val emoji: String = "⏰",
    /** Uhrzeit „HH:mm“. */
    val time: String,
    /** Wochentage 1 = Montag … 7 = Sonntag. */
    val days: List<Int> = listOf(1, 2, 3, 4, 5, 6, 7),
    val memberIds: List<String> = emptyList(),
    val note: String? = null,
    val active: Boolean = true,
)

object Routines {
    fun parseTime(t: String): LocalTime? = runCatching { LocalTime.parse(t) }.getOrNull()

    fun valid(r: RoutineData) = r.title.isNotBlank() && parseTime(r.time) != null && r.days.isNotEmpty() && r.days.all { it in 1..7 }

    /** Nächster Zeitpunkt (epoch ms) nach [afterMs], oder null wenn inaktiv/ungültig. */
    fun next(r: RoutineData, afterMs: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        if (!r.active) return null
        val time = parseTime(r.time) ?: return null
        val start = java.time.Instant.ofEpochMilli(afterMs).atZone(zone).toLocalDate()
        for (i in 0..7) {
            val day = start.plusDays(i.toLong())
            if (day.dayOfWeek.value !in r.days) continue
            val at = LocalDateTime.of(day, time).atZone(zone).toInstant().toEpochMilli()
            if (at > afterMs) return at
        }
        return null
    }

    /** „Mo–Fr“, „Täglich“, „Sa, So“ … */
    fun daysLabel(days: List<Int>): String {
        val d = days.distinct().sorted()
        val names = listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So")
        return when {
            d.size == 7 -> "Täglich"
            d == listOf(1, 2, 3, 4, 5) -> "Mo–Fr"
            d == listOf(6, 7) -> "Wochenende"
            d.size >= 3 && d.zipWithNext().all { (a, b) -> b == a + 1 } -> "${names[d.first() - 1]}–${names[d.last() - 1]}"
            else -> d.joinToString(", ") { names[it - 1] }
        }
    }
}

/**
 * Kurzer Status eines Mitglieds, per Schnelltipp gesetzt, z. B. „ist auf dem Heimweg“.
 * Der Text wird hinter den Namen gesetzt: „Papa ist auf dem Heimweg“.
 */
@Serializable
data class MemberStatusData(
    val memberId: String,
    val emoji: String,
    val text: String,
    val setAt: Long,
    /** Danach gilt der Status als abgelaufen (null = bis Tagesende). */
    val until: Long? = null,
) {
    // Kein LocalDate.ofInstant: das gibt es auf Android erst ab Version 14 (Absturz auf dem Kindgerät, 0.14.1).
    fun isCurrent(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val end = until ?: java.time.Instant.ofEpochMilli(setAt).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return now in setAt..end
    }

    companion object {
        fun idFor(memberId: String): String = java.util.UUID.nameUUIDFromBytes("status:$memberId".toByteArray()).toString()

        /** Vorschläge für den Schnelltipp (Emoji, Text, gültig in Stunden). */
        val PRESETS: List<Triple<String, String, Int>> = listOf(
            Triple("🚗", "ist auf dem Heimweg", 2),
            Triple("🏠", "ist zu Hause", 12),
            Triple("💼", "ist bei der Arbeit", 10),
            Triple("🛒", "ist einkaufen", 2),
            Triple("⏰", "kommt später", 4),
            Triple("🏃", "ist beim Sport", 3),
            Triple("🚸", "holt die Kinder ab", 2),
            Triple("😴", "schläft", 10),
        )
    }
}

/**
 * „Wer ist wo“: Ein selbst gesetzter Status hat Vorrang. Ohne ihn zählt die Zone, in der sich die Person
 * laut letztem Standort befindet (Eltern wie Kinder), solange der Standort nicht älter als [maxAgeMs] ist.
 */
object WhereIs {
    const val ZONE_EMOJI = "📍"
    const val AWAY_EMOJI = "🚶"
    /** Aktueller Standort, aber in keiner Zone (und kein eigener Status gesetzt). */
    const val AWAY_TEXT = "Unterwegs"
    private const val SIX_HOURS = 6 * 3_600_000L

    fun zonePhrase(zone: String): String = when (zone.trim().lowercase()) {
        "zuhause", "zu hause", "daheim", "home" -> "zu Hause"
        "arbeit", "büro", "buero" -> "auf Arbeit"
        "schule" -> "in der Schule"
        "kita", "kindergarten" -> "im Kindergarten"
        else -> "bei: ${zone.trim()}"
    }

    fun effective(
        memberId: String, statuses: List<MemberStatusData>, locations: List<MemberLocation>,
        now: Long = System.currentTimeMillis(), maxAgeMs: Long = SIX_HOURS,
    ): MemberStatusData? =
        statuses.filter { it.memberId == memberId && it.isCurrent(now) }.maxByOrNull { it.setAt }
            ?: locations.firstOrNull { it.memberId == memberId && now - it.at <= maxAgeMs }?.let {
                if (it.zoneName != null) MemberStatusData(memberId, ZONE_EMOJI, "ist " + zonePhrase(it.zoneName!!), it.at, null)
                else MemberStatusData(memberId, AWAY_EMOJI, AWAY_TEXT, it.at, null)
            }
}
