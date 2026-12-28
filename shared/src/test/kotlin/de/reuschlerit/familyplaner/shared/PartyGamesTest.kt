package de.reuschlerit.familyplaner.shared

import kotlin.random.Random
import kotlin.test.*

/** 0.26.0: Stadt, Land, Fluss · Wortsuche · Labyrinth · Schätz-Duell · Entweder – Oder · Raus mit dir! · Turmbau. */
class PartyGamesTest {
    private val n = { s: String -> s.uppercase() }
    private fun game(k: GameKind, players: List<String> = listOf("a", "b", "c"), level: GameLevel = GameLevel.EASY, rounds: Int = 1, cats: List<String>? = null, seed: Int = 7) =
        Games.new(k, players, level, rounds, "a", seed, cats = cats).also { assertNull(Games.validate(null, it, "a", false)) }
    private fun GameData.act(m: String, k: PartyActionKind, vararg items: String, ms: Long = 1000, admin: Boolean = false) = Party.apply(this, m, PartyAction(k, Party.key(this), items.toList(), ms), admin, 5L, n, 3)
    private fun GameData.submit(m: String, vararg items: String, ms: Long = 1000) = act(m, PartyActionKind.SUBMIT, *items, ms = ms)!!

    @Test
    fun cityPointsAndObjections() {
        val g = game(GameKind.CITY, cats = listOf("Stadt", "Land", "Tier"))
        val l = g.party!!.now.text
        var x = g.act("a", PartyActionKind.START)!!
        assertEquals(5L, x.party!!.now.started["a"]); assertNull(x.act("a", PartyActionKind.START))
        x = x.submit("a", "${l}aaa", "${l}bbb", "${l}ccc"); assertNull(x.act("a", PartyActionKind.SUBMIT, "x"))
        x = x.submit("b", "${l}AAA ", "", "${l}ddd"); assertFalse(Party.canAct(x, "b")); assertTrue(Party.canAct(x, "c"))
        x = x.submit("c", "falsch".replace(l.lowercase(), "").let { if (City.fits(l, it)) "1" else it }, "", "${l}eee")
        assertTrue(x.party!!.review && !x.finished)
        // Einspruch: nicht gegen sich selbst; gültig erst mit mehr als der Hälfte der anderen
        assertNull(x.act("a", PartyActionKind.OBJECT, "a|2"))
        x = x.act("a", PartyActionKind.OBJECT, "c|2")!!
        assertFalse(Party.rejected(x, x.party!!.now, "c", 2))
        x = x.act("b", PartyActionKind.OBJECT, "c|2")!!
        for (m in listOf("a", "b", "c")) x = x.act(m, PartyActionKind.CONFIRM)!!
        assertTrue(x.finished && x.party!!.over)
        assertEquals(mapOf("a" to 35, "b" to 15, "c" to 0), x.scores)
        assertEquals(30 + 1, Xp.forFinishedGame(x)["a"]!!.first); assertEquals(10, Xp.forFinishedGame(x)["c"]!!.first)
        assertTrue(City.fits("A", "Ägypten") && !City.fits("A", "Berlin") && !City.fits("A", "A"))
        assertNotNull(Games.validate(null, g.copy(party = g.party!!.copy(cats = listOf("Quatsch"))), "a", false))
        assertNotNull(Games.validate(null, Games.new(GameKind.CITY, listOf("a"), GameLevel.EASY, 1, "a"), "a", false))
    }

    @Test
    fun wordGrid() {
        assertTrue(WordGrid.dictionary.size > 15_000 && listOf("HAUS", "STRASSE", "EIS", "MÄUSE").all { WordGrid.known(it) } && !WordGrid.known("XQZ"))
        assertTrue(WordGrid.contains("HAUSXXXXXXXXXXXX", "HAUS")); assertFalse(WordGrid.contains("HAUSXXXXXXXXXXXX", "HAUSAH"))
        for (l in GameLevel.entries) repeat(8) { s ->
            val b = WordGrid.create(l, s); assertEquals(WordGrid.size(l).let { it * it }, b.length)
            assertTrue(WordGrid.solve(b, WordGrid.minLength(l)).size >= 12, "$l $s: $b")
        }
        val t0 = System.nanoTime(); WordGrid.create(GameLevel.HARD, 99); println("Wortfeld: ${(System.nanoTime() - t0) / 1_000_000} ms")
        val g = game(GameKind.WORDGRID, listOf("a", "b")); val w = WordGrid.solve(g.party!!.now.text, 3)
        val x = g.submit("a", w[0], w[0].lowercase(), "XQZXQZ", w[1]).submit("b", w[1])
        assertTrue(x.finished); assertEquals(WordGrid.points(w[0]) * 2 + WordGrid.points(w[1]), x.score("a")); assertEquals(WordGrid.points(w[1]), x.score("b"))
        // Unbekanntes Wort: Die anderen entscheiden
        val grid = g.party!!.now.text; val odd = (0..2).joinToString("") { grid[it].toString() }.let { if (WordGrid.known(it)) it.reversed() else it }
        if (!WordGrid.known(odd)) {
            var y = g.submit("a", odd).submit("b", w[0]); assertTrue(y.party!!.review)
            val yes = y.act("a", PartyActionKind.CONFIRM)!!.act("b", PartyActionKind.CONFIRM)!!; assertEquals(2, yes.score("a"))
            y = y.act("b", PartyActionKind.OBJECT, "a|0")!!; assertEquals(0, y.act("a", PartyActionKind.CONFIRM)!!.act("b", PartyActionKind.CONFIRM)!!.score("a"))
            assertEquals(0, game(GameKind.WORDGRID, listOf("a")).submit("a", odd).score("a"))
        }
    }

