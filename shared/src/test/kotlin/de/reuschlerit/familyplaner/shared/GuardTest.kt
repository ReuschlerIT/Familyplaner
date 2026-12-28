package de.reuschlerit.familyplaner.shared

import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.*

class GuardTest {
    @Test
    fun powerAndVolumeKeysOnlyWithPin() {
        val now = 1_800_000_000_000L; val today = LocalDate.of(2027, 1, 15)
        val r = DeviceRulesData("kid", powerPin = true, volumePin = true)
        assertTrue(Guard.powerLocked(r, now)); assertTrue(Guard.volumeLocked(r, now))
        assertFalse(Guard.powerLocked(null, now)); assertFalse(Guard.powerLocked(DeviceRulesData("kid"), now))
        assertFalse(Guard.volumeLocked(r.copy(enabled = false), now))
        // PIN für eine Taste gibt nur diese frei, und nur für die gewählte Zeit
        val p = Guard.pinUnlock(r, Guard.KEY_POWER, Guard.POWER_MINUTES, today, now)
        assertFalse(Guard.powerLocked(p, now)); assertTrue(Guard.volumeLocked(p, now))
        assertTrue(Guard.powerLocked(p, now + Guard.POWER_MINUTES * 60_000L))
        assertTrue(Guard.powerLocked(Guard.endUnlocks(p), now))
        // „Alles frei“ gilt auch für die Tasten
        val all = Guard.pinUnlock(r, null, 10, today, now)
        assertFalse(Guard.powerLocked(all, now)); assertFalse(Guard.volumeLocked(all, now))
    }

    @Test
    fun batteryWarningOnlyWhenLowAndUnplugged() {
        assertTrue(Guard.batteryWarning(15, false)); assertTrue(Guard.batteryWarning(1, false))
        assertFalse(Guard.batteryWarning(16, false)); assertFalse(Guard.batteryWarning(5, true)); assertFalse(Guard.batteryWarning(null, false))
    }

    private val mon = LocalDateTime.of(2027, 3, 1, 15, 0) // Montag
    private val ms = 1_000_000L

    @Test
    fun limitsAndWindows() {
        val r = DeviceRulesData("kind", dailyMinutes = 60, perDay = mapOf(6 to 120, 7 to 120),
            blockedTimes = listOf(TimeWindow("20:00", "07:00"), TimeWindow("08:00", "13:00", (1..5).toList())),
            apps = listOf(AppRule("game", mode = AppMode.LIMITED, dailyMinutes = 20), AppRule("tiktok", mode = AppMode.BLOCKED), AppRule("phone", mode = AppMode.ALWAYS)))
        assertTrue(Guard.decide(r, "browser", mon, ms, 30).allowed)
        assertEquals(30, Guard.decide(r, "browser", mon, ms, 30).remainingMinutes)
        assertEquals(Guard.Reason.DAILY_LIMIT, Guard.decide(r, "browser", mon, ms, 60).reason)
        assertEquals(Guard.Reason.APP_LIMIT, Guard.decide(r, "game", mon, ms, 30, 20).reason)
        assertEquals(Guard.Reason.APP_BLOCKED, Guard.decide(r, "tiktok", mon, ms, 0).reason)
        // Wochenende: 120 Minuten
        assertTrue(Guard.decide(r, "browser", LocalDateTime.of(2027, 3, 6, 15, 0), ms, 90).allowed)
        // Schlafenszeit abends und morgens am Folgetag, Schule nur werktags
        assertEquals(Guard.Reason.BLOCKED_TIME, Guard.decide(r, "browser", mon.withHour(21), ms, 0).reason)
        assertEquals(Guard.Reason.BLOCKED_TIME, Guard.decide(r, "browser", LocalDateTime.of(2027, 3, 2, 6, 30), ms, 0).reason)
        assertEquals(Guard.Reason.BLOCKED_TIME, Guard.decide(r, "browser", mon.withHour(9), ms, 0).reason)
        assertTrue(Guard.decide(r, "browser", LocalDateTime.of(2027, 3, 6, 9, 0), ms, 0).allowed)
        // „Immer erlaubt“ auch bei Sperre
        assertTrue(Guard.decide(r.copy(locked = true), "phone", mon, ms, 999).allowed)
        assertEquals(Guard.Reason.LOCKED, Guard.decide(r.copy(locked = true), "browser", mon, ms, 0).reason)
        // Neue Apps
        assertEquals(Guard.Reason.NEW_APP, Guard.decide(r.copy(newAppsBlocked = true), "neu", mon, ms, 0).reason)
        // Ausgeschaltet: alles erlaubt
        assertTrue(Guard.decide(r.copy(enabled = false, locked = true), "tiktok", mon, ms, 999).allowed)
    }

