package de.reuschlerit.familyplaner.shared

import kotlin.test.*

class SharedTest {
    @Test
    fun inviteCodeFormatting() {
        assertEquals("K7QX-M4PR", InviteCodes.format("k7qx m4pr"))
        assertTrue(InviteCodes.isWellFormed("K7QX-M4PR"))
        assertFalse(InviteCodes.isWellFormed("K7QX-M4P"))
        // Verwechselbare Zeichen sind nicht im Alphabet.
        assertTrue("0O1IL".none { it in InviteCodes.ALPHABET })
    }

    @Test
    fun joinUriContainsServerAndCode() {
        val uri = InviteCodes.joinUri("https://familie.example.de", "K7QX-M4PR")
        assertEquals("familyplaner://join?server=https%3A%2F%2Ffamilie.example.de&code=K7QXM4PR", uri)
    }

    @Test
    fun householdBookNeverInChildTemplates() {
        PermissionTemplate.entries.forEach { t ->
            assertEquals(PermissionLevel.NONE, Permissions.template(t)[Module.HOUSEHOLD_BOOK])
        }
        assertEquals(Module.entries.size, Permissions.template(PermissionTemplate.TEEN).size)
    }

    @Test
    fun eventJsonIgnoresUnknownFields() {
        val ev = FamilyJson.decodeFromString(EventData.serializer(), """{"title":"X","start":1,"end":2,"neuesFeld":true}""")
        assertEquals(ChildVisibility.FULL, ev.childVisibility)
    }
}

class RecurrenceTest {
    private val zone = java.time.ZoneId.of("Europe/Berlin")

    @Test
    fun weeklyOccurrencesKeepLocalTimeAcrossDst() {
        // 20.03.2026 10:00 Berlin (Winterzeit) → eine Woche später Sommerzeit, weiterhin 10:00
        val start = java.time.ZonedDateTime.of(2026, 3, 20, 10, 0, 0, 0, zone).toInstant().toEpochMilli()
        val next = Recurrences.next(start, Recurrence.WEEKLY, zone)
        assertEquals(10, java.time.Instant.ofEpochMilli(next).atZone(zone).hour)
    }

    @Test
    fun occurrencesInRangeAndUntil() {
        val day = 86_400_000L
        val start = 1_000 * day
        val list = Recurrences.occurrences(start, start + 3_600_000, Recurrence.DAILY, start + 5 * day, start + 2 * day, start + 30 * day, java.time.ZoneOffset.UTC)
        assertEquals(listOf(2L, 3L, 4L, 5L).map { start + it * day }, list)
    }

    @Test
    fun weatherTips() {
        assertEquals("Regenjacke anziehen!", WeatherTips.tip(5.0, 12.0, 70, 61))
        assertEquals("Heiß: Sonnencreme, Kappe und viel trinken!", WeatherTips.tip(18.0, 30.0, 0, 0))
    }
}

class DateHintsTest {
    // Donnerstag, 10.12.2026, 12:00
    private val now = java.time.LocalDateTime.of(2026, 12, 10, 12, 0)

    @Test
    fun weekdayAndTime() {
        val h = DateHints.parse("Freitag 15 Uhr Zahnarzt", now)!!
        assertEquals(java.time.LocalDateTime.of(2026, 12, 11, 15, 0), h.start)
        assertTrue(h.hasTime)
    }

    @Test
    fun relativeDaysAndMinutes() {
        assertEquals(java.time.LocalDateTime.of(2026, 12, 11, 9, 30), DateHints.parse("Morgen um 9:30 Training", now)!!.start)
        assertEquals(java.time.LocalDateTime.of(2026, 12, 12, 16, 45), DateHints.parse("übermorgen 16.45 Uhr", now)!!.start)
    }

    @Test
    fun explicitDateRollsIntoNextYear() {
        val h = DateHints.parse("Elternabend am 14.1. um 19 Uhr", now)!!
        assertEquals(java.time.LocalDateTime.of(2027, 1, 14, 19, 0), h.start)
        val d = DateHints.parse("Party am 24.12.", now)!!
        assertFalse(d.hasTime)
        assertEquals(java.time.LocalDate.of(2026, 12, 24), d.start.toLocalDate())
    }

