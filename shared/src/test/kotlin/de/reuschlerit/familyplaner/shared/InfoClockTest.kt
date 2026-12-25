package de.reuschlerit.familyplaner.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InfoClockTest {
    @Test
    fun clockTimes() {
        assertFalse(InfoscreenConfig().isClock(0))
        assertTrue(InfoscreenConfig(clockMode = "ALWAYS").isClock(700))
        val night = InfoscreenConfig(clockMode = "TIMES", clockFrom = 20 * 60, clockTo = 7 * 60)
        assertTrue(night.isClock(20 * 60)); assertTrue(night.isClock(0)); assertFalse(night.isClock(7 * 60)); assertFalse(night.isClock(12 * 60))
        val day = night.copy(clockFrom = 600, clockTo = 660)
        assertTrue(day.isClock(600)); assertFalse(day.isClock(660)); assertFalse(day.isClock(0))
        val s = InfoscreenConfig(clockMode = "X", clockStyle = "Y", clockFrom = -5, clockTo = 9999).sanitized()
        assertEquals(listOf("OFF", "DIGITAL", 0, 1439), listOf(s.clockMode, s.clockStyle, s.clockFrom, s.clockTo))
    }

    @Test
    fun wordsAndStyles() {
        assertEquals(37, InfoClocks.STYLES.map { it.first }.distinct().size)
        assertTrue(InfoClocks.GRID.all { it.length == 10 })
        for (h in 0..23) for (m in 0..59) assertTrue(InfoClocks.words(h, m).all { it.start >= 0 }, "$h:$m")
        // Ohne blasse Platzhalter müssen sich die Wörter einer Zeile durch eine Lücke trennen
        for (h in 0..23) for (m in 0..59) InfoClocks.words(h, m).groupBy { it.row }.values.forEach { r ->
            r.sortedBy { it.start }.zipWithNext { a, b -> assertTrue(b.start > a.start + a.length, "$h:$m") }
        }
        assertEquals("Es ist ein Uhr", InfoClocks.phrase(13, 4))
        assertEquals("Es ist Viertel nach sieben", InfoClocks.phrase(7, 15))
        assertEquals("Es ist fünf vor halb eins", InfoClocks.phrase(12, 25))
        assertEquals("Es ist halb acht", InfoClocks.phrase(19, 34))
        assertEquals("Es ist zehn vor zwölf", InfoClocks.phrase(23, 50))
        assertEquals("Es ist zwölf Uhr", InfoClocks.phrase(0, 0))
    }

    @Test
    fun skyIcons() {
        assertEquals(listOf("SUN", "MOON", "SUNCLOUD", "MOONCLOUD"), listOf(0 to false, 0 to true, 2 to false, 1 to true).map { (c, n) -> InfoClocks.sky(c, n) })
        assertEquals(listOf("CLOUD", "FOG", "RAIN", "RAIN", "SNOW", "SNOW", "STORM"), listOf(3, 45, 61, 81, 73, 86, 95).map { InfoClocks.sky(it, false) })
        assertNull(InfoClocks.sky(-1, false))
    }

    @Test
    fun pairing() {
        val l = PairLink(listOf("192.168.50.183", "10.0.0.4"), PairLink.PORT, PairLink.newKey(), "Rahmen & Co")
        assertEquals(l, PairLink.parse(l.toUri()))
        assertNull(PairLink.parse(l.copy(ips = listOf("8.8.8.8")).toUri()))
        assertNull(PairLink.parse(l.toUri().replace("pair", "join")))
        assertNull(PairLink.parse(l.copy(key = "abc").toUri()))
        val sealed = PairLink.seal(l.key, "geheim ä")
        assertEquals("geheim ä", PairLink.open(l.key, sealed))
        assertNull(PairLink.open(PairLink.newKey(), sealed))
        assertNotEquals(sealed, PairLink.seal(l.key, "geheim ä"))
    }
}
