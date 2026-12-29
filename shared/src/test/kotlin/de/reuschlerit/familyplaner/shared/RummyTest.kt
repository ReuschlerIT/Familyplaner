package de.reuschlerit.familyplaner.shared

import kotlin.random.Random
import kotlin.test.*

class RummyTest {
    // Steine: Farbe 0 Rot, 1 Blau, 2 Grün, 3 Schwarz; zweite Ausgabe +13
    private fun r(n: Int) = n - 1
    private fun b(n: Int) = 26 + n - 1
    private fun o(n: Int) = 52 + n - 1
    private fun k(n: Int) = 78 + n - 1
    private val J = 104

    @Test
    fun tilesAndMelds() {
        assertEquals(0, Rummy.color(r(5))); assertEquals(5, Rummy.number(r(5))); assertEquals(5, Rummy.number(r(5) + 13))
        assertEquals(1, Rummy.color(b(13))); assertEquals(3, Rummy.color(k(1)))
        assertEquals(24, Rummy.meldValue(listOf(r(7), r(8), r(9))))
        assertEquals(39, Rummy.meldValue(listOf(r(13), b(13), o(13))))
        assertEquals(30, Rummy.meldValue(listOf(r(9), J, r(11), r(12)).take(3)), "9 ★ 11 = 9+10+11")
        assertEquals(36, Rummy.meldValue(listOf(r(12), r(13), J)), "★ 12 13 = 11+12+13")
        assertNull(Rummy.meldValue(listOf(r(12), r(13), r(1))), "13 und 1 hängen nicht zusammen")
        assertNull(Rummy.meldValue(listOf(r(5), r(5) + 13, b(5))), "gleiche Farbe doppelt")
        assertNull(Rummy.meldValue(listOf(r(5), r(6))), "zu kurz")
        assertNull(Rummy.meldValue(listOf(r(5), b(6), r(7))), "Farben gemischt")
        assertEquals(listOf(r(9), J, r(11)), Rummy.arrange(listOf(r(11), J, r(9))))
        assertEquals(listOf(J, r(12), r(13)), Rummy.arrange(listOf(r(13), r(12), J)))
    }

    @Test
    fun prependAndJokerInFront() {
        // 0.16.7: vorne anlegen – Joker wandert nach vorn
        assertEquals(listOf(J, r(5), r(6)), Rummy.arrange(listOf(r(5), r(6), J), low = true))
        assertEquals(listOf(r(5), r(6), J), Rummy.arrange(listOf(r(5), r(6), J)))
        assertEquals(listOf(r(4), r(5), r(6), r(7)), Rummy.arrange(listOf(r(5), r(6), r(7)) + r(4), low = true))
        // Die Reihenfolge mit Joker vorn bleibt nach dem Zug erhalten
        val table = listOf(listOf(r(5), r(6), r(7)))
        val g = game(listOf(J, k(1)), listOf(o(1), o(2)), table = table, opened = listOf(true, false))
        val after = Rummy.play(g, listOf(listOf(J, r(5), r(6), r(7))), listOf(k(1)))!!
        assertEquals(listOf(J, r(5), r(6), r(7)), after.rummy!!.table[0])
    }

    @Test
    fun openingWithoutJoker() {
        val g = game(listOf(r(10), r(11), J, r(13), b(1)), listOf(o(1), o(2)))
        val s = g.rummy!!
        val withJoker = Rummy.checkTurn(s, 0, listOf(listOf(r(10), r(11), J, r(13))), listOf(b(1)))
        assertNotNull(withJoker); assertTrue("Joker" in withJoker)
        // Server lehnt eine (gefälschte) Erstauslage mit Joker ab
        val forged = g.copy(moves = g.moves + 1, turn = 1, rummy = s.copy(table = listOf(listOf(r(10), r(11), J, r(13))), racks = listOf(listOf(b(1)), s.racks[1]),
            opened = listOf(true, false)))
        assertEquals("bad_move", Games.validate(g, forged, "a", false))
        // Computer legt zur Erstauslage keinen Joker
        val cpu = Rummy.cpuTurn(RummyState(pool = listOf(k(1)), racks = listOf(listOf(r(10), r(11), J, b(9), o(9), k(9), r(12), b(1)), List(9) { o(1) }), opened = listOf(false, false)), 0, GameLevel.HARD, Random(1))
        assertNotNull(cpu); assertTrue(cpu.first.flatten().none { Rummy.isJoker(it) })
    }

