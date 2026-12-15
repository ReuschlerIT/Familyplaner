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
    fun newCardsAndAudienceAreListedAndSanitized() {
        // Seit 0.8.7 gibt es weitere Karten; alle haben einen sprechenden Namen.
        listOf("map", "calls", "timetable", "birthdays", "rides", "countdowns", "gallery").forEach { key ->
            val entry = HomeLayouts.INFO_CARDS.firstOrNull { it.first == key }
            assertTrue(entry != null, "Karte $key fehlt")
            assertTrue(entry!!.second.isNotBlank())
        }
        // Zielgruppe: leer = ganze Familie, sonst die Mitglieds-ID (auf 40 Zeichen begrenzt).
        assertEquals("", InfoscreenConfig().audienceMemberId ?: "")
        assertEquals("k".repeat(40), InfoscreenConfig(audienceMemberId = "k".repeat(80)).sanitized().audienceMemberId)
        // Neue Schalter sind standardmäßig an, damit ein bestehender Screen nichts verliert.
        val d = InfoscreenConfig()
        assertTrue(d.dateTopCenter && d.showClock && d.mealImages && d.avatars && d.pinImages)
        assertTrue(d.allowTaskToggle && d.allowShoppingEdit && d.showMap && d.allowCalls && d.showTimetable && d.allowAppUpdate)
    }

    @Test
    fun deviceSeesTheNewModules() {
        val p = Permissions.device()
        listOf(Module.TIMETABLE, Module.BIRTHDAYS, Module.RIDES, Module.COUNTDOWNS, Module.GALLERY, Module.CALLS, Module.MAP).forEach {
            assertEquals(PermissionLevel.READ, p[it], "Modul $it")
        }
        // Erstellen und Löschen bleibt verboten; Haushaltsbuch bleibt verborgen.
        assertEquals(PermissionLevel.NONE, p[Module.HOUSEHOLD_BOOK])
        assertEquals(PermissionLevel.NONE, p[Module.CHAT])
    }

    @Test
    fun oldLayoutWithoutInfoDecodes() {
        val l = FamilyJson.decodeFromString(HomeLayoutData.serializer(), """{"memberId":"m1","order":[],"hidden":[]}""")
        assertFalse(l.infoscreen)
        assertEquals(InfoscreenConfig(), l.info)
    }
}
