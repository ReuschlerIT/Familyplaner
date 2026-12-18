package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.test.*

/** Version 0.11.0: Suche in den Inhalten. */
class SearchTest {
    private fun <T> rec(type: String, id: String, ser: KSerializer<T>, data: T) = Triple(type, id, FamilyJson.encodeToJsonElement(ser, data).jsonObject)

    private val records = listOf(
        rec(RecordTypes.EVENT, "e1", EventData.serializer(), EventData("Zahnarzt Lena", 0L, 0L, location = "Praxis Dr. Muster", notes = "Versichertenkarte mitnehmen")),
        rec(RecordTypes.SHOPPING_ITEM, "s1", ShoppingItemData.serializer(), ShoppingItemData("Milch", store = "Bäcker")),
        rec(RecordTypes.PANTRY_ITEM, "p1", PantryItemData.serializer(), PantryItemData("Hafermilch", brand = "Müller")),
        rec(RecordTypes.CHAT_MESSAGE, "c1", ChatMessageData.serializer(), ChatMessageData("chat1", "Wer holt heute die Milch?")),
        rec(RecordTypes.CODE, "k1", CodeData.serializer(), CodeData(CodeKind.entries.first(), "WLAN Zuhause", value = "geheimes-passwort-123", note = "Milch-Router")),
        rec(RecordTypes.CYCLE_DAY, "x1", CycleDayData.serializer(), CycleDayData("2026-12-01", symptoms = listOf("Milch"))),
    )

    @Test
    fun findsContentAcrossAreasTitleFirst() {
        val hits = ContentSearch.search(records, "milch")
        // „Milch“ als ganzes Wort vor „Hafermilch“
        assertEquals(listOf("s1", "c1", "p1"), hits.map { it.id }, hits.toString())
        assertEquals("Milch", hits.first().title)
        assertNull(hits.first().snippet, "Treffer im Titel braucht keinen Ausschnitt")
        val hit = ContentSearch.search(records, "mitnehmen").single()
        assertEquals("Zahnarzt Lena", hit.title)
        assertEquals("Versichertenkarte mitnehmen", hit.snippet)
    }

    @Test
    fun allWordsMustMatchAndUmlautsAreFolded() {
        assertEquals(listOf("e1"), ContentSearch.search(records, "zahn lena").map { it.id })
        assertEquals(listOf("e1"), ContentSearch.search(records, "versichertenkarte").map { it.id })
        assertEquals(listOf("p1"), ContentSearch.search(records, "mueller").map { it.id })
        assertEquals(listOf("s1"), ContentSearch.search(records, "Baecker").map { it.id })
        assertTrue(ContentSearch.search(records, "zahn milch").isEmpty())
        assertTrue(ContentSearch.search(records, " ").isEmpty())
    }

    @Test
    fun secretsAndPrivateDataAreNeverSearched() {
        assertTrue(ContentSearch.search(records, "geheimes").isEmpty(), "Passwörter von Codes nie")
        assertTrue(ContentSearch.search(records, "router").isEmpty(), "Notizen von Codes nie")
        assertEquals(listOf("k1"), ContentSearch.search(records, "wlan").map { it.id })
        assertTrue(ContentSearch.search(records, "milch").none { it.type == RecordTypes.CYCLE_DAY }, "Periodenkalender nie")
    }

    @Test
    fun nestedTextIsFound() {
        val stop = rec(RecordTypes.STOP_TIMETABLE, "t1", StopTimetableData.serializer(),
            StopTimetableData("Rathaus", listOf(TransitLine("5", "Hauptbahnhof"))))
        val plan = rec(RecordTypes.DAY_PLAN, "d1", DayPlanData.serializer(),
            DayPlanData("kind", "Morgens", steps = listOf(DayPlanStep("a", "Schultasche packen", "🎒"))))
        assertEquals(listOf("t1"), ContentSearch.search(listOf(stop, plan), "hauptbahnhof").map { it.id })
        val h = ContentSearch.search(listOf(stop, plan), "schultasche").single()
        assertEquals("Morgens", h.title)
        assertEquals("Schultasche packen", h.snippet)
    }

    @Test
    fun longTextGetsShortSnippet() {
        val long = "Am Wochenende " + "bla ".repeat(30) + "kommt Oma zu Besuch und bringt Kuchen mit " + "bla ".repeat(30)
        val s = ContentSearch.snippetOf(long, listOf("oma"))
        assertTrue(s.contains("Oma"), s)
        assertTrue(s.length <= 75, s)
        assertTrue(s.startsWith("…"))
    }

    @Test
    fun ticketStatesAndNextMonth() {
        val t = CodeData(CodeKind.TICKET, "D-Ticket", validFrom = "2027-03-01", validTo = "2027-03-31", holderId = "kind")
        fun d(s: String) = java.time.LocalDate.parse(s)
        assertEquals(Tickets.State.NOT_YET, Tickets.state(t, d("2027-02-28")))
        assertEquals(Tickets.State.VALID, Tickets.state(t, d("2027-03-10")))
        assertEquals(Tickets.State.EXPIRES_SOON, Tickets.state(t, d("2027-03-29")))
        assertEquals(Tickets.State.EXPIRED, Tickets.state(t, d("2027-04-01")))
        val n = Tickets.nextMonth(t)
        assertEquals("2027-04-01", n.validFrom); assertEquals("2027-04-30", n.validTo)
        assertEquals("2028-02-29" , Tickets.month(d("2028-02-10")).second)
        assertTrue(Codes.visibleTo(t, "papa", "kind"))
        assertFalse(Codes.visibleTo(t.copy(kind = CodeKind.CARD), "papa", "kind"))
        assertEquals(setOf("papa", "kind", "mama"), Tickets.viewers(t.copy(sharedWith = listOf("mama")), "papa"))
    }
}