    @Test
    fun openingWithExtraJokerRow() {
        // 0.18.2: 10 11 12 (33 Punkte ohne Joker) und im selben Zug zusätzlich 5 6 ★ 8
        val g = game(listOf(r(10), r(11), r(12), b(5), b(6), J, b(8), o(1)), listOf(o(2), o(3)))
        val s = g.rummy!!
        val table = listOf(listOf(r(10), r(11), r(12)), listOf(b(5), b(6), J, b(8)))
        assertNull(Rummy.checkTurn(s, 0, table, listOf(o(1))))
        val ok = g.copy(moves = g.moves + 1, turn = 1, rummy = s.copy(table = table, racks = listOf(listOf(o(1)), s.racks[1]), opened = listOf(true, false)))
        assertNull(Games.validate(g, ok, "a", false))
        // Nur Joker-Reihen (ohne 30 Punkte ohne Joker) bleiben verboten
        val only = listOf(listOf(b(5), b(6), J, b(8)))
        assertNotNull(Rummy.checkTurn(s, 0, only, listOf(r(10), r(11), r(12), o(1))))
        // 30 Punkte nur zusammen mit der Joker-Reihe reichen nicht
        val g2 = game(listOf(r(4), r(5), r(6), b(10), b(11), J, o(1)), listOf(o(2), o(3)))
        assertNotNull(Rummy.checkTurn(g2.rummy!!, 0, listOf(listOf(r(4), r(5), r(6)), listOf(b(10), b(11), J)), listOf(o(1))))
    }

    private fun game(vararg racks: List<Int>, table: List<List<Int>> = emptyList(), opened: List<Boolean>? = null): GameData {
        val used = racks.flatMap { it } + table.flatten()
        val st = RummyState(pool = (0 until Rummy.TILES).filter { it !in used }, racks = racks.toList(), table = table,
            opened = opened ?: List(racks.size) { false })
        return Games.new(GameKind.RUMMY, listOf("a", "b", "c").take(racks.size), GameLevel.MEDIUM, 2, "a").copy(rummy = st)
    }

    @Test
    fun openingNeedsThirtyOwnPoints() {
        val g = game(listOf(r(10), r(11), r(12), b(1), b(2), b(3), k(10)), listOf(o(1), o(2)), table = listOf(listOf(k(7), k(8), k(9))))
        val s = g.rummy!!
        val small = Rummy.checkTurn(s, 0, s.table + listOf(listOf(b(1), b(2), b(3))), listOf(r(10), r(11), r(12), k(10)))
        assertNotNull(small); assertTrue("30 Punkte" in small)
        // 0.16.9: Anlegen beim ersten Mal erlaubt, wenn eigene 30 Punkte liegen …
        assertNull(Rummy.checkTurn(s, 0, listOf(listOf(k(7), k(8), k(9), k(10)), listOf(r(10), r(11), r(12))), listOf(b(1), b(2), b(3))))
        // … aber nicht, wenn die 30 nur mit dem Anlegen zusammenkommen
        val onlyAdd = Rummy.checkTurn(s, 0, listOf(listOf(k(7), k(8), k(9), k(10)), listOf(b(1), b(2), b(3))), listOf(r(10), r(11), r(12)))
        assertNotNull(onlyAdd); assertTrue("30 Punkte" in onlyAdd)
        // Ungültige Reihen bleiben verboten: 7-8-9 Schwarz aufteilen
        val split = Rummy.checkTurn(s, 0, listOf(listOf(k(7), k(8)), listOf(k(9), k(10)), listOf(r(10), r(11), r(12))), listOf(b(1), b(2), b(3)))
        assertNotNull(split)
        val ok = s.table + listOf(listOf(r(10), r(11), r(12)))
        assertNull(Rummy.checkTurn(s, 0, ok, listOf(b(1), b(2), b(3), k(10))))
        assertNotNull(Rummy.checkTurn(s, 0, ok, listOf(b(1), b(2), b(3), k(10), o(1))), "fremder Stein")
        val g2 = Rummy.play(g, ok, listOf(b(1), b(2), b(3), k(10)))!!
        assertTrue(g2.rummy!!.opened[0]); assertEquals(1, g2.turn)
        assertNull(Games.validate(g, g2, "a", false))
    }

