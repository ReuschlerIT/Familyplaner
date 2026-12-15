package de.reuschlerit.familyplaner.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InfoscreenTest {
    @Test
    fun nightAcrossMidnight() {
        val c = InfoscreenConfig(nightFrom = 22, nightTo = 6)
        assertTrue(c.isNight(23)); assertTrue(c.isNight(0)); assertTrue(c.isNight(5))
        assertFalse(c.isNight(6)); assertFalse(c.isNight(12)); assertFalse(c.isNight(21))
    }

    @Test
    fun nightSameDayAndOff() {
        assertTrue(InfoscreenConfig(nightFrom = 1, nightTo = 5).isNight(3))
        assertFalse(InfoscreenConfig(nightFrom = 1, nightTo = 5).isNight(5))
        assertFalse(InfoscreenConfig().isNight(3))
    }

    @Test
    fun sanitizeClampsValues() {
        val s = InfoscreenConfig(textScale = 9f, cardWidth = 10, maxItems = 500, title = "x".repeat(200), forecastDays = 30).sanitized()
        assertEquals(2.2f, s.textScale); assertEquals(220, s.cardWidth); assertEquals(30, s.maxItems)
        assertEquals(60, s.title.length); assertEquals(7, s.forecastDays)
    }

    @Test
    fun oldLayoutWithoutInfoDecodes() {
        val l = FamilyJson.decodeFromString(HomeLayoutData.serializer(), """{"memberId":"m1","order":[],"hidden":[]}""")
        assertFalse(l.infoscreen)
        assertEquals(InfoscreenConfig(), l.info)
    }
}