    @Test
    fun noDateMeansNull() {
        assertNull(DateHints.parse("Hast du an die Milch gedacht?", now))
    }

    @Test
    fun shoppingCategories() {
        assertEquals("Obst & Gemüse", ShoppingCategories.guess("Äpfel"))
        assertEquals("Vorrat", ShoppingCategories.guess("Reis"))
        assertEquals("Milch & Käse", ShoppingCategories.guess("Eier"))
        assertNull(ShoppingCategories.guess("Geschenkpapier"))
    }
}

class LocationTest {
    @Test
    fun distanceAndZones() {
        val d = Geo.distance(50.9787, 11.0328, 50.9877, 11.0328)
        assertTrue(d in 990.0..1010.0, "d=$d")
        val z = ZoneData("Schule", 50.9787, 11.0328, 200, days = listOf(1, 2, 3, 4, 5), fromMinute = 450, toMinute = 810)
        assertTrue(z.contains(50.9790, 11.0330))
        val berlin = java.time.ZoneId.of("Europe/Berlin")
        assertTrue(z.activeAt(java.time.ZonedDateTime.of(2026, 12, 10, 8, 0, 0, 0, berlin)))   // Donnerstag 8:00
        assertFalse(z.activeAt(java.time.ZonedDateTime.of(2026, 12, 10, 14, 0, 0, 0, berlin)))  // nach 13:30
        assertFalse(z.activeAt(java.time.ZonedDateTime.of(2026, 12, 12, 8, 0, 0, 0, berlin)))   // Samstag
    }

    @Test
    fun staysForTimeline() {
        val t = 1_000_000_000_000L
        val pts = (0..10).map { LocationPoint(50.0, 11.0 + it * 0.00001, at = t + it * 120_000L) } +   // 20 Min. am selben Ort
            listOf(LocationPoint(50.01, 11.0, at = t + 1_400_000), LocationPoint(50.02, 11.0, at = t + 1_500_000)) // unterwegs
        val stays = Geo.stays(pts)
        assertEquals(1, stays.size)
        assertEquals(t, stays.single().from)
        assertEquals(t + 1_200_000, stays.single().to)
    }

    @Test
    fun notificationPrefsDefaultsAndQuietHours() {
        val p = NotificationPrefs(quietFrom = 21 * 60, quietTo = 7 * 60)
        assertTrue(p.inQuietHours(23 * 60))
        assertTrue(p.inQuietHours(6 * 60))
        assertFalse(p.inQuietHours(12 * 60))
        assertFalse(p.enabled(NotificationKind.CHAT_REACTION, Role.PARENT))
        assertFalse(p.enabled(NotificationKind.ZONE, Role.CHILD))
        assertTrue(NotificationPrefs(overrides = mapOf(NotificationKind.SOS to false)).enabled(NotificationKind.SOS, Role.CHILD))
    }

    @Test
    fun derivedPermissions() {
        // Ohne eigene Einstellung: wie der bisherige Bereich
        val l = Permissions.withDerived(mapOf(Module.TASKS to PermissionLevel.WRITE, Module.HOME to PermissionLevel.READ))
        assertEquals(PermissionLevel.WRITE, l[Module.DAY_PLANS])
        assertEquals(PermissionLevel.WRITE, l[Module.ROUTINES])
        assertEquals(PermissionLevel.READ, l[Module.LEVEL])
        // Eigene Einstellung gewinnt
        assertEquals(PermissionLevel.NONE, Permissions.withDerived(mapOf(Module.TASKS to PermissionLevel.WRITE, Module.DAY_PLANS to PermissionLevel.NONE))[Module.DAY_PLANS])
        // Ältere Apps bekommen die neuen Bereiche nicht
        assertFalse(Module.DAY_PLANS in Permissions.forApp(l, 45))
        assertTrue(Module.DAY_PLANS in Permissions.forApp(l, Permissions.DERIVED_SINCE_APP))
        // Vorlage „unter 10“: Tagesablauf lesbar (= abhaken)
        assertEquals(PermissionLevel.READ, Permissions.template(PermissionTemplate.CHILD_UNDER_10)[Module.DAY_PLANS])
        assertEquals(Module.DAY_PLANS, RecordTypes.moduleOf(RecordTypes.DAY_PLAN))
    }
}