    @Test
    fun computerAddsToFreshOpeningRows() {
        // 0.19.7, gemeldet mit Bildern: 86 Punkte und eine Joker-Reihe gelegt, „Fertig“ – danach war alles zurückgesetzt.
        // Der Computer legt gleich danach an die neuen Reihen an; der Server zählte sie dann nicht mehr als eigene.
        val mine = listOf(r(1), r(2), r(4), r(4) + 13, r(8), r(11), r(11) + 13, r(12), r(13), b(2), b(3), b(4), b(5), b(6), b(6) + 13, b(9), b(10), b(11),
            o(1), o(4), o(5), o(8), o(13), k(9), k(10), k(10) + 13, J)
        val cpu = listOf(r(10), b(1), b(12), r(3), r(6) + 13, r(9), o(2), o(3) + 13, o(7) + 13, k(1), k(3), k(5), k(7), k(13), b(8) + 13, o(10) + 13)
        val table = listOf(listOf(b(12) + 13, o(12), k(12)), listOf(r(6), o(6), k(6)), listOf(o(9), o(10), o(11)))
        val base = game(mine, cpu, table = table, opened = listOf(false, true))
        val g = base.copy(players = listOf("a", Board.CPU), scores = mapOf("a" to 0, Board.CPU to 0), rounds = 1)
        val next = listOf(table[0], listOf(r(6), b(6), o(6), k(6)), listOf(o(8), o(9), o(10), o(11)), listOf(r(11), r(12), r(13)),
            listOf(b(2), b(3), b(4), b(5), b(6) + 13), listOf(b(9), b(10), b(11)), listOf(r(1), r(2), J, r(4)))
        val rack = mine - next.flatten().toSet()
        assertEquals(10, rack.size)
        assertNull(Rummy.checkTurn(g.rummy!!, 0, next, rack))
        val after = Rummy.play(g, next, rack)!!
        assertTrue(after.rummy!!.racks[1].size < cpu.size, "Der Computer hat angelegt")
        // Nach der alten Regel (nur unveränderte eigene Reihen zählen) blieben keine 30 Punkte übrig
        assertTrue(Rummy.openingPoints(after.rummy!!.table.filter { m -> m.all { it in mine } }) < Rummy.OPEN)
        assertNull(Games.validate(g, after, "a", false))
    }

    @Test
    fun rearrangeInTheOpeningTurn() {
        // 0.19.7: 10 11 12 Rot (33 Punkte) gelegt, danach im selben Zug die Reihen auf dem Tisch benutzt
        val table = listOf(listOf(k(5), k(6), k(7), k(8)), listOf(r(13), b(13), o(13), k(13)))
        val g = game(listOf(r(10), r(11), r(12), k(9), k(10), b(1)), listOf(o(1), o(2)), table = table)
        val s = g.rummy!!
        val next = listOf(listOf(r(10), r(11), r(12), r(13)), listOf(b(13), o(13), k(13)), listOf(k(5), k(6), k(7)), listOf(k(8), k(9), k(10)))
        assertNull(Rummy.checkTurn(s, 0, next, listOf(b(1))))
        val after = Rummy.play(g, next, listOf(b(1)))!!
        assertTrue(after.rummy!!.opened[0])
        assertNull(Games.validate(g, after, "a", false))
        // Ohne eigene 30 Punkte bleibt der Tisch gesperrt – auch auf dem Server
        val few = listOf(listOf(k(5), k(6), k(7)), listOf(k(8), k(9), k(10)), table[1])
        assertNotNull(Rummy.checkTurn(s, 0, few, listOf(r(10), r(11), r(12), b(1))))
        val forged = g.copy(moves = g.moves + 1, turn = 1, rummy = s.copy(table = few, racks = listOf(listOf(r(10), r(11), r(12), b(1)), s.racks[1]), opened = listOf(true, false)))
        assertEquals("bad_move", Games.validate(g, forged, "a", false))
        // Dieselbe kleine Reihe doppelt (jeden Stein gibt es zweimal): 2 × 15 Punkte
        val five = listOf(r(4), r(5), r(6))
        val twice = five + five.map { it + 13 }
        assertEquals(30, Rummy.openingValue(twice, emptyList()))
        // Joker zählen nicht mit
        assertEquals(0, Rummy.openingValue(listOf(r(10), r(11), J), emptyList()))
    }