    @Test
    fun grantsAndRequests() {
        val today = LocalDate.of(2027, 3, 1)
        val r = DeviceRulesData("kind", dailyMinutes = 60, apps = listOf(AppRule("game", mode = AppMode.LIMITED, dailyMinutes = 20), AppRule("tiktok", mode = AppMode.BLOCKED)))
        val more = Guard.applyRequest(r, GuardRequestData("kind", GuardRequestKind.MORE_TIME), 30, "papa", today, ms)
        assertEquals(30, Guard.decide(more, "browser", mon, ms, 60).remainingMinutes)
        val unlock = Guard.applyRequest(r.copy(locked = true), GuardRequestData("kind", GuardRequestKind.UNLOCK), 15, "papa", today, ms)
        assertTrue(Guard.decide(unlock, "tiktok", mon, ms + 60_000, 999).allowed)
        assertFalse(Guard.decide(unlock, "tiktok", mon, ms + 16 * 60_000, 999).allowed)
        // App-Anfrage: gesperrte App für 30 Min., Zeitlimit-App bekommt Minuten, 0 = dauerhaft
        val app = Guard.applyRequest(r, GuardRequestData("kind", GuardRequestKind.APP, pkg = "tiktok"), 30, "papa", today, ms)
        assertTrue(Guard.decide(app, "tiktok", mon, ms + 60_000, 0).allowed)
        val game = Guard.applyRequest(r, GuardRequestData("kind", GuardRequestKind.APP, pkg = "game"), 10, "papa", today, ms)
        assertTrue(Guard.decide(game, "game", mon, ms, 0, 25).allowed)
        val forever = Guard.applyRequest(r, GuardRequestData("kind", GuardRequestKind.APP, pkg = "neu", appLabel = "Neu"), 0, "papa", today, ms)
        assertEquals(AppMode.ALLOWED, forever.apps.single { it.pkg == "neu" }.mode)
        // PIN-Freigabe und Aufräumen
        val pin = Guard.pinUnlock(r.copy(locked = true), null, 30, today, ms)
        assertTrue(Guard.decide(pin, "browser", mon, ms + 1000, 0).allowed)
        assertTrue(Guard.prune(pin, today, ms + 31 * 60_000).grants.isEmpty())
        assertEquals(1, Guard.prune(more, today.plusDays(1), ms).grants.size)
        assertTrue(Guard.prune(more, today.plusDays(2), ms).grants.isEmpty())
    }

    @Test
    fun pinHash() {
        val salt = Guard.newSalt()
        val s = GuardSettingsData(pinHash = Guard.hashPin("4711", salt), pinSalt = salt, pinSet = true)
        assertTrue(Guard.checkPin("4711", s))
        assertFalse(Guard.checkPin("4712", s))
        assertFalse(Guard.checkPin("abc", s))
        assertFalse(Guard.validPin("123"))
        assertTrue(Guard.validPin("12345678"))
        assertEquals("1 Std. 30 Min.", Guard.minutesText(90))
    }

