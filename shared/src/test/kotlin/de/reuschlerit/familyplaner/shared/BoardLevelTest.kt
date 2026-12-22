package de.reuschlerit.familyplaner.shared

import kotlin.random.Random
import kotlin.test.*

class BoardLevelTest {
    private fun ttt(players: List<String> = listOf("a", "b"), rounds: Int = 1) = Games.new(GameKind.TICTACTOE, players, GameLevel.MEDIUM, rounds, "a")
    private fun c4(players: List<String> = listOf("a", "b"), rounds: Int = 1) = Games.new(GameKind.CONNECT4, players, GameLevel.MEDIUM, rounds, "a")

    @Test
    fun ticTacToeWinAndValidation() {
        var g = ttt()
        assertNull(Games.validate(null, g, "a", false))
        // a: 0, b: 3, a: 1, b: 4, a: 2 → a gewinnt oben
        for ((i, cell) in listOf(0, 3, 1, 4, 2).withIndex()) {
            val who = g.current!!
            assertEquals(if (i % 2 == 0) "a" else "b", who)
            val next = Board.play(g, cell, null)!!
            assertNull(Games.validate(g, next, who, false), "Zug $cell")
            g = next
        }
        assertEquals(0, g.board!!.winner)
        assertEquals(listOf(0, 1, 2), g.board!!.line)
        assertEquals(1, g.score("a"))
        assertTrue(g.finished)
        // Belegtes Feld, falscher Spieler und gefälschte Punkte werden abgelehnt
        val g0 = ttt()
        assertNull(Board.play(Board.play(g0, 4, null)!!, 4, null))
        val p1 = Board.play(g0, 4, null)!!
        assertEquals("not_your_turn", Games.validate(g0, p1, "b", false))
        assertEquals("bad_move", Games.validate(g0, p1.copy(scores = mapOf("a" to 1, "b" to 0)), "a", false))
        val twoStones = p1.copy(board = p1.board!!.copy(cells = p1.board!!.cells.toMutableList().also { it[0] = 0 }))
        assertEquals("bad_move", Games.validate(g0, twoStones, "a", false))
    }

    @Test
    fun connectFourGravityAndRounds() {
        var g = c4(rounds = 2)
        val first = Board.play(g, Board.dropCell(g.board!!, 3)!!, null)!!
        assertEquals(5 * 7 + 3, first.board!!.last)
        // Schweben ist verboten
        assertNull(Board.play(g, 3, null))
        // a spielt Spalte 0 viermal, b Spalte 1
        repeat(7) { i ->
            val col = if (g.turn == 0) 0 else 1
            val next = Board.play(g, Board.dropCell(g.board!!, col)!!, null) ?: return@repeat
            assertNull(Games.validate(g, next, g.current!!, false))
            g = next
            if (g.board!!.over) return@repeat
        }
        assertEquals(0, g.board!!.winner)
        assertFalse(g.finished)
        assertEquals(1, g.turn, "b beginnt Runde 2")
        val r2 = Board.nextRound(g, null)!!
        assertNull(Games.validate(g, r2, "b", false))
        assertEquals(2, r2.round)
        assertTrue(r2.board!!.cells.all { it == -1 })
    }

    @Test
    fun cpuOpponent() {
        var g = Games.new(GameKind.TICTACTOE, listOf("a", Board.CPU), GameLevel.HARD, 1, "a")
        assertNull(Games.validate(null, g, "a", false))
        assertEquals("bad_start", Games.validate(null, g.copy(players = listOf(Board.CPU, "a")), "a", false))
        // Der perfekte Computer verliert nie
        val r = Random(7)
        while (!g.finished) {
            val legal = Board.legal(g.kind, g.board!!)
            val mine = legal.random(r)
            val after = Board.place(g.kind, g.board!!, mine, 0)
            val cpu = if (after.over) null else Board.cpuMove(g.kind, after, 1, GameLevel.HARD, r)
            val next = Board.play(g, mine, cpu)!!
            assertNull(Games.validate(g, next, "a", false))
            assertEquals(0, next.turn, "Der Mensch bleibt am Zug")
            g = next
        }
        assertNotEquals(0, g.board!!.winner)
        // Computer nimmt einen sicheren Sieg
        val b = Board.create(GameKind.CONNECT4).copy(cells = List(42) { i -> if (i in listOf(35, 36, 37)) 1 else if (i in listOf(28, 29)) 0 else -1 })
        assertEquals(38, Board.cpuMove(GameKind.CONNECT4, b, 1, GameLevel.MEDIUM))
        assertEquals("bad_players", Games.validate(null, Games.new(GameKind.QUIZ, listOf("a", Board.CPU), GameLevel.EASY, 1, "a"), "a", false))
    }