    @Test
    fun rearrangeAfterOpeningAndWin() {
        // a hat schon ausgelegt: nimmt die 9 aus 7-8-9-10? Nein – baut 5-6-7-8 Rot um und legt 4 Rot an
        val table = listOf(listOf(r(5), r(6), r(7), r(8)), listOf(b(9), o(9), k(9)))
        val g = game(listOf(r(4), r(9)), listOf(o(1), o(2), o(3)), table = table, opened = listOf(true, false))
        val s = g.rummy!!
        val next = listOf(listOf(r(4), r(5), r(6)), listOf(r(7), r(8), r(9)), listOf(b(9), o(9), k(9)))
        assertNull(Rummy.checkTurn(s, 0, next, emptyList()))
        val won = Rummy.play(g, next, emptyList())!!
        assertEquals(0, won.rummy!!.winner)
        // Tisch und zuletzt gelegte Steine bleiben für „Letzter Zug“ stehen (0.30.3)
        assertEquals(next, won.rummy!!.table); assertEquals(setOf(r(4), r(9)), won.rummy!!.last.toSet())
        assertEquals(6, won.score("a"), "Punkte der anderen: 1+2+3")
        assertNull(Games.validate(g, won, "a", false))
        // Nächste Runde: b beginnt und gibt neu
        assertEquals(1, won.turn)
        val r2 = Rummy.nextRound(won, 5)!!
        assertEquals(2, r2.round); assertEquals(1, r2.turn); assertTrue(Rummy.complete(r2.rummy!!))
        assertNull(Games.validate(won, r2, "b", false))
    }

    @Test
    fun serverRejectsForgedStates() {
        val g = Games.new(GameKind.RUMMY, listOf("a", "b"), GameLevel.EASY, 1, "a", seed = 3)
        assertNull(Games.validate(null, g, "a", false))
        val drawn = Rummy.draw(g)!!
        assertNull(Games.validate(g, drawn, "a", false))
        assertEquals(15, drawn.rummy!!.racks[0].size)
        assertEquals(g.rummy!!.pool.first(), drawn.rummy!!.drawn[0], "gezogener Stein wird gemerkt")
        // Fremde Hand verändert
        val s = drawn.rummy!!
        val forged = drawn.copy(rummy = s.copy(racks = listOf(s.racks[0] - s.racks[0][0], s.racks[1] + s.racks[0][0])))
        assertEquals("bad_move", Games.validate(g, forged, "a", false))
        // Stein verdoppelt
        val dup = drawn.copy(rummy = s.copy(racks = listOf(s.racks[0] + s.racks[1][0], s.racks[1])))
        assertEquals("bad_move", Games.validate(g, dup, "a", false))
        assertEquals("not_your_turn", Games.validate(g, drawn, "b", false))
    }

    @Test
    fun cpuFindsMelds() {
        val rack = listOf(r(10), r(11), r(12), b(4), o(4), k(4), J, b(1), o(7))
        val melds = Rummy.bestSet(rack, 2, byPoints = false)
        assertTrue(melds.all { Rummy.valid(it) })
        assertTrue(melds.sumOf { it.size } >= 7)
        val s = RummyState(racks = listOf(rack, emptyList()), opened = listOf(false, false))
        val (table, left) = Rummy.cpuTurn(s, 0, GameLevel.MEDIUM, Random(1))!!
        assertTrue(table.all { Rummy.valid(it) }); assertTrue(left.size < rack.size)
    }

    @Test
    fun wholeGamesWithComputerStayValid() {
        for (level in GameLevel.entries) for (seed in 1..4) {
            var g = Games.new(GameKind.RUMMY, listOf("a", "b", Board.CPU), level, 2, "a", seed = seed)
            assertNull(Games.validate(null, g, "a", false))
            val rnd = Random(seed)
            var steps = 0
            while (!g.finished && steps++ < 400) {
                val caller = g.current!!
                val s = g.rummy!!
                val next = if (s.over) Rummy.nextRound(g, rnd.nextInt(), r = rnd)!!
                else {
                    val m = Rummy.cpuTurn(s, g.turn, GameLevel.MEDIUM, rnd)
                    if (m != null) Rummy.play(g, m.first, m.second, r = rnd) ?: fail("Zug abgelehnt: ${Rummy.checkTurn(s, g.turn, m.first, m.second)}")
                    else Rummy.draw(g, r = rnd)!!
                }
                assertEquals(null, Games.validate(g, next, caller, false), "Level $level Seed $seed Schritt $steps")
                assertTrue(Rummy.complete(next.rummy!!))
                if (!next.finished) assertNotEquals(Board.CPU, next.current)
                g = next
            }
            assertTrue(g.finished, "Spiel endet ($level/$seed)")
        }
    }

