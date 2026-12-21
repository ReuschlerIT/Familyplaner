package de.reuschlerit.familyplaner.shared

import kotlin.random.Random
import kotlin.test.*

class RummyTest {
    // Steine: Farbe 0 Rot, 1 Blau, 2 Orange, 3 Schwarz; zweite Ausgabe +13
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
        // Anlegen beim ersten Mal verboten
        val added = Rummy.checkTurn(s, 0, listOf(listOf(k(7), k(8), k(9), k(10)), listOf(r(10), r(11), r(12))), listOf(b(1), b(2), b(3)))
        assertNotNull(added); assertTrue("anlegen" in added)
        val ok = s.table + listOf(listOf(r(10), r(11), r(12)))
        assertNull(Rummy.checkTurn(s, 0, ok, listOf(b(1), b(2), b(3), k(10))))
        assertNotNull(Rummy.checkTurn(s, 0, ok, listOf(b(1), b(2), b(3), k(10), o(1))), "fremder Stein")
        val g2 = Rummy.play(g, ok, listOf(b(1), b(2), b(3), k(10)))!!
        assertTrue(g2.rummy!!.opened[0]); assertEquals(1, g2.turn)
        assertNull(Games.validate(g, g2, "a", false))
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
}