    @Test
    fun maze() {
        for (l in GameLevel.entries) repeat(20) { s ->
            val m = Maze.of(l, s); assertTrue((0 until m.w * m.h).all { m.open[it] != 0 })
            val sol = m.solution(); assertEquals(m.goal, sol.last()); assertTrue(sol.size >= m.w + m.h - 1)
            val path = sol.zipWithNext { a, b -> (0..3).first { m.canGo(a, it) && m.step(a, it) == b } }.joinToString("")
            assertTrue(m.solves(path)); assertFalse(m.solves(path.dropLast(1))); assertContentEquals(m.open, Maze.of(l, s).open)
        }
        val g = game(GameKind.MAZE); val m = Maze.of(g)
        val path = m.solution().zipWithNext { a, b -> (0..3).first { m.canGo(a, it) && m.step(a, it) == b } }.joinToString("")
        assertNull(g.act("a", PartyActionKind.SUBMIT, "1111111"))
        val x = g.submit("a", path, ms = 9000).submit("b", path, ms = 4000).submit("c", "")
        assertEquals(mapOf("a" to 7, "b" to 10, "c" to 0), x.scores)
        assertEquals(5 + 2, Xp.forFinishedGame(game(GameKind.MAZE, listOf("a")).submit("a", path)).values.single().first)
    }

    @Test
    fun estimateAndEither() {
        for (l in GameLevel.entries) {
            assertTrue(EstimateBank.of(l).size >= 30 && EitherBank.of(l).size >= 45)
            assertTrue(EstimateBank.of(l).all { it.q.endsWith("?") && it.value > 0 }); assertTrue(EitherBank.of(l).all { it.a.isNotBlank() && it.b.isNotBlank() })
            assertEquals(EitherBank.of(l).size, EitherBank.of(l).map { it.id }.distinct().size)
        }
        val g = game(GameKind.ESTIMATE, rounds = 2); val v = g.party!!.now.questions.single().value
        assertNull(g.act("a", PartyActionKind.SUBMIT, "viel")); assertNull(g.act("a", PartyActionKind.SUBMIT, "-1"))
        val x = g.submit("a", "$v").submit("b", "${v + 2}").submit("c", "${v + 2}")
        assertEquals(mapOf("a" to 15, "b" to 5, "c" to 5), x.scores); assertEquals(2, x.round)
        assertNotEquals(g.party!!.now.questions, x.party!!.now.questions); assertNull(Party.apply(x, "a", PartyAction(PartyActionKind.SUBMIT, Party.key(g), listOf("1")), false, 0, n))
        // Zeit abgelaufen ohne Schätzung: keine Punkte, die Runde geht trotzdem weiter
        assertEquals(listOf(40, 30, 20), GameLevel.entries.map { Party.seconds(game(GameKind.ESTIMATE).copy(level = it)) })
        val late = g.submit("a", "").submit("b", "${v + 50}").submit("c"); assertEquals(2, late.round)
        assertEquals(listOf(0, 10, 0), listOf("a", "b", "c").map { late.score(it) })
        val none = g.submit("a", "").submit("b", "").submit("c", ""); assertEquals(2, none.round); assertEquals(0, none.scores.values.sum())
        // Abgebrochen: nur Trost-XP. Abschließen nur durch Admins
        assertNull(x.act("b", PartyActionKind.NEXT)); assertTrue(x.act("a", PartyActionKind.NEXT, admin = true)!!.finished)
        val stop = x.copy(finished = true, moves = x.moves + 1); assertNull(Games.validate(x, stop, "a", true)); assertEquals(3, Xp.forFinishedGame(stop)["a"]!!.first)

        var e = game(GameKind.EITHER, listOf("a", "b")); assertEquals("a", e.party!!.now.focus)
        e = e.submit("a", "0", "1", "0", "1", "0").submit("b", "0", "1", "1", "1", "")
        assertEquals(15, e.score("b")); assertEquals("b", e.party!!.now.focus); assertEquals(1, e.round); assertFalse(e.finished)
        e = e.submit("b", "0", "0", "0", "0", "0").submit("a", "0", "0", "0", "0", "0"); assertTrue(e.finished); assertEquals(25, e.score("a"))
    }