    /** 0.27.1: Erstes Auslegen wahlweise mit einer einzelnen Reihe mit 30 Punkten. */
    @Test
    fun openingWithOneRow() {
        val fives = listOf(r(5), b(5), o(5)); val nines = listOf(r(9), b(9), o(9)); val tens = listOf(r(10), b(10), o(10))
        fun st(rack: List<Int>, one: Boolean) = RummyState(pool = listOf(k(13)), racks = listOf(rack, List(9) { k(1) }), opened = listOf(false, false), oneRow = one)
        val two = st(fives + nines + k(1), true)
        assertNull(Rummy.checkTurn(two.copy(oneRow = false), 0, listOf(fives, nines), listOf(k(1))), "Summe: 42")
        assertTrue("einzelne Reihe" in Rummy.checkTurn(two, 0, listOf(fives, nines), listOf(k(1)))!!)
        assertEquals(27, Rummy.openingValue(fives + nines, listOf(fives, nines), true))
        val ok = st(fives + tens + k(1), true); assertNull(Rummy.checkTurn(ok, 0, listOf(fives, tens), listOf(k(1))))
        for (l in GameLevel.entries) {
            // Leicht setzt manchmal aus: mehrere Versuche
            fun cpu(s: RummyState) = (1..20).firstNotNullOfOrNull { Rummy.cpuTurn(s, 0, l, Random(it)) }
            assertNull(cpu(two), "$l"); assertNotNull(cpu(two.copy(oneRow = false)), "$l")
            assertEquals(listOf(k(1)), cpu(ok)!!.second, "$l")
        }
        // Server: gefälschte Auslage und Regelwechsel mitten im Spiel
        val g = game(fives + nines + k(1), listOf(o(1), o(2))).let { it.copy(rummy = it.rummy!!.copy(oneRow = true)) }; val s = g.rummy!!
        val forged = g.copy(moves = g.moves + 1, turn = 1, rummy = s.copy(table = listOf(fives, nines), racks = listOf(listOf(k(1)), s.racks[1]), opened = listOf(true, false)))
        assertEquals("bad_move", Games.validate(g, forged, "a", false))
        val drawn = Rummy.draw(g)!!; assertNull(Games.validate(g, drawn, "a", false))
        assertEquals("bad_move", Games.validate(g, drawn.copy(rummy = drawn.rummy!!.copy(oneRow = false)), "a", false))
        // Ganze Spiele: die Regel gilt auch in der nächsten Runde
        for (l in GameLevel.entries) {
            var x = Games.new(GameKind.RUMMY, listOf("a", Board.CPU), l, 2, "a", seed = 3, oneRow = true); assertNull(Games.validate(null, x, "a", false)); val rnd = Random(3); var n = 0
            while (!x.finished && n++ < 400) {
                val c = x.rummy!!
                val y = if (c.over) Rummy.nextRound(x, 5, r = rnd)!! else Rummy.cpuTurn(c, x.turn, l, rnd)?.let { assertNotNull(Rummy.play(x, it.first, it.second, r = rnd)) } ?: Rummy.draw(x, r = rnd)!!
                assertNull(Games.validate(x, y, x.current!!, false)); assertTrue(y.rummy!!.oneRow); x = y
            }
            assertTrue(x.finished)
        }
    }

    /** 0.27.0: „Schwer“ nimmt Steine und Joker vom Tisch und baut um. */
    @Test
    fun hardComputerRebuilds() {
        fun turn(rack: List<Int>, vararg table: List<Int>, other: Int = 10) = Rummy.cpuTurn(RummyState(pool = listOf(k(13)), racks = listOf(rack, List(other) { 200 + it }), table = table.toList(),
            opened = listOf(true, true)), 0, GameLevel.HARD, Random(1))?.also { (t, l) -> assertTrue(t.all(Rummy::valid)); assertEquals((rack + table.toList().flatten()).toSet(), (t.flatten() + l).toSet()) }
        // Joker holen: die 6 ersetzt ihn, mit dem Joker werden 12 und 13 gelegt
        val a = turn(listOf(r(6), b(12), b(13), k(1)), listOf(r(5), J, r(7)))!!
        assertEquals(listOf(k(1)), a.second)
        // Steine aus zwei Vierergruppen und einer langen Folge ergeben eine neue Folge
        val c = turn(listOf(r(5), k(1)), listOf(r(4), b(4), o(4), k(4)), listOf(r(6), r(7), r(8), r(9)))!!
        assertEquals(listOf(k(1)), c.second)
        val d = turn(listOf(r(4) + 13, k(1)), listOf(r(1), r(2), r(3), r(4), r(5), r(6)))!!
        assertEquals(listOf(k(1)), d.second); assertEquals(2, d.first.size)
        val e = turn(listOf(b(7), k(1)), listOf(r(7), r(8), r(9), r(10)), listOf(o(4), o(5), o(6), o(7)), listOf(k(7), k(8), k(9), k(10)))
        assertEquals(listOf(k(1)), e!!.second)
        // Unbeteiligte Reihen bleiben unverändert
        val still = listOf(o(1), o(2), o(3))
        assertTrue(still in turn(listOf(r(6), b(12), b(13)), still, listOf(r(5), J, r(7)))!!.first)
        // Ein Joker auf der Hand wird nicht einfach angelegt – außer es wird eng oder es ist der letzte Stein
        assertNull(turn(listOf(J, k(1)), still))
        assertEquals(listOf(k(1)), turn(listOf(J, k(1)), still, other = 2)!!.second)
        assertEquals(emptyList(), turn(listOf(J), still)!!.second)
        assertTrue(Rummy.rebuilt(listOf(still), listOf(still.drop(1)))); assertFalse(Rummy.rebuilt(listOf(still), listOf(still + o(4))))
    }

