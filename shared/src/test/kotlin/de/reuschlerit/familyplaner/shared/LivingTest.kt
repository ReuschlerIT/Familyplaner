package de.reuschlerit.familyplaner.shared

import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.*

/** Version 0.10.0: Szenen, Ortsautomatik, Vorrat, Tagesablauf, Abfahrten, Müll-Wohnorte, Bewegungsmelder. */
class LivingTest {
    @Test
    fun sceneActionsAreValidated() {
        assertTrue(SmartScenes.validAction(SmartAction("light.*", "off")))
        assertTrue(SmartScenes.validAction(SmartAction("switch.steckdose_tv", "on")))
        assertFalse(SmartScenes.validAction(SmartAction("lock.*", "off")), "Sammelschaltung nur für harmlose Geräte")
        assertFalse(SmartScenes.validAction(SmartAction("light.flur; rm", "on")))
    }

    @Test
    fun automationFiresOnFirstArrivalInTheDark() {
        val a = SmartAutomationData("Licht", SmartTrigger.FIRST_ARRIVES, "zone", onlyDark = true)
        val winterEvening = LocalDateTime.of(2026, 12, 18, 17, 30)
        val summerEvening = LocalDateTime.of(2026, 6, 18, 17, 30)
        assertTrue(SmartScenes.fires(a, "m1", inside = true, othersInside = 0, at = winterEvening))
        assertFalse(SmartScenes.fires(a, "m1", inside = true, othersInside = 1, at = winterEvening), "jemand ist schon da")
        assertFalse(SmartScenes.fires(a, "m1", inside = true, othersInside = 0, at = summerEvening), "noch hell")
        assertFalse(SmartScenes.fires(a.copy(active = false), "m1", true, 0, winterEvening))
        val leave = SmartAutomationData("Aus", SmartTrigger.LAST_LEAVES, "zone", fromMinute = 22 * 60, toMinute = 6 * 60)
        assertTrue(SmartScenes.fires(leave, "m1", inside = false, othersInside = 0, at = LocalDateTime.of(2026, 1, 1, 23, 0)))
        assertFalse(SmartScenes.fires(leave, "m1", inside = false, othersInside = 0, at = LocalDateTime.of(2026, 1, 1, 12, 0)))
        val mama = SmartAutomationData("Mama", SmartTrigger.MEMBER_ARRIVES, "zone", memberId = "mama")
        assertTrue(SmartScenes.fires(mama, "mama", true, 3, winterEvening))
        assertFalse(SmartScenes.fires(mama, "papa", true, 3, winterEvening))
    }

    @Test
    fun pantryLowAndExpiring() {
        val today = LocalDate.of(2026, 12, 18)
        val milk = PantryItemData("Milch", quantity = 0, expiresOn = "2026-12-19")
        val pasta = PantryItemData("Nudeln", quantity = 3, minQuantity = 1, expiresOn = "2027-06-01")
        assertTrue(Pantry.isLow(milk))
        assertFalse(Pantry.isLow(pasta))
        assertEquals(1L, Pantry.daysLeft(milk, today))
        assertEquals(emptyList(), Pantry.expiring(listOf(pasta, milk), today), "leer = nichts läuft ab")
        val yogurt = milk.copy(name = "Joghurt", quantity = 2)
        assertEquals(listOf(yogurt), Pantry.expiring(listOf(pasta, milk, yogurt), today))
        assertTrue(Pantry.validBarcode("4001234567890"))
        assertFalse(Pantry.validBarcode("40012a"))
        assertTrue(Pantry.matches(ShoppingItemData(" milch "), milk))
        assertFalse(Pantry.matches(ShoppingItemData("Milch", checked = true), milk))
    }

    @Test
    fun shopsComeFromStoreZones() {
        val zones = listOf(ZoneData("Zuhause", 0.0, 0.0), ZoneData("Bäcker", 0.0, 0.0, store = true), ZoneData("Aldi", 0.0, 0.0, store = true))
        assertEquals(listOf("Aldi", "Bäcker"), Shops.names(zones))
        val items = listOf(ShoppingItemData("Brot", store = "Bäcker"), ShoppingItemData("Milch"), ShoppingItemData("Wurst", store = "Aldi"))
        assertEquals(listOf("Brot"), Shops.openFor(items, "bäcker").map { it.name })
        assertEquals(setOf("Brot", "Milch"), Shops.openFor(items, "Bäcker", includeAny = true).map { it.name }.toSet())
    }

