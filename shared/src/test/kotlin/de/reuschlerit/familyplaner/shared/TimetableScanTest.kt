package de.reuschlerit.familyplaner.shared

import java.time.LocalDate
import kotlin.test.*

/** 0.16.5: Aushang als Tabelle – nachgebaut nach einem echten Straßenbahn-Aushang (Mo–Do | Fr | Sa | So/Feiertag). */
class TimetableScanTest {
    private val words = mutableListOf<OcrWord>()
    /** Wort an (x, y); leichte Schräglage wie bei einem Handyfoto. */
    private fun w(text: String, x: Int, y: Int, h: Int = 20) {
        val skew = x / 40
        words += OcrWord(text, x, y + skew, x + text.length * 11, y + skew + h)
    }
    private fun row(y: Int, hour: Int?, vararg cols: Pair<Int, String>) {
        hour?.let { w("$it", 60, y) }
        cols.forEach { (x, mins) -> mins.split(" ").filter { it.isNotBlank() }.forEachIndexed { i, m -> w(m, x + 8 + i * 30, y) } }
    }

    private fun poster(thursday: Boolean) {
        words.clear()
        w("Tram", 60, 20, 30); w("5", 120, 20, 30); w("Lutherkirche/SWE", 200, 20, 30)
        w("Richtung:", 200, 60); w("Zoopark", 320, 60)
        // Köpfe
        w("Stunde", 50, 120); w("Montag", 100, 120)
        if (thursday) { w("–", 175, 120); w("Donnerstag", 190, 120) } else { w("–", 175, 120); w("Freitag", 190, 120) }
        if (thursday) w("Freitag", 330, 120)
        w("Samstag", 560, 120); w("Sonntag", 760, 120); w("/", 850, 120); w("Feiertag", 865, 120)
        w("Mondays", 100, 145, 14); w("Saturdays", 560, 145, 14); w("Sundays", 760, 145, 14)
        val mo = 100; val fr = 330; val sa = 560; val so = 760
        var y = 180
        row(y, 3, mo to "05G", fr to "05G"); y += 30
        row(y, 4, mo to "24ı 39 54ı", fr to "24ı 39 54ı", sa to "05 54ı", so to "05"); y += 30
        row(y, 7, mo to "05 15●17●25●27●35 45", fr to "05 15 25 35", sa to "07 27 47", so to "22 52"); y += 22
        row(y, null, mo to "55", fr to "55"); y += 22   // umgebrochene Zeile gehört zur 7
        row(y, 8, mo to "O5 15 25", fr to "05 15 25", sa to "07 27 37 47 59", so to "05z09ı 22 47"); y += 30
        row(y, 23, mo to "22 52", fr to "07 27 45", sa to "07 27 45", so to "22"); y += 30
        row(y, 0, mo to "22 40", fr to "05", sa to "05", so to "05"); y += 30
        // Hinweise unter der Tabelle
        w("Diese", 60, y + 80); w("Linie", 120, y + 80); w("verkehrt", 180, y + 80); w("wie", 280, y + 80); w("Freitag.", 320, y + 80)
        w("ab", 60, y + 110); w("20:00", 100, y + 110); w("wie", 170, y + 110); w("Samstag.", 210, y + 110)
        // Nachbaraushang am linken Rand
        w("51R", 0, 200); w("12", 2, 260)
    }

    @Test
    fun separateFridayColumn() {
        poster(thursday = true)
        val s = Departures.parseTable(words)!!
        assertTrue(s.splitFriday)
        assertEquals(listOf("03:05", "04:24", "04:39", "04:54", "07:05", "07:15", "07:17", "07:25", "07:27", "07:35", "07:45", "07:55",
            "08:05", "08:15", "08:25", "23:22", "23:52").sorted() + listOf("00:22", "00:40"), (s.weekday.filter { !it.startsWith("00") } + s.weekday.filter { it.startsWith("00") }))
        assertTrue("00:22" in s.weekday && "00:40" in s.weekday)
        assertEquals(listOf("00:05", "03:05", "04:24", "04:39", "04:54", "07:05", "07:15", "07:25", "07:35", "07:55", "08:05", "08:15", "08:25", "23:07", "23:27", "23:45"), s.friday)
        assertEquals(listOf("00:05", "04:05", "04:54", "07:07", "07:27", "07:47", "08:07", "08:27", "08:37", "08:47", "08:59", "23:07", "23:27", "23:45"), s.saturday)
        assertEquals(listOf("00:05", "04:05", "07:22", "07:52", "08:05", "08:09", "08:22", "08:47", "23:22"), s.sunday)
        assertEquals("5", s.line); assertEquals("Zoopark", s.direction)
    }

    @Test
    fun mondayToFridayIsOneColumn() {
        poster(thursday = false)
        val s = Departures.parseTable(words)!!
        assertFalse(s.splitFriday)
        assertTrue(s.friday.isEmpty())
        assertTrue("07:55" in s.weekday)
        assertEquals(3, s.columns)
    }

    @Test
    fun noTableGivesNull() {
        assertNull(Departures.parseTable(listOf(OcrWord("6:05", 0, 0, 40, 20), OcrWord("6:25", 50, 0, 90, 20))))
        assertEquals(listOf("05", "17", "25"), Departures.minutesIn("05 17●25"))
        assertEquals(listOf("05", "09"), Departures.minutesIn("05z09ı"))
    }

    @Test
    fun fridayTimesUsedOnFridays() {
        val l = TransitLine("5", "Zoopark", times = mapOf(DayType.WEEKDAY to listOf("07:05"), DayType.SATURDAY to listOf("08:00")), friday = listOf("07:10"))
        assertEquals(listOf("07:10"), Departures.timesOn(l, LocalDate.of(2026, 12, 18)))   // Freitag
        assertEquals(listOf("07:05"), Departures.timesOn(l, LocalDate.of(2026, 12, 17)))   // Donnerstag
        assertEquals(listOf("08:00"), Departures.timesOn(l, LocalDate.of(2026, 12, 19)))   // Samstag
        assertEquals(listOf("07:05"), Departures.timesOn(l.copy(friday = emptyList()), LocalDate.of(2026, 12, 18)))
        // Feiertag am Freitag → Sonntagsplan
        assertEquals(emptyList(), Departures.timesOn(l, LocalDate.of(2026, 12, 25), setOf(LocalDate.of(2026, 12, 25))))
        // Ältere Daten ohne „friday“ bleiben lesbar
        val old = FamilyJson.decodeFromString(TransitLine.serializer(), """{"line":"1","direction":"X","times":{"WEEKDAY":["06:00"]}}""")
        assertTrue(old.friday.isEmpty())
    }
}