    @Test
    fun hardComputerIsStrongAndQuick() {
        var hard = 0; var medium = 0; var rebuilt = 0; var worst = 0L; var total = 0L; var turns = 0
        for (seed in 1..40) {
            var s = Rummy.deal(2, 0, seed); var who = seed % 2; val rnd = Random(seed)
            // Sitz 0 = Schwer, Sitz 1 = Mittel; als Spiel zweier Personen, damit jeder Zug einzeln geprüft wird
            var g = GameData(GameKind.RUMMY, "x", players = listOf("h", "m"), level = GameLevel.HARD, rounds = 1, scores = mapOf("h" to 0, "m" to 0), rummy = s, turn = who)
            while (!g.finished) {
                s = g.rummy!!; who = g.turn
                val t0 = System.nanoTime()
                val m = Rummy.cpuTurn(s, who, if (who == 0) GameLevel.HARD else GameLevel.MEDIUM, rnd)
                if (who == 0) { val ms = (System.nanoTime() - t0) / 1_000_000; worst = maxOf(worst, ms); total += ms; turns++; if (m != null && Rummy.rebuilt(s.table, m.first)) rebuilt++ }
                val n = if (m == null) Rummy.draw(g, r = rnd)!! else assertNotNull(Rummy.play(g, m.first, m.second, r = rnd))
                assertNull(Games.validate(g, n, g.current!!, false)); g = n
            }
            when (g.rummy!!.winner) { 0 -> hard++; 1 -> medium++ }
        }
        println("Schwer $hard : $medium Mittel, $rebuilt Umbauten, je Zug ${total / turns} ms, höchstens $worst ms")
        assertTrue(hard > medium * 2, "$hard : $medium"); assertTrue(rebuilt > 40)
    }

    /** 0.21.0: Zwischenstand beim Auslegen. */
    @Test
    fun liveDraft() {
        val g = Games.new(GameKind.RUMMY, listOf("a", "b"), GameLevel.EASY, 1, "a", seed = 5)
        val mine = g.rummy!!.racks[0]
        val live = RummyLive("x", 0, listOf(mine.take(2), emptyList()), rack = 99)
        assertEquals(RummyLive("x", 0, listOf(mine.take(2)), rack = 12), Rummy.cleanLive(g, live, "a"))
        assertEquals(null, Rummy.cleanLive(g, live, "b"), "nicht am Zug")
        assertEquals(null, Rummy.cleanLive(g, live.copy(moves = 1), "a"), "anderer Stand")
        assertEquals(null, Rummy.cleanLive(g, live.copy(table = listOf(g.rummy!!.racks[1].take(1))), "a"), "fremder Stein")
        assertEquals(null, Rummy.cleanLive(g, live.copy(table = listOf(listOf(mine[0], mine[0]))), "a"), "doppelt")
        // Steine vom Tisch dürfen nicht verschwinden
        val meld = listOf(0, 1, 2)
        val laid = g.copy(rummy = g.rummy!!.copy(table = listOf(meld), racks = listOf(mine - meld.toSet(), g.rummy!!.racks[1] - meld.toSet())))
        assertEquals(null, Rummy.cleanLive(laid, live.copy(table = listOf(listOf(0, 1))), "a"))
        assertEquals(laid.rummy!!.racks[0].size, Rummy.cleanLive(laid, live.copy(table = listOf(listOf(0), listOf(1, 2))), "a")!!.rack)
    }
}
