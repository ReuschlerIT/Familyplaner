package de.reuschlerit.familyplaner.shared

import java.time.LocalDateTime
import kotlin.test.*

class LocationHideTest {
    private fun t(s: String) = LocalDateTime.parse(s)
    /** Freitag, 8.1.2027, 15 Uhr bis Montag 7:30 Uhr, alle zwei Wochen. */
    private val fri = HideSchedule("2027-01-08", 15 * 60, 3, 7 * 60 + 30, 2)

    @Test
    fun everyOtherWeekend() {
        assertFalse(fri.activeAt(t("2027-01-08T14:59")))
        assertTrue(fri.activeAt(t("2027-01-08T15:00")))
        assertTrue(fri.activeAt(t("2027-01-11T07:29")))
        assertFalse(fri.activeAt(t("2027-01-11T07:30")))
        assertFalse(fri.activeAt(t("2027-01-16T12:00")))   // Wochenende dazwischen
        assertTrue(fri.activeAt(t("2027-01-23T12:00")))
        assertFalse(fri.activeAt(t("2026-12-26T12:00")))   // vor dem ersten Mal
        // über die Zeitumstellung hinweg bleibt die Uhrzeit gleich
        assertTrue(fri.activeAt(t("2027-04-05T07:29"))); assertFalse(fri.activeAt(t("2027-04-05T07:30")))
        assertEquals(listOf(t("2027-01-08T15:00"), t("2027-01-22T15:00")), fri.next(t("2027-01-09T00:00"), 2).map { it.first })
    }

    @Test
    fun longAndShortSpans() {
        val week = HideSchedule("2027-01-08", 18 * 60, 7, 18 * 60, 2)   // eine ganze Woche im Wechsel
        assertTrue(week.valid()); assertTrue(week.activeAt(t("2027-01-15T17:59"))); assertFalse(week.activeAt(t("2027-01-15T18:00")))
        assertTrue(HideSchedule("2027-01-06", 8 * 60, 0, 12 * 60, 1).activeAt(t("2027-01-13T09:00")))
        assertFalse(HideSchedule("2027-01-06", 8 * 60, 0, 8 * 60, 1).valid())
        assertFalse(HideSchedule("2027-01-06", 8 * 60, 7, 8 * 60, 1).valid())
        assertFalse(HideSchedule("morgen", 0, 1, 0, 1).valid())
        assertFalse(LocationHide(schedules = List(11) { fri }).valid())
    }

    @Test
    fun zonesAndChildren() {
        val now = t("2027-01-16T12:00"); val zones = setOf("oma", "home")
        val inOma = LocationHide(zones = listOf(HideZoneRule("oma")))
        assertTrue(inOma.hiddenFor("lena", now, zones) { true })
        assertFalse(inOma.hiddenFor("lena", now, zones) { false }); assertFalse(inOma.hiddenFor("lena", now, zones) { null })
        assertFalse(inOma.hiddenFor("lena", now, setOf("home")) { true })   // Zone gelöscht
        val leftHome = LocationHide(zones = listOf(HideZoneRule("home", whenInside = false, children = listOf("lena"))))
        assertTrue(leftHome.hiddenFor("lena", now, zones) { false }); assertTrue(leftHome.hiddenFor("lena", now, zones) { null })
        assertFalse(leftHome.hiddenFor("lena", now, zones) { true }); assertFalse(leftHome.hiddenFor("max", now, zones) { false })
        assertFalse(LocationHide().hiddenFor("lena", now, zones) { true })
    }
}