    /** 0.14.1: Bildschirmsperre gilt für alles (auch „Immer erlaubt“, auch pausiert) und endet mit der Eltern-PIN. */
    @Test
    fun screenLock() {
        val r = DeviceRulesData("kind", apps = listOf(AppRule("phone", mode = AppMode.ALWAYS)), screenLocked = true)
        assertTrue(Guard.decide(r, "phone", mon, ms, 0).allowed, "„Immer erlaubt“ bleibt auch bei Bildschirmsperre nutzbar (0.14.6)")
        assertEquals(Guard.Reason.SCREEN_LOCKED, Guard.decide(r, null, mon, ms, 0).reason)
        assertEquals(Guard.Reason.SCREEN_LOCKED, Guard.decide(r.copy(enabled = false), "browser", mon, ms, 0).reason)
        val granted = r.copy(grants = listOf(Grant(GrantKind.UNLOCK_UNTIL, until = ms + 60_000, at = ms)))
        assertEquals(Guard.Reason.SCREEN_LOCKED, Guard.decide(granted, "browser", mon, ms, 0).reason, "alte Freigabe hebt die Sperre nicht auf")
        val unlocked = Guard.pinUnlock(r, "com.game", 30, mon.toLocalDate(), ms)
        assertFalse(unlocked.screenLocked)
        assertTrue(unlocked.grants.isEmpty(), "keine befristete Freigabe, nur Sperre weg")
        assertTrue(Guard.decide(unlocked, "browser", mon, ms, 0).allowed)
    }

    /** 0.14.1: Status „bis Tagesende“ ohne LocalDate.ofInstant (gibt es erst ab Android 14). */
    @Test
    fun statusUntilEndOfDay() {
        val zone = java.time.ZoneId.of("Europe/Berlin")
        val set = java.time.ZonedDateTime.of(2027, 3, 1, 15, 0, 0, 0, zone).toInstant().toEpochMilli()
        val s = MemberStatusData("m", "🏠", "ist zu Hause", set)
        assertTrue(s.isCurrent(set + 8 * 3_600_000L, zone))
        assertFalse(s.isCurrent(set + 10 * 3_600_000L, zone))
    }


    /** 0.14.3: „Gesperrt mit PIN“ – gesperrt, nach PIN-Freigabe für die App nutzbar; altes Format bleibt „Gesperrt“. */
    @Test
    fun appWithPin() {
        val r = DeviceRulesData("kind", apps = listOf(AppRule("game", mode = AppMode.BLOCKED, pin = true), AppRule("tiktok", mode = AppMode.BLOCKED)))
        assertEquals(Guard.Reason.APP_PIN, Guard.decide(r, "game", mon, ms, 0).reason)
        assertEquals(Guard.Reason.APP_BLOCKED, Guard.decide(r, "tiktok", mon, ms, 0).reason)
        val unlocked = Guard.pinUnlock(r, "game", 30, mon.toLocalDate(), ms)
        assertTrue(Guard.decide(unlocked, "game", mon, ms + 60_000, 0).allowed)
        assertEquals(Guard.Reason.APP_PIN, Guard.decide(unlocked, "game", mon, ms + 31 * 60_000, 0).reason, "nach Ablauf wieder gesperrt")
        assertEquals(Guard.Reason.APP_BLOCKED, Guard.decide(unlocked, "tiktok", mon, ms + 60_000, 0).reason)
        // Ältere Apps ohne das Feld „pin“ lesen die Regel als normal gesperrt
        val old = FamilyJson.decodeFromString(AppRule.serializer(), """{"pkg":"game","mode":"BLOCKED"}""")
        assertFalse(old.pinLocked)
    }