    @Test
    fun ludo() {
        // Viele ganze Spiele gegen den Computer und zu viert, jeder Schritt wird geprüft
        for (l in GameLevel.entries) for (p in listOf(listOf("a", Board.CPU), listOf("a", "b", "c", "d"), listOf("a", "b", Board.CPU))) repeat(6) { seed ->
            val r = Random(seed); var g = Games.new(GameKind.LUDO, p, l, 1, "a"); assertNull(Games.validate(null, g, "a", false))
            var steps = 0
            while (!g.finished) {
                val s = g.ludo!!; assertNotEquals(Board.CPU, g.current)
                val a = if (s.die == 0) LudoStep(g.turn, r.nextInt(1, 7)) else LudoStep(g.turn, s.die, Ludo.options(s, g.turn, s.die, l).random(r))
                val x = Ludo.act(g, a, r, n)!!
                assertNull(Games.validate(g, x, g.current!!, false)); g = x
                val f = g.ludo!!.tokens.flatMapIndexed { i, t -> t.mapNotNull { Ludo.field(g.ludo!!, i, it) } }; assertEquals(f.size, f.distinct().size)
                assertTrue(++steps < 5000)
            }
            assertEquals(20 + 10 * Ludo.count(l), Games.ranking(g).first().second); assertTrue(Xp.forFinishedGame(g).isNotEmpty())
        }
        val g = Games.new(GameKind.LUDO, listOf("a", "b"), GameLevel.MEDIUM, 1, "a")
        // Drei Versuche, dann die nächste Person; mit einer 6 muss eine Figur heraus
        var x = g; repeat(2) { x = Ludo.act(x, LudoStep(0, 3))!!; assertEquals(0, x.turn) }; x = Ludo.act(x, LudoStep(0, 3))!!; assertEquals(1, x.turn)
        val six = Ludo.act(g, LudoStep(0, 6))!!; assertEquals(6, six.ludo!!.die); assertNull(Ludo.act(six, LudoStep(0, 5)))
        val out = Ludo.act(six, LudoStep(0, 6, 0))!!; assertEquals(0, out.turn); assertEquals(0, out.ludo!!.tokens[0][0])
        // Schummeln und fremde Züge
        assertNotNull(Games.validate(six, out.copy(ludo = out.ludo!!.copy(tokens = listOf(listOf(40, -1, -1, -1), List(4) { -1 }))), "a", false))
        assertNotNull(Games.validate(six, out, "b", false))
        val skip = Ludo.skip(g.copy(moves = 1))!!; assertNull(Games.validate(g, skip, "p", true)); assertNotNull(Games.validate(g, skip, "b", false))
        assertNull(Ludo.skip(Games.new(GameKind.LUDO, listOf("a", Board.CPU), GameLevel.EASY, 1, "a")))
    }

    /** 0.27.0: Farbe selbst wählen. */
    @Test
    fun ludoColors() {
        val p = listOf("a", "b", Board.CPU)
        fun new(c: List<Int>?) = Games.new(GameKind.LUDO, p, GameLevel.EASY, 1, "a", colors = c)
        assertEquals(emptyList(), new(listOf(0, 1, 2)).ludo!!.colors, "wie ohne Auswahl")
        assertEquals(emptyList(), new(listOf(4, 4, 2)).ludo!!.colors)
        val g = new(listOf(4, 6, 2)); assertNull(Games.validate(null, g, "a", false)); assertEquals(4, g.ludo!!.color(0)); assertEquals(1, new(null).ludo!!.color(1))
        for (bad in listOf(listOf(4, 4, 2), listOf(4, 9, 2), listOf(4))) assertNotNull(Games.validate(null, g.copy(ludo = g.ludo!!.copy(colors = bad)), "a", false))
        // b wechselt, obwohl a dran ist; nur auf eine freie Farbe und nur die eigene
        val x = Ludo.recolor(g, "b", 3, n)!!; assertNull(Games.validate(g, x, "b", false)); assertEquals(listOf(4, 3, 2), x.ludo!!.colors); assertEquals(0, x.turn)
        assertNotNull(Games.validate(g, x, "c", false)); assertNotNull(Games.validate(g, x.copy(turn = 1), "b", false)); assertNotNull(Games.validate(g, x.copy(scores = mapOf("b" to 5)), "b", false))
        assertNull(Ludo.recolor(g, "b", 4, n)); assertNull(Ludo.recolor(g, "c", 5, n))
        // Farben bleiben beim Ziehen erhalten; mit einer Figur im Spiel ist die Wahl vorbei
        var y = Ludo.act(x, LudoStep(0, 6))!!; assertNull(Games.validate(x, y, "a", false)); y = Ludo.act(y, LudoStep(0, 6, 0))!!
        assertEquals(listOf(4, 3, 2), y.ludo!!.colors); assertNull(Ludo.recolor(y, "a", 0, n)); assertNotNull(Ludo.recolor(y, "b", 0, n))
    }

    @Test
    fun oldDataStaysReadable() {
        val old = """{"kind":"DICE","players":["a"],"moves":3}"""
        assertNull(FamilyJson.decodeFromString(GameData.serializer(), old).party); assertNotNull(ArcadeGame.of("stack"))
    }
}
