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

class InfoscreenPermissionsTest {
    private fun layout(cards: List<String>, info: InfoscreenConfig = InfoscreenConfig()) =
        HomeLayoutData("d", order = cards.map { HomeLayouts.INFO_PREFIX + it }, info = info)

    @Test
    fun newCardsAreOffByDefault() {
        val visible = HomeLayouts.infoCards(null)
        assertFalse("map" in visible); assertFalse("calls" in visible); assertTrue("today" in visible)
    }

    @Test
    fun permissionsFollowCards() {
        val p = HomeLayouts.devicePermissions(layout(listOf("today", "tasks", "shopping")))
        assertEquals(PermissionLevel.READ, p[Module.CALENDAR])
        assertEquals(PermissionLevel.READ, p[Module.TASKS])
        assertEquals(PermissionLevel.READ, p[Module.SHOPPING])
        assertEquals(PermissionLevel.NONE, p[Module.CALLS])
        assertEquals(PermissionLevel.NONE, p[Module.CHAT])
    }

    @Test
    fun interactionAndCallsGiveWrite() {
        val info = InfoscreenConfig(cards = mapOf("tasks" to InfoCardOptions(interact = true), "shopping" to InfoCardOptions(interact = true)),
            apps = listOf("GALLERY", "CYCLE", "HOUSEHOLD_BOOK"))
        val p = HomeLayouts.devicePermissions(layout(listOf("tasks", "shopping", "calls", "apps"), info))
        assertEquals(PermissionLevel.WRITE, p[Module.TASKS])
        assertEquals(PermissionLevel.WRITE, p[Module.SHOPPING])
        assertEquals(PermissionLevel.WRITE, p[Module.CALLS])
        assertEquals(PermissionLevel.READ, p[Module.GALLERY])
        // Private Bereiche lassen sich nicht freigeben
        assertEquals(PermissionLevel.NONE, p[Module.CYCLE])
        assertEquals(PermissionLevel.NONE, p[Module.HOUSEHOLD_BOOK])
    }

    @Test
    fun sanitizeCardsAndApps() {
        val s = InfoscreenConfig(columns = 20, cards = mapOf("tasks" to InfoCardOptions(width = 9, height = 9), "bogus" to InfoCardOptions()),
            apps = listOf("CHAT", "GALLERY", "GALLERY"), mapMode = "X").sanitized()
        assertEquals(6, s.columns)
        assertEquals(setOf("tasks"), s.cards.keys)
        assertEquals(6, s.cards["tasks"]!!.width)
        assertEquals(listOf("GALLERY"), s.apps)
        assertEquals("AUTO", s.mapMode)
    }
}