    @Test
    fun levelsAndStickers() {
        assertEquals(1, Levels.of(0).level)
        assertEquals(0, Levels.of(0).stickers)
        assertEquals(2, Levels.of(50).level)
        assertEquals(10, Levels.of(50).stickers)
        assertEquals(60, Levels.of(50).need)
        assertEquals(5, Levels.of(25).stickers)
        assertEquals(1, Levels.of(5).stickers)
        val max = Levels.start(100) + Levels.need(100)
        assertEquals(100, Levels.of(max).level)
        assertEquals(1000, Levels.of(max).stickers)
        assertEquals(1000, Levels.of(max * 3).stickers)
        assertEquals(100, Levels.of(Levels.start(100)).level)
        assertEquals(990, Levels.of(Levels.start(100)).stickers)
        assertEquals(99, Levels.of(Levels.start(100) - 1).level)
        // 1000 verschiedene Sticker, 20 Themen mit je 10 verschiedenen Motiven
        assertEquals(20, Stickers.THEMES.size)
        Stickers.THEMES.forEach { assertEquals(10, it.items.size, it.name); assertEquals(10, it.items.map { i -> i.first }.distinct().size, it.name) }
        assertEquals(200, Stickers.THEMES.flatMap { it.items.map { i -> i.first } }.distinct().size)
        assertEquals(1000, (0 until 1000).map { Stickers.get(it).let { s -> s.emoji + s.edition.name } }.distinct().size)
        assertEquals("Diamant", Stickers.get(999).edition.name)
        assertEquals(100, Stickers.get(999).page)
    }

    /** 0.19.6: Sudoku bringt XP nach Stufe, nicht mehr immer 10. */
    @Test
    fun xpForSudoku() {
        fun game(level: GameLevel, players: List<String>, done: Map<String, Int>, scores: Map<String, Int>) = GameData(
            kind = GameKind.SUDOKU, level = level, players = players, finished = true, moves = 5, scores = scores, sudoku = SudokuState(done = done))
        fun solo(level: GameLevel) = Xp.forFinishedGame(game(level, listOf("a"), mapOf("a" to 60), mapOf("a" to 200)))["a"]!!.first
        assertEquals(listOf(10, 15, 25), GameLevel.entries.map(::solo))
        // Allein abgebrochen
        assertEquals(3, Xp.forFinishedGame(game(GameLevel.HARD, listOf("a"), emptyMap(), emptyMap()))["a"]!!.first)
        // Zu zweit: Sieg wie bisher, die zweite Person bekommt die XP der Stufe
        val two = Xp.forFinishedGame(game(GameLevel.HARD, listOf("a", "b"), mapOf("a" to 60, "b" to 90), mapOf("a" to 230, "b" to 215)))
        assertEquals(40, two["a"]!!.first)
        assertEquals(25, two["b"]!!.first)
    }

    @Test
    fun xpForGames() {
        var g = ttt()
        listOf(0, 3, 1, 4, 2).forEach { g = Board.play(g, it, null)!! }
        val xp = Xp.forFinishedGame(g)
        assertEquals(XpKind.GAME_WIN, xp["a"]!!.third)
        assertEquals(35, xp["a"]!!.first)
        assertEquals(10, xp["b"]!!.first)
        // Sofort beendet: keine Punkte
        assertTrue(Xp.forFinishedGame(ttt().copy(finished = true, moves = 1)).isEmpty())
        assertEquals(25, Xp.forTask(3))
        assertEquals(10, Xp.forTask(0))
    }
}
