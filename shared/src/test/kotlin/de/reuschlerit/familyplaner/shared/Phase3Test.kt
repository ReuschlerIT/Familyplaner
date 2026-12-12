package de.reuschlerit.familyplaner.shared

import java.time.LocalDate
import kotlin.test.*

class Phase3Test {
    @Test
    fun publicHolidaysPerState() {
        assertEquals(LocalDate.of(2027, 3, 28), Holidays.easter(2027))
        assertEquals(LocalDate.of(2026, 4, 5), Holidays.easter(2026))
        val th = Holidays.publicHolidays("DE-TH", 2026).map { it.name }
        assertTrue("Weltkindertag" in th && "Reformationstag" in th && "Fronleichnam" !in th)
        val by = Holidays.publicHolidays("DE-BY", 2026).map { it.name }
        assertTrue("Heilige Drei Könige" in by && "Allerheiligen" in by && "Reformationstag" !in by)
        assertEquals("2026-11-18", Holidays.publicHolidays("DE-SN", 2026).single { it.name == "Buß- und Bettag" }.start)
        assertEquals("DE-TH", Holidays.subdivision("Thüringen"))
        assertEquals("DE-BY", Holidays.subdivision("by"))
        assertEquals("DE-TH", Holidays.subdivision(null))
    }

    @Test
    fun uncoveredHolidayDays() {
        val autumn = HolidayDto("Herbstferien", "2026-10-12", "2026-10-24", HolidayType.SCHOOL)
        val plans = listOf(CarePlanData("2026-10-12", "2026-10-16", CareKind.CARE, personName = "Oma"), CarePlanData("2026-10-19", "2026-10-20", CareKind.OFF, memberId = "papa"),
            CarePlanData("2026-10-21", "2026-10-23", CareKind.OFF, memberId = "kind"))
        val gaps = Holidays.uncoveredDays(autumn, plans, emptyList(), setOf("papa"))
        assertEquals(listOf("2026-10-21", "2026-10-22", "2026-10-23"), gaps.map { it.toString() }) // „hat frei“ zählt nur bei Eltern
    }

    @Test
    fun standingOrdersAndCsv() {
        val o = StandingOrderData(1000, false, "Wohnen", "Miete", StandingInterval.QUARTERLY, "2026-01-31")
        assertEquals(listOf("2026-01-31", "2026-04-30", "2026-07-31"), Household.dueDates(o, LocalDate.of(2026, 8, 1)).map { it.toString() })
        assertEquals(listOf("2026-07-31"), Household.dueDates(o.copy(lastBookedOn = "2026-04-30"), LocalDate.of(2026, 8, 1)).map { it.toString() })
        assertTrue(Household.dueDates(o.copy(endDate = "2026-03-01"), LocalDate.of(2026, 8, 1)).size == 1)
        val csv = Household.csv(listOf(BookEntryData(1250, false, "Freizeit", "2026-05-02", "=HYPERLINK(\"x\")"), BookEntryData(300000, true, "Gehalt", "2026-05-01", "Mai")))
        val lines = csv.trim().lines()
        assertEquals("2026-05-01;Einnahme;Gehalt;Mai;3000,00", lines[1])
        assertTrue(lines[2].endsWith(";-12,50") && lines[2].contains("\"'=HYPERLINK(\"\"x\"\")\""), lines[2])
        val s = Household.summary(listOf(BookEntryData(500, false, "A", "2026-05-02"), BookEntryData(700, false, "B", "2026-05-03"), BookEntryData(100, false, "A", "2026-06-01")), "2026-05")
        assertEquals(1200, s.expenseCents); assertEquals("B", s.byCategory.first().category)
    }

    @Test
    fun medicationsCheckupsCountdowns() {
        val m = MedicationData("k", "Saft", times = listOf("08:00"), from = "2026-05-01", to = "2026-05-07")
        assertTrue(Medications.activeOn(m, LocalDate.of(2026, 5, 7)))
        assertFalse(Medications.activeOn(m, LocalDate.of(2026, 5, 8)))
        assertFalse(Medications.validTime("8:00")); assertTrue(Medications.validTime("23:59"))
        val up = Medications.upcomingCheckups(LocalDate.of(2021, 3, 1), LocalDate.of(2026, 1, 20)).map { it.name }
        assertEquals(listOf("U9"), up)
        val today = LocalDate.of(2026, 12, 11)
        assertEquals("Noch 13 × schlafen", Countdowns.label(LocalDate.of(2026, 12, 24), today, true))
        assertEquals("Morgen", Countdowns.label(today.plusDays(1), today, false))
        val auto = Countdowns.auto(today, listOf(HolidayDto("Winterferien", "2027-02-08", "2027-02-13", HolidayType.SCHOOL), HolidayDto("Weihnachtsferien", "2026-12-21", "2027-01-02", HolidayType.SCHOOL)),
            listOf(TripData("Ostsee", "Usedom", from = "2027-07-12", to = "2027-07-20")), listOf("Oma" to BirthdayInfo(1, 5, 1956)))
        assertEquals(listOf("Weihnachtsferien", "Weihnachten", "Ostsee", "Geburtstag Oma"), auto.map { it.title })
    }
}
