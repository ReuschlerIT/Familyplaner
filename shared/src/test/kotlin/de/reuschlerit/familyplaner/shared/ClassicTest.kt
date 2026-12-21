package de.reuschlerit.familyplaner.shared

import kotlin.random.Random
import kotlin.test.*

class ClassicTest {
    private fun game(kind: GameKind, cpu: Boolean = false) = Games.new(kind, listOf("a", if (cpu) Board.CPU else "b"), GameLevel.MEDIUM, 3, "a")

    @Test
    fun millBoardGeometry() {
        assertEquals(16, Classic.MILLS.size)
        // Ecken haben 2 Nachbarn, Mitten außen/innen 3, Mitten im mittleren Ring 4
        assertEquals(2, Classic.MILL_NEIGHBORS[0].size)
        assertEquals(3, Classic.MILL_NEIGHBORS[1].size)
        assertEquals(4, Classic.MILL_NEIGHBORS[9].size)
        Classic.MILL_NEIGHBORS.forEachIndexed { p, n -> n.forEach { assertTrue(p in Classic.MILL_NEIGHBORS[it]) } }
        assertEquals(0 to 0, Classic.millXY(0)); assertEquals(6 to 6, Classic.millXY(4)); assertEquals(3 to 2, Classic.millXY(17))
    }

    @Test
    fun millPlaceCloseMillAndTake() {
        var g = game(GameKind.MILL)
        fun mv(vararg p: Int, take: Int? = null) { g = Classic.play(g, ClassicMove(p.toList(), take), null)!! }
        mv(0); mv(8); mv(1); mv(9)
        // Mühle 0-1-2 schließen: ohne Wegnehmen nicht erlaubt
        assertNull(Classic.play(g, ClassicMove(listOf(2)), null))
        mv(2, take = 8)
        assertEquals(-1, g.board!!.cells[8]); assertEquals(listOf(6, 7), g.board!!.hand)
        assertEquals(1, g.turn)
        // Server akzeptiert genau diesen Stand
        val before = game(GameKind.MILL)
        assertNull(Games.validate(before, Classic.play(before, ClassicMove(listOf(5)), null)!!, "a", false))
        val forged = Classic.play(before, ClassicMove(listOf(5)), null)!!.let { it.copy(board = it.board!!.copy(hand = listOf(9, 9))) }
        assertEquals("bad_move", Games.validate(before, forged, "a", false))
    }

    @Test
    fun millLosesWithTwoStones() {
        // Ziehphase: a hat 3 Steine (springen), b hat 3 Steine; a schließt eine Mühle → b hat 2 → a gewinnt
        val cells = MutableList(24) { -1 }
        cells[0] = 0; cells[1] = 0; cells[20] = 0
        cells[8] = 1; cells[12] = 1; cells[14] = 1
        val g = game(GameKind.MILL).let { it.copy(board = it.board!!.copy(cells = cells, hand = listOf(0, 0))) }
        val m = Classic.legal(GameKind.MILL, g.board!!).first { it.path == listOf(20, 2) && it.take == 8 }
        val after = Classic.play(g, m, null)!!
        assertEquals(1, after.score("a")); assertTrue(after.board!!.over)
    }

    @Test
    fun millStonesAreAlwaysProtected() {
        // 0.16.6: b hat nur noch 3 Steine, alle in einer Mühle (8-9-10) – a schließt eine Mühle und darf keinen nehmen
        val cells = MutableList(24) { -1 }
        cells[0] = 0; cells[1] = 0; cells[20] = 0
        cells[8] = 1; cells[9] = 1; cells[10] = 1
        val g = game(GameKind.MILL).let { it.copy(board = it.board!!.copy(cells = cells, hand = listOf(0, 0))) }
        val closing = Classic.legal(GameKind.MILL, g.board!!).filter { it.path == listOf(20, 2) }
        assertEquals(listOf(ClassicMove(listOf(20, 2))), closing)
        assertNull(Classic.play(g, ClassicMove(listOf(20, 2), take = 9), null))
        val after = Classic.play(g, closing[0], null)!!
        assertEquals(3, after.board!!.cells.count { it == 1 }); assertFalse(after.board!!.over)
    }

    @Test
    fun checkersCaptureIsMandatoryAndMultiJump() {
        val cells = MutableList(64) { -1 }
        cells[5 * 8 + 0] = 0          // weißer Stein a3 (Reihe 5, Spalte 0)
        cells[4 * 8 + 1] = 1          // schwarz davor
        cells[2 * 8 + 3] = 1          // zweiter Sprung möglich
        cells[7 * 8 + 6] = 0          // anderer weißer Stein könnte normal ziehen
        cells[0 * 8 + 7] = 1
        val b = Classic.create(GameKind.CHECKERS).copy(cells = cells)
        val moves = Classic.legal(GameKind.CHECKERS, b)
        assertEquals(listOf(ClassicMove(listOf(40, 26, 12))), moves)
        val nb = Classic.apply(GameKind.CHECKERS, b, moves[0])
        assertEquals(-1, nb.cells[33]); assertEquals(-1, nb.cells[19]); assertEquals(0, nb.cells[12])
    }

    @Test
    fun checkersPromotionAndFlyingKing() {
        val cells = MutableList(64) { -1 }
        cells[1 * 8 + 2] = 0; cells[6 * 8 + 1] = 1; cells[7 * 8 + 0] = 0
        var b = Classic.create(GameKind.CHECKERS).copy(cells = cells)
        b = Classic.apply(GameKind.CHECKERS, b, ClassicMove(listOf(10, 1)))
        assertEquals(2, b.cells[1], "Dame")
        // Dame gleitet weit
        val k = Classic.create(GameKind.CHECKERS).copy(cells = MutableList(64) { -1 }.also { it[7 * 8 + 0] = 2; it[0 * 8 + 1] = 1 })
        assertTrue(ClassicMove(listOf(56, 14)) in Classic.legal(GameKind.CHECKERS, k))
    }

    @Test
    fun cpuPlaysWholeGamesLegally() {
        for (kind in listOf(GameKind.MILL, GameKind.CHECKERS)) for (level in GameLevel.entries) {
            var g = Games.new(kind, listOf("a", Board.CPU), level, 1, "a")
            val r = Random(7)
            var guard = 0
            while (!g.finished && guard++ < 400) {
                val b = g.board!!
                val m = Classic.legal(kind, b).random(r)
                val after = Classic.apply(kind, b, m)
                val cpu = if (after.over) null else Classic.cpuMove(kind, after, level, r)
                val next = Classic.play(g, m, cpu)!!
                assertNull(Games.validate(g, next, "a", false), "$kind $level")
                g = next
            }
            assertTrue(g.finished || g.board!!.quiet < Classic.QUIET_DRAW, "$kind $level")
        }
    }
}
