package de.reuschlerit.familyplaner.shared

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Erkennt Datum und Uhrzeit in deutschem Text, z. B. „Freitag 15 Uhr Zahnarzt“, „morgen um 9:30“, „am 24.12.“.
 * Genutzt für „Zum Kalender hinzufügen“ aus einer Chat-Nachricht (Abschnitt 3.6).
 */
object DateHints {
    data class Hint(val start: LocalDateTime, val hasTime: Boolean)

    private val weekdays = mapOf(
        "montag" to DayOfWeek.MONDAY, "dienstag" to DayOfWeek.TUESDAY, "mittwoch" to DayOfWeek.WEDNESDAY,
        "donnerstag" to DayOfWeek.THURSDAY, "freitag" to DayOfWeek.FRIDAY, "samstag" to DayOfWeek.SATURDAY,
        "sonnabend" to DayOfWeek.SATURDAY, "sonntag" to DayOfWeek.SUNDAY,
    )
    private val dateRegex = Regex("""(?<![\d.])(\d{1,2})\.(\d{1,2})\.(\d{2,4})?""")
    private val timeRegex = Regex("""(?<![\d.])(\d{1,2})(?::(\d{2})|\.(\d{2})\s*uhr|\s*uhr)""")

    fun parse(text: String, now: LocalDateTime): Hint? {
        val t = text.lowercase()
        val today = now.toLocalDate()
        var date: LocalDate? = null

        dateRegex.find(t)?.let { m ->
            val day = m.groupValues[1].toInt()
            val month = m.groupValues[2].toInt()
            val yearText = m.groupValues[3]
            val year = when {
                yearText.isEmpty() -> today.year
                yearText.length == 2 -> 2000 + yearText.toInt()
                else -> yearText.toInt()
            }
            date = runCatching { LocalDate.of(year, month, day) }.getOrNull()?.let { d ->
                if (yearText.isEmpty() && d.isBefore(today)) d.plusYears(1) else d
            }
        }
        if (date == null) {
            val words = t.split(Regex("[^\\p{L}]+")).toSet()
            date = when {
                "übermorgen" in words -> today.plusDays(2)
                "morgen" in words -> today.plusDays(1)
                "heute" in words -> today
                else -> weekdays.entries.firstOrNull { it.key in words }?.let { (_, dow) ->
                    val ahead = (dow.value - today.dayOfWeek.value + 7) % 7
                    today.plusDays(if (ahead == 0) 7L else ahead.toLong())
                }
            }
        }

        val time = timeRegex.find(t)?.let { m ->
            val h = m.groupValues[1].toInt()
            val min = (m.groupValues[2].ifEmpty { m.groupValues[3] }).ifEmpty { "0" }.toInt()
            if (h in 0..23 && min in 0..59) LocalTime.of(h, min) else null
        }

        if (date == null && time == null) return null
        val d = date ?: if (time != null && time.isAfter(now.toLocalTime())) today else today.plusDays(1)
        return Hint(LocalDateTime.of(d, time ?: LocalTime.of(9, 0)), time != null)
    }
}