    /** 0.14.5: Sperrzeiten wie am Kindgerät eingestellt – Freitag 20:30 ist „Wochenende“ (Fr/Sa 20:10–10:00). */
    @Test
    fun blockedTimesFridayEvening() {
        val r = DeviceRulesData("kind", blockedTimes = listOf(
            TimeWindow("20:00", "07:00", listOf(1, 2, 3, 4, 7), "Schlafenszeit"),
            TimeWindow("07:45", "14:30", listOf(1, 2, 3, 4, 5), "Schule"),
            TimeWindow("20:10", "10:00", listOf(5, 6), "Wochenende"),
        ), apps = listOf(AppRule("com.android.chrome", mode = AppMode.ALLOWED)))
        val fri = java.time.LocalDateTime.of(2026, 12, 18, 20, 30)
        val d = Guard.decide(r, "com.android.chrome", fri, 0, 0)
        assertEquals(Guard.Reason.BLOCKED_TIME, d.reason)
        assertEquals("Wochenende", d.window?.label)
        assertTrue(Guard.hardLock(d.reason))
        assertEquals(Guard.Reason.BLOCKED_TIME, Guard.decide(r, null, fri, 0, 0).reason, "auch fürs ganze Gerät")
        // Samstag 09:59 noch gesperrt, 10:00 frei
        assertFalse(Guard.decide(r, null, java.time.LocalDateTime.of(2026, 12, 19, 9, 59), 0, 0).allowed)
        assertTrue(Guard.decide(r, null, java.time.LocalDateTime.of(2026, 12, 19, 10, 0), 0, 0).allowed)
        // Freitag 20:05: Schlafenszeit gilt freitags nicht, Wochenende erst ab 20:10
        assertTrue(Guard.decide(r, null, java.time.LocalDateTime.of(2026, 12, 18, 20, 5), 0, 0).allowed)
        // Eltern-PIN-Freigabe hebt die Sperrzeit auf
        val ms = fri.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val unlocked = r.copy(grants = listOf(Grant(GrantKind.UNLOCK_UNTIL, until = ms + 30 * 60_000L)))
        assertTrue(Guard.decide(unlocked, null, fri, ms, 0).allowed)
        assertFalse(Guard.hardLock(Guard.Reason.APP_BLOCKED))
    }


    /** 0.14.7: Eltern beenden eine PIN-Freigabe – danach gilt wieder die Sperrzeit; Launcher-Feld abwärtskompatibel. */
    @Test
    fun endUnlocksAndLauncher() {
        val fri = java.time.LocalDateTime.of(2026, 12, 18, 22, 0)
        val ms = fri.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val r = DeviceRulesData("kind", blockedTimes = listOf(TimeWindow("21:45", "10:00", listOf(5, 6), "Wochenende")), grants = listOf(
            Grant(GrantKind.UNLOCK_UNTIL, until = ms + 10 * 60_000L), Grant(GrantKind.APP_UNTIL, pkg = "game", until = ms + 60_000L),
            Grant(GrantKind.EXTRA_MINUTES, date = "2026-12-18", minutes = 15)))
        assertTrue(Guard.decide(r, null, fri, ms, 0).allowed)
        val ended = Guard.endUnlocks(r)
        assertEquals(Guard.Reason.BLOCKED_TIME, Guard.decide(ended, null, fri, ms, 0).reason)
        assertEquals(listOf(GrantKind.EXTRA_MINUTES), ended.grants.map { it.kind }, "Zusatzminuten bleiben")
        assertTrue(1 in Guard.PIN_MINUTES && 5 in Guard.PIN_MINUTES && 10 in Guard.PIN_MINUTES)
        val old = FamilyJson.decodeFromString(DeviceRulesData.serializer(), """{"memberId":"kind"}""")
        assertFalse(old.launcher)
        assertTrue(old.launcherEmergency, "Notruf auf der Startseite standardmäßig an (0.14.8)")
        assertFalse(old.launcherSos)
    }


    @Test
    fun deviceRulesCapsAndCommands() {
        val acc = mapOf(Module.CHAT to PermissionLevel.WRITE, Module.GAMES to PermissionLevel.READ, Module.MAP to PermissionLevel.NONE)
        val c = Guard.capped(acc, mapOf(Module.CHAT to PermissionLevel.NONE, Module.GAMES to PermissionLevel.WRITE, Module.MAP to PermissionLevel.READ))
        assertEquals(PermissionLevel.NONE, c[Module.CHAT])
        assertEquals(PermissionLevel.READ, c[Module.GAMES])   // nie mehr als das Konto
        assertEquals(PermissionLevel.NONE, c[Module.MAP])
        assertNotEquals(DeviceRulesData.idFor("m"), DeviceRulesData.idFor("m", "d"))
        assertEquals(DeviceRulesData.idFor("m"), DeviceRulesData.idFor("m", null))
        val all = GuardCommandData("m", GuardCommandKind.RING)
        assertTrue(Guard.commandFor(all, "d", ownRules = false))
        assertFalse(Guard.commandFor(all, "d", ownRules = true))
        assertTrue(Guard.commandFor(all.copy(deviceId = "d"), "d", ownRules = true))
        assertFalse(Guard.commandFor(all.copy(deviceId = "x"), "d", ownRules = false))
    }
}
