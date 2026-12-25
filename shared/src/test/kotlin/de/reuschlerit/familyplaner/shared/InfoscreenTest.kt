package de.reuschlerit.familyplaner.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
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
        val p = HomeLayouts.devicePermissions(layout(listOf("tasks", "shopping", "calls", "app:GALLERY", "app:CYCLE", "app:HOUSEHOLD_BOOK"), info))
        assertEquals(PermissionLevel.WRITE, p[Module.TASKS])
        assertEquals(PermissionLevel.WRITE, p[Module.SHOPPING])
        assertEquals(PermissionLevel.WRITE, p[Module.CALLS])
        assertEquals(PermissionLevel.READ, p[Module.GALLERY])
        // Private Bereiche lassen sich nicht freigeben
        assertEquals(PermissionLevel.NONE, p[Module.CYCLE])
        assertEquals(PermissionLevel.NONE, p[Module.HOUSEHOLD_BOOK])
    }

    @Test
    fun everyModuleHasItsOwnCard() {
        val keys = HomeLayouts.INFO_CARDS.map { it.first }
        assertFalse("apps" in keys)
        listOf(Module.WASTE, Module.POLLS, Module.MEMORIES, Module.SIZES, Module.SMART_HOME, Module.COUNTDOWNS, Module.GALLERY)
            .forEach { assertTrue(InfoApps.key(it) in keys, it.name) }
        // Privates nie als Kachel
        listOf(Module.CHAT, Module.CYCLE, Module.HOUSEHOLD_BOOK, Module.SUBSCRIPTIONS, Module.CARDS, Module.GAMES)
            .forEach { assertFalse(InfoApps.key(it) in keys, it.name) }
        // Neue Kacheln sind erst aus
        assertFalse(HomeLayouts.infoCards(null).any { it.startsWith(InfoApps.PREFIX) })
    }

    @Test
    fun legacyAppsCardBecomesSingleCards() {
        val info = InfoscreenConfig(apps = listOf("GALLERY", "BIRTHDAYS", "CYCLE"))
        val visible = HomeLayouts.infoCards(layout(listOf("today", "apps", "tasks"), info))
        assertEquals(listOf("today", "app:GALLERY", "app:BIRTHDAYS", "tasks"), visible.filter { it != "clock" && it in listOf("today", "app:GALLERY", "app:BIRTHDAYS", "tasks") })
        val p = HomeLayouts.devicePermissions(layout(listOf("today", "apps"), info))
        assertEquals(PermissionLevel.READ, p[Module.GALLERY])
        assertEquals(PermissionLevel.NONE, p[Module.CYCLE])
    }

    @Test
    fun appCardPermissions() {
        val read = HomeLayouts.devicePermissions(layout(listOf("app:WASTE", "app:SMART_HOME")))
        assertEquals(PermissionLevel.READ, read[Module.WASTE])
        assertEquals(PermissionLevel.READ, read[Module.SMART_HOME])
        val write = HomeLayouts.devicePermissions(layout(listOf("app:SMART_HOME"), InfoscreenConfig(cards = mapOf("app:SMART_HOME" to InfoCardOptions(interact = true)))))
        assertEquals(PermissionLevel.WRITE, write[Module.SMART_HOME])
    }

    @Test
    fun wasteCardShowsNextPickups() {
        val today = java.time.LocalDate.of(2026, 12, 17)
        val input = InfoAppInput(pickups = listOf(
            WastePickupData("2026-12-16", WasteKind.PAPER, "Papier"),
            WastePickupData("2026-12-18", WasteKind.BIO, "Bio"),
            WastePickupData("2026-12-17", WasteKind.REST, "Restmüll"),
        ))
        val c = InfoApps.build(Module.WASTE, input, today, 0, java.time.ZoneId.of("Europe/Berlin"))
        assertEquals(listOf("Restmüll", "Bio"), c.lines.map { it.text })
        assertTrue(c.lines.first().detail!!.startsWith("Heute"))
        assertEquals(WasteKind.REST.color, c.lines.first().color)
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

    @Test
    fun photoFrame() {
        val photos = listOf(
            "a" to PhotoData("alb1", "m1", takenAt = 3), "b" to PhotoData("alb1", "m2", PhotoKind.VIDEO, takenAt = 2), "c" to PhotoData("alb2", "m3", takenAt = 1),
        )
        val cfg = InfoscreenConfig(mode = "FRAME", frameShuffle = false)
        assertEquals(listOf("a", "b", "c"), PhotoFrames.playlist(photos, cfg).map { it.first })
        assertEquals(listOf("a", "b"), PhotoFrames.playlist(photos, cfg.copy(frameAlbums = listOf("alb1"))).map { it.first })
        assertEquals(listOf("a", "c"), PhotoFrames.playlist(photos, cfg.copy(frameVideos = false)).map { it.first })
        assertEquals(3, PhotoFrames.playlist(photos, cfg.copy(frameShuffle = true)).size)
        // Gemischt: nie zweimal derselbe Effekt hintereinander
        val fx = (0 until 40).map { PhotoFrames.effect("MIX", it) }
        assertTrue(fx.zipWithNext().none { (x, y) -> x == y })
        assertEquals(PhotoFrames.EFFECTS.toSet(), fx.toSet())
        assertEquals("FADE", PhotoFrames.effect("FADE", 5))
        // Nächstes Foto: hinter dem zuletzt gezeigten weiter, auch wenn sich die Liste ändert
        assertEquals(0, PhotoFrames.nextIndex(listOf("a", "b", "c"), null))
        assertEquals(2, PhotoFrames.nextIndex(listOf("a", "b", "c"), "b"))
        assertEquals(0, PhotoFrames.nextIndex(listOf("a", "b", "c"), "c"))
        assertEquals(2, PhotoFrames.nextIndex(listOf("x", "a", "b", "c"), "a"))
        assertEquals(0, PhotoFrames.nextIndex(listOf("a", "c"), "weg"))
        assertEquals(-1, PhotoFrames.nextIndex(emptyList(), "a"))
        // Fernbefehle an den Infoscreen
        assertEquals("START", DeviceCommands.parse(DeviceCommands.link("start")))
        assertEquals("UPDATE", DeviceCommands.parse("familyplaner://device/update"))
        assertEquals(null, DeviceCommands.parse("familyplaner://device/wipe"))
        assertEquals(null, DeviceCommands.parse("familyplaner://open/home"))
        assertEquals("SCREEN_OFF", DeviceCommands.parse(DeviceCommands.link("SCREEN_OFF")))
        assertEquals("UNLOCK", DeviceCommands.parse(DeviceCommands.link("UNLOCK")))
        assertEquals("LOCK", DeviceCommands.parse(DeviceCommands.link("LOCK")))
        // Bereinigen und Rechte: Bilderrahmen darf die Galerie lesen
        val s = InfoscreenConfig(mode = "X", frameSeconds = 1, frameTransition = "BOOM", frameFit = "?").sanitized()
        assertEquals("INFO", s.mode); assertEquals(3, s.frameSeconds); assertEquals("MIX", s.frameTransition); assertEquals("FILL", s.frameFit)
        val l = HomeLayoutData(memberId = "d", info = cfg)
        assertEquals(PermissionLevel.READ, HomeLayouts.devicePermissions(l)[Module.GALLERY])
    }

    @Test
    fun screenOffByTimeAndCommand() {
        val zone = java.time.ZoneId.of("Europe/Berlin")
        fun at(d: Int, h: Int, m: Int = 0) = java.time.LocalDateTime.of(2026, 12, d, h, m).atZone(zone).toInstant().toEpochMilli()
        val c = InfoscreenConfig(screenOffFrom = 22 * 60 + 30, screenOffTo = 6 * 60)
        fun off(t: Long, manual: Boolean? = null, since: Long = 0) = c.isScreenOff(t, zone, manual, since)
        assertFalse(off(at(23, 22, 29))); assertTrue(off(at(23, 22, 30))); assertTrue(off(at(24, 5, 59))); assertFalse(off(at(24, 6)))
        assertEquals(at(24, 6), c.nextScreenSwitch(at(23, 23), zone)); assertEquals(at(24, 22, 30), c.nextScreenSwitch(at(24, 6), zone))
        // „Display an“ in der Nacht gilt bis zum Morgen, am nächsten Abend geht es wieder aus
        assertFalse(off(at(23, 23), false, at(23, 22, 45))); assertFalse(off(at(24, 3), false, at(23, 22, 45))); assertTrue(off(at(24, 23), false, at(23, 22, 45)))
        // „Display aus“ am Nachmittag: am Morgen geht es wieder an
        assertTrue(off(at(23, 17), true, at(23, 16))); assertFalse(off(at(24, 6, 1), true, at(23, 16)))
        // Ohne feste Zeiten gilt der letzte Befehl
        val none = InfoscreenConfig()
        assertFalse(none.isScreenOff(at(23, 23), zone, null, 0)); assertTrue(none.isScreenOff(at(28, 12), zone, true, at(23, 16)))
        assertNull(none.nextScreenSwitch(at(23, 1), zone))
        assertEquals(1439, InfoscreenConfig(screenOffFrom = 5000).sanitized().screenOffFrom)
    }

    @Test
    fun shuffleDeck() {
        val ids = (1..30).map { "p$it" to "alb" }
        val all = ids.map { it.first }.toSet()
        val log = mutableListOf<String>()
        var deck = PhotoFrames.ShuffleDeck(emptyList(), kotlin.random.Random(1))
        fun step(from: List<Pair<String, String>> = ids) =
            deck.pick(from)!!.also { deck.shown(it, "alb"); log += PhotoFrames.ShuffleDeck.line(it, "alb") }
        val first = (1..12).map { step() }
        // Neustart mitten in der Runde: der Rest kommt dran, nichts doppelt
        deck = PhotoFrames.ShuffleDeck(log.toList(), kotlin.random.Random(2))
        assertEquals(first.last(), deck.lastId)
        val rest = (1..18).map { step() }
        assertEquals(all, (first + rest).toSet())
        // Neue Runde: nicht gleich die zuletzt gezeigten, wieder alle, andere Reihenfolge
        val second = (1..30).map { step() }
        assertEquals(all, second.toSet())
        assertTrue(second.first() !in rest.takeLast(10))
        assertTrue(second != first + rest)
        // Neues Bild kommt noch in dieser Runde
        assertEquals("neu", step(ids + ("neu" to "alb")))
        // Grenzfälle
        val a = "a" to "x"; val b = "b" to "x"
        assertEquals("a", PhotoFrames.ShuffleDeck(listOf("a\tx")).pick(listOf(a)))
        assertEquals("b", PhotoFrames.ShuffleDeck(listOf("b\tx", "a\tx")).pick(listOf(a, b)))
        assertEquals("b", PhotoFrames.ShuffleDeck(listOf("b", "a")).pick(listOf(a, b)))   // Datei aus 0.20.2
        assertEquals(null, PhotoFrames.ShuffleDeck(emptyList()).pick(emptyList()))
    }

    /** 0.20.3: Alben werden gemischt statt nacheinander gezeigt. */
    @Test
    fun shuffleMixesAlbums() {
        fun album(name: String, n: Int) = (1..n).map { "$name$it" to name }
        fun longestRun(l: List<String>): Int { var best = 0; var run = 0; var last = ""; l.forEach { run = if (it == last) run + 1 else 1; last = it; best = maxOf(best, run) }; return best }
        for (seed in 1..20) {
            var deck = PhotoFrames.ShuffleDeck(emptyList(), kotlin.random.Random(seed))
            fun play(photos: List<Pair<String, String>>, n: Int): List<Pair<String, String>> {
                val of = photos.toMap()
                return (1..n).map { val id = deck.pick(photos)!!; deck.shown(id, of.getValue(id)); id to of.getValue(id) }
            }
            // Ein Album ist schon komplett gezeigt, dann kommen zwei dazu: trotzdem gemischt
            val a = album("A", 60)
            play(a, 60)
            val three = a + album("B", 60) + album("C", 60)
            play(three, 10)
            val mixed = play(three, 150)
            assertTrue(longestRun(mixed.map { it.second }) <= 4, "Seed $seed: ${mixed.map { it.second }}")
            mixed.groupingBy { it.second }.eachCount().let { c -> assertTrue(c.size == 3 && c.values.all { it in 35..65 }, "$c") }
            // Sehr ungleich große Alben: das kleine taucht regelmäßig auf, ohne dass sich seine Bilder schnell wiederholen
            deck = PhotoFrames.ShuffleDeck(emptyList(), kotlin.random.Random(seed))
            val uneven = album("G", 500) + album("K", 20)
            val shown = play(uneven, 1200)
            assertTrue(longestRun(shown.map { it.second }) <= 25, "Seed $seed: ${longestRun(shown.map { it.second })}")
            assertEquals(520, shown.toSet().size)
            shown.withIndex().groupBy({ it.value }, { it.index }).values.forEach { at -> assertTrue(at.zipWithNext().all { (x, y) -> y - x > 100 }) }
            // Kurzfassung für den Neustart ist gleichwertig
            val again = PhotoFrames.ShuffleDeck(deck.lines(), kotlin.random.Random(7))
            assertEquals(deck.lines(), again.lines())
        }
    }
}
