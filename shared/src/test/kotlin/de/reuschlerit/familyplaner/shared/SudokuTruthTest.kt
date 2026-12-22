package de.reuschlerit.familyplaner.shared

import kotlin.test.*

class SudokuTruthTest {
    @Test
    fun generatedPuzzlesAreUniqueAndConsistent() {
        for (level in GameLevel.entries) {
            val (p, s) = Sudoku.generate(level, 42 + level.ordinal)
            assertTrue(Sudoku.solved(s))
            assertEquals(Sudoku.givens(level), p.count { it != '0' })
            assertTrue(p.indices.all { p[it] == '0' || p[it] == s[it] })
            assertEquals(1, Sudoku.countSolutions(p))
        }
    }

    @Test
    fun everyoneSolvesTheirOwnBoard() {
        var g = Games.new(GameKind.SUDOKU, listOf("a", "b"), GameLevel.EASY, 3, "a", seed = 7)
        assertNull(Games.validate(null, g, "a", false))
        assertEquals(1, g.rounds)
        val st = g.sudoku!!
        // b darf spielen, obwohl a „am Zug“ wäre
        val empty = st.puzzle.indexOf('0')
        val oneMore = st.puzzle.substring(0, empty) + st.solution[empty] + st.puzzle.substring(empty + 1)
        val g1 = Sudoku.update(g, "b", oneMore, 0, 10, "B", startedAt = 1000L)!!
        assertNull(Games.validate(g, g1, "b", false))
        // Falsche Zahl wird nicht gespeichert
        val bad = st.puzzle.substring(0, empty) + (if (st.solution[empty] == '1') '2' else '1') + st.puzzle.substring(empty + 1)
        assertNull(Sudoku.update(g, "b", bad, 0, 10, "B"))
        // Fremden Stand ändern ist verboten
        val forged = g1.copy(sudoku = g1.sudoku!!.copy(boards = g1.sudoku!!.boards + ("a" to oneMore)))
        assertEquals("bad_move", Games.validate(g, forged, "b", false))
        g = g1
        // a löst komplett mit 2 Fehlern → Platz 1
        val ga = Sudoku.update(g, "a", st.solution, 2, 300, "A", startedAt = 500L)!!
        assertNull(Games.validate(g, ga, "a", false))
        assertEquals(Sudoku.points(GameLevel.EASY, 2, 300, 1), ga.score("a"))
        assertFalse(ga.finished)
        val gb = Sudoku.update(ga, "b", st.solution, 0, 600, "B")!!
        assertNull(Games.validate(ga, gb, "b", false))
        assertTrue(gb.finished)
        assertEquals(Sudoku.points(GameLevel.EASY, 0, 600, 2), gb.score("b"))
    }

    @Test
    fun truthOrDareRounds() {
        var g = Games.new(GameKind.TRUTH, listOf("a", "b"), GameLevel.MEDIUM, 2, "a")
        assertNull(Games.validate(null, g, "a", false))
        assertTrue(TruthBank.cards.count { it.dare } >= 40 && TruthBank.cards.count { !it.dare } >= 40)
        repeat(4) { i ->
            val me = g.current!!
            val card = TruthOrDare.draw(g.truth!!, g.level, dare = i % 2 == 0, seed = i)
            assertEquals(i % 2 == 0, TruthBank.cards[card].dare)
            assertTrue(TruthBank.cards[card].level <= 2)
            val next = TruthOrDare.finish(g, me, card, ok = i != 3, memberName = me)!!
            assertNull(Games.validate(g, next, me, false))
            g = next
        }
        assertTrue(g.finished)
        assertEquals(2 + 2, g.score("a"), "zwei Pflichten")
        assertEquals(1, g.score("b"), "eine Wahrheit, einmal gepasst")
        assertNull(TruthOrDare.finish(g, "a", 0, true, "a"), "beendet")
    }
}