    @Test
    fun dayPlanTickingAndMerge() {
        val today = LocalDate.of(2026, 12, 18) // Freitag
        val steps = listOf(DayPlanStep("a", "Zähne putzen", "🪥"), DayPlanStep("b", "Schultasche", "🎒"))
        val p = DayPlanData("kind", "Morgens", steps = steps, from = "06:30", to = "07:30")
        assertTrue(DayPlans.today(p, today))
        assertFalse(DayPlans.today(p, today.plusDays(1)), "Samstag nicht")
        assertTrue(DayPlans.current(p, today.atTime(7, 0)))
        assertFalse(DayPlans.current(p, today.atTime(8, 0)))
        val one = DayPlans.toggle(p, today, "a")
        assertEquals(setOf("a"), DayPlans.doneOn(one, today))
        val both = DayPlans.toggle(one, today, "b")
        assertTrue(DayPlans.complete(both, today))
        assertEquals(setOf("b"), DayPlans.doneOn(DayPlans.toggle(both, today, "a"), today))

        // Kind darf nur Häkchen ändern: neue Schritte, Titel und alte Tage werden ignoriert
        val old = p.copy(done = mapOf("2026-12-01" to listOf("a")))
        val hacked = both.copy(title = "Frei!", steps = steps.take(1), done = both.done + ("2026-12-01" to emptyList()) + (today.toString() to listOf("a", "b", "x")))
        val merged = DayPlans.mergeDone(old, hacked, today)
        assertEquals("Morgens", merged.title)
        assertEquals(2, merged.steps.size)
        assertEquals(listOf("a", "b"), merged.done[today.toString()])
        assertEquals(listOf("a"), merged.done["2026-12-01"])
    }

    @Test
    fun timetableFromPhotoText() {
        val ocr = """
            Linie 5 Richtung Bahnhof
            Montag - Freitag
            6 | 05 25 45
            7 | 05 35
            Abfahrt auch 12:10 und 9.40
        """.trimIndent()
        assertEquals(listOf("06:05", "06:25", "06:45", "07:05", "07:35", "09:40", "12:10"), Departures.parseTimes(ocr))
        assertEquals(DayType.SUNDAY, Departures.dayType(LocalDate.of(2026, 12, 25), setOf(LocalDate.of(2026, 12, 25))))
        assertEquals(DayType.SATURDAY, Departures.dayType(LocalDate.of(2026, 12, 19)))
    }

    @Test
    fun nextDeparturesRespectWalkAndDayType() {
        val line = TransitLine("5", "Bahnhof", times = mapOf(
            DayType.WEEKDAY to listOf("07:00", "07:10", "07:20"),
            DayType.SATURDAY to listOf("08:00"),
        ))
        val stop = StopTimetableData("Rathaus", listOf(line), walkMinutes = 5)
        val now = LocalDateTime.of(2026, 12, 18, 7, 6) // Freitag
        val next = Departures.next(listOf(stop), now)
        assertEquals(listOf("07:20"), next.map { it.at.toLocalTime().toString() }, "07:10 schafft man nicht mehr")
        assertEquals(14L, Departures.inMinutes(next.first(), now))
        // Abends: morgen ist Samstag → Samstagsfahrplan
        val evening = Departures.next(listOf(stop), LocalDateTime.of(2026, 12, 18, 20, 0))
        assertEquals(listOf(LocalDateTime.of(2026, 12, 19, 8, 0)), evening.map { it.at })
    }

    @Test
    fun wastePlacesKeepOldIdsAndOwnResponsibles() {
        val s = Waste.withPlace(WasteSettingsData(responsible = mapOf(WasteKind.REST to "papa")),
            WastePlace("oma", "Oma", "https://x/oma.ics", responsible = mapOf(WasteKind.REST to "lena")))
        assertEquals(listOf(Waste.MAIN, "oma"), Waste.places(s).map { it.id })
        val date = LocalDate.of(2026, 12, 18)
        assertEquals("papa", Waste.responsibleFor(s, WastePickupData(date.toString(), WasteKind.REST, "Rest"), date))
        assertEquals("lena", Waste.responsibleFor(s, WastePickupData(date.toString(), WasteKind.REST, "Rest", placeId = "oma"), date))
        // Hauptwohnort: gleiche IDs wie vor 0.10.0 (keine doppelten Termine nach dem Update)
        assertEquals(WastePickupData.idFor("2026-12-18", WasteKind.REST, "Rest"), WastePickupData.idFor("2026-12-18", WasteKind.REST, "Rest", ""))
        assertNotEquals(WastePickupData.idFor("2026-12-18", WasteKind.REST, "Rest"), WastePickupData.idFor("2026-12-18", WasteKind.REST, "Rest", "oma"))
        assertEquals(listOf(Waste.MAIN), Waste.places(Waste.withoutPlace(s, "oma")).map { it.id })
    }

    @Test
    fun motionSensorWakesScreen() {
        val cfg = InfoscreenConfig(nightFrom = 22, nightTo = 6, motionEntity = "binary_sensor.flur_bewegung", motionMinutes = 5)
        val now = 10_000_000L
        assertFalse(cfg.isDark(12, null, now), "tagsüber nur Nachtruhe-Modus")
        assertTrue(cfg.isDark(23, null, now))
        assertFalse(cfg.isDark(23, now - 60_000, now))
        assertTrue(cfg.isDark(23, now - 6 * 60_000, now))
        assertTrue(cfg.copy(motionMode = "ALWAYS").isDark(12, now - 6 * 60_000, now))
        assertNull(cfg.copy(motionEntity = "light.x; drop").sanitized().motionEntity)
    }
}
