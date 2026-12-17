package de.reuschlerit.familyplaner.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WhereIsTest {
    private val now = 1_800_000_000_000L
    private fun loc(id: String, zone: String?, at: Long = now - 60_000) = MemberLocation(id, 50.0, 11.0, at = at, zoneId = zone?.let { "z" }, zoneName = zone)

    @Test
    fun manualStatusWins() {
        val st = MemberStatusData("a", "🛒", "ist einkaufen", now - 1000, now + 3_600_000)
        assertEquals("ist einkaufen", WhereIs.effective("a", listOf(st), listOf(loc("a", "Zuhause")), now)?.text)
    }

    @Test
    fun zoneWhenNoStatus() {
        assertEquals("ist zu Hause", WhereIs.effective("a", emptyList(), listOf(loc("a", "Zuhause")), now)?.text)
        assertEquals("ist in der Schule", WhereIs.effective("k", emptyList(), listOf(loc("k", "Schule")), now)?.text)
        assertEquals("ist bei: Oma", WhereIs.effective("k", emptyList(), listOf(loc("k", "Oma")), now)?.text)
    }

    @Test
    fun expiredStatusFallsBackToZone() {
        val old = MemberStatusData("a", "🛒", "ist einkaufen", now - 7_200_000, now - 3_600_000)
        assertEquals(WhereIs.ZONE_EMOJI, WhereIs.effective("a", listOf(old), listOf(loc("a", "Arbeit")), now)?.emoji)
    }

    @Test
    fun staleOrNoZoneGivesNothing() {
        assertNull(WhereIs.effective("a", emptyList(), listOf(loc("a", "Zuhause", at = now - 7 * 3_600_000)), now))
        // Aktueller Standort außerhalb aller Zonen: „Unterwegs“ (alter Standort: unbekannt)
        assertEquals("Unterwegs", WhereIs.effective("a", emptyList(), listOf(loc("a", null)), now)?.text)
        assertNull(WhereIs.effective("a", emptyList(), listOf(loc("a", null, at = now - 7 * 3_600_000)), now))
        assertNull(WhereIs.effective("b", emptyList(), listOf(loc("a", null)), now))
    }
}
