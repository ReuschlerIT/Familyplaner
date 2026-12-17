package de.reuschlerit.familyplaner.shared

import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.*

class ExtrasTest {
    private val today = LocalDate.of(2026, 3, 2)

    @Test
    fun parentLetterBecomesEvent() {
        val text = """
            Grundschule am Lindenhof
            Musterstadt, 24.02.2026
            Liebe Eltern der Klasse 3b,
            hiermit laden wir Sie herzlich zum Elternabend ein.
            Datum: Dienstag, 17.03.2026
            Uhrzeit: 19:30 - 21:00 Uhr
            Ort: Raum 104, Hauptgebäude
        """.trimIndent()
        val e = Scanner.parseEvent(text, today)
        assertEquals(LocalDate.of(2026, 3, 17), e.date) // Briefdatum (vergangen) wird übersprungen
        assertEquals(LocalTime.of(19, 30), e.start)
        assertEquals(LocalTime.of(21, 0), e.end)
        assertEquals("Raum 104, Hauptgebäude", e.location)
        assertTrue("Elternabend" in e.title, e.title)
    }

    @Test
    fun invitationWithWordDateAndStreet() {
        val text = """
            Einladung zum Kindergeburtstag!
            Mia wird 7 und feiert am Samstag, 21. März
            von 15 bis 18 Uhr
            Mühlenweg 12, 12345 Musterstadt
        """.trimIndent()
        val e = Scanner.parseEvent(text, today)
        assertEquals(LocalDate.of(2026, 3, 21), e.date)
        assertEquals(LocalTime.of(15, 0), e.start)
        assertEquals(LocalTime.of(18, 0), e.end)
        assertEquals("Mühlenweg 12, 12345 Musterstadt", e.location)
        assertEquals("Kindergeburtstag", e.title)
    }

    @Test
    fun doctorCard() {
        val e = Scanner.parseEvent("Kinderarztpraxis Dr. Beispiel\nIhr nächster Termin:\n09.04. um 8.45 Uhr", today)
        assertEquals(LocalDate.of(2026, 4, 9), e.date)
        assertEquals(LocalTime.of(8, 45), e.start)
    }

    @Test
    fun receiptTotalMerchantAndCategory() {
        val text = """
            REWE Markt GmbH
            Hauptstr. 1
            MILCH 1,5%        1,19 B
            BROT              2,49 B
            ZWISCHENSUMME     3,68
            SUMME EUR         3,68
            Geg. EC-Karte     3,68
            MwSt 7%           0,24
            28.02.26 18:31
        """.trimIndent()
        val r = Scanner.parseReceipt(text, today)
        assertEquals(368, r.totalCents)
        assertEquals("Lebensmittel", r.category)
        assertEquals("REWE Markt GmbH", r.merchant)
        assertEquals(LocalDate.of(2026, 2, 28), r.date)
    }

    @Test
    fun icsWasteCalendar() {
        val ics = """
            BEGIN:VCALENDAR
            BEGIN:VEVENT
            DTSTART;VALUE=DATE:20260305
            SUMMARY:Restmüll
            END:VEVENT
            BEGIN:VEVENT
            DTSTART;VALUE=DATE:20260306
            SUMMARY:Gelber
              Sack
            END:VEVENT
            BEGIN:VEVENT
            DTSTART;VALUE=DATE:20260302
            RRULE:FREQ=WEEKLY;INTERVAL=2;COUNT=3
            EXDATE;VALUE=DATE:20260316
            SUMMARY:Biotonne
            END:VEVENT
            BEGIN:VEVENT
            DTSTART;VALUE=DATE:20250101
            SUMMARY:Papier (alt)
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()
        val list = Waste.fromIcs(ics, today, today.plusDays(60))
        assertEquals(listOf("2026-03-02" to WasteKind.BIO, "2026-03-05" to WasteKind.REST, "2026-03-06" to WasteKind.YELLOW, "2026-03-30" to WasteKind.BIO),
            list.map { it.date to it.kind })
        assertEquals("Gelber Sack", list[2].title)
    }

    @Test
    fun wasteResponsibility() {
        val s = WasteSettingsData(responsible = mapOf(WasteKind.PAPER to "papa"), rotation = listOf("a", "b"))
        assertEquals("papa", Waste.responsibleFor(s, WasteKind.PAPER, today))
        val w1 = Waste.responsibleFor(s, WasteKind.REST, today)
        val w2 = Waste.responsibleFor(s, WasteKind.REST, today.plusWeeks(1))
        assertNotEquals(w1, w2)
    }

    @Test
    fun subscriptionDeadlines() {
        // 12 Monate Mindestlaufzeit ab 1.4.2025, Verlängerung um 12 Monate, 3 Monate Kündigungsfrist
        val gym = SubscriptionData("Fitness", startDate = "2025-04-01", minTermMonths = 12, renewalMonths = 12, noticeMonths = 3)
        assertEquals(SubscriptionTerm(LocalDate.of(2027, 3, 31), LocalDate.of(2026, 12, 31)), Subscriptions.nextTerm(gym, today))
        assertEquals(SubscriptionTerm(LocalDate.of(2026, 3, 31), LocalDate.of(2025, 12, 31)), Subscriptions.nextTerm(gym, LocalDate.of(2025, 12, 1)))
        // Monatlich kündbar, 14 Tage Frist
        val stream = SubscriptionData("Streaming", startDate = "2024-01-15", noticeDays = 14, costCents = 1299)
        val t = Subscriptions.nextTerm(stream, today)!!
        // Ende 14.3. wäre bis 28.2. zu kündigen gewesen → nächstes Ende 14.4., kündigen bis 31.3.
        assertEquals(SubscriptionTerm(LocalDate.of(2026, 4, 14), LocalDate.of(2026, 3, 31)), t)
        assertNull(Subscriptions.nextTerm(stream.copy(cancelledTo = "2026-04-14"), today))
        assertEquals(433, Subscriptions.monthlyCents(stream.copy(costCents = 1299, interval = BillingInterval.QUARTERLY)))
    }

    @Test
    fun sizeHistoryAndShareText() {
        val old = SizeProfileData("k", shoes = "31", clothing = "122", updatedOn = "2025-09-01")
        val new = Sizes.update(old, old.copy(shoes = "32", heightCm = 128), today)
        assertEquals(listOf("shoes", "height"), new.history.map { it.field })
        assertEquals("2026-03-02", new.updatedOn)
        val txt = Sizes.shareText("Lena", new)
        assertTrue("Schuhgröße: 32" in txt && "128 cm" in txt && "Stand 2.3.2026" in txt, txt)
    }

    @Test
    fun pollsAndCapsule() {
        val p = FamilyPollData("Sonntag?", listOf("Kino", "Schwimmbad", "Brettspiele"), votes = mapOf("a" to listOf(1), "b" to listOf(1), "c" to listOf(2)))
        assertEquals(listOf(0, 2, 1), FamilyPolls.counts(p))
        assertEquals(listOf(1), FamilyPolls.winners(p))
        assertEquals(listOf(2), FamilyPolls.cleanVote(p, listOf(2, 0, 9)))
        assertEquals(listOf(0, 2), FamilyPolls.cleanVote(p.copy(multiple = true), listOf(2, 0, 9, 2)))
        assertEquals(LocalDate.of(2034, 5, 3), TimeCapsule.eighteenth("2016-05-03"))
        val letter = MemoryData(MemoryKind.LETTER, "Liebe Lena …", "k", date = "2026-03-01", unlockOn = "2034-05-03")
        assertTrue(TimeCapsule.isLocked(letter, today))
        assertFalse(TimeCapsule.isLocked(letter, LocalDate.of(2034, 5, 3)))
        assertEquals("", TimeCapsule.teaserOf(letter).text)
    }
}
