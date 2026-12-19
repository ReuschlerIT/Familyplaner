package de.reuschlerit.familyplaner.shared

import kotlin.test.*

class GamesTest {
    private val players = listOf("a", "b", "c")

    @Test
    fun turnOrderAndRounds() {
        var g = Games.new(GameKind.QUIZ, players, GameLevel.EASY, rounds = 2, createdBy = "a")
        assertEquals("a", g.current)
        g = Games.advance(g); assertEquals("b", g.current); assertEquals(1, g.round)
        g = Games.advance(g); g = Games.advance(g)
        // Quiz (0.16.2): Runde 2 beginnt der Nächste
        assertEquals("b", g.current); assertEquals(2, g.round); assertFalse(g.finished)
        repeat(3) { g = Games.advance(g) }
        assertTrue(g.finished)
    }

    @Test
    fun serverValidation() {
        val g = Games.new(GameKind.QUIZ, players, GameLevel.MEDIUM, 3, "a")
        assertNull(Games.validate(null, g, "a", admin = true))
        assertEquals("not_player", Games.validate(null, g, "x", admin = false))
        val moved = g.copy(moves = 1, turn = 1)
        assertNull(Games.validate(g, moved, "a", admin = false))
        assertEquals("not_your_turn", Games.validate(g, moved, "b", admin = false))
        assertNull(Games.validate(g, moved, "b", admin = true))
        assertEquals("stale", Games.validate(g, g.copy(moves = 2), "a", admin = false))
        assertEquals("not_admin", Games.validate(g, moved.copy(players = listOf("a", "b"), scores = emptyMap()), "a", admin = false))
        assertEquals("bad_players", Games.validate(g, moved.copy(players = listOf("a", "a")), "a", admin = true))
        assertEquals("bad_start", Games.validate(null, g.copy(scores = mapOf("a" to 50)), "a", admin = true))
    }

    @Test
    fun quizBankIsSane() {
        val qs = QuizBank.questions
        assertTrue(qs.size >= 100)
        assertEquals(qs.size, qs.map { it.id }.distinct().size)
        qs.forEach { q ->
            assertEquals(4, q.a.size, q.q)
            assertEquals(4, q.a.distinct().size, q.q)
            assertTrue(q.level in 1..3)
        }
        // Jede Kategorie hat Fragen für jede Stufe
        qs.groupBy { it.cat }.forEach { (cat, list) -> assertEquals(setOf(1, 2, 3), list.map { it.level }.toSet(), cat) }
    }

    @Test
    fun mathQuestionsAreCorrect() {
        GameLevel.entries.forEach { lv ->
            repeat(200) { i ->
                val q = Quiz.mathQuestion(lv, kotlin.random.Random(i))
                assertEquals(4, q.a.distinct().size)
                val expr = q.q.removePrefix("Wie viel ist ").removeSuffix("?")
                assertEquals(eval(expr), q.a[0].toInt(), expr)
            }
        }
    }

    private fun eval(e: String): Int {
        Regex("""(\d+) % von (\d+)""").matchEntire(e)?.let { return it.groupValues[2].toInt() * it.groupValues[1].toInt() / 100 }
        Regex("""(\d+) × (\d+) \+ (\d+)""").matchEntire(e)?.let { return it.groupValues[1].toInt() * it.groupValues[2].toInt() + it.groupValues[3].toInt() }
        val (a, op, b) = Regex("""(\d+) (.) (\d+)""").matchEntire(e)!!.destructured
        return when (op) { "+" -> a.toInt() + b.toInt(); "−" -> a.toInt() - b.toInt(); "×" -> a.toInt() * b.toInt(); ":" -> a.toInt() / b.toInt(); else -> error(op) }
    }

    @Test
    fun quizRoundSharesQuestions() {
        var g = Games.new(GameKind.QUIZ, listOf("a", "b"), GameLevel.EASY, 1, "a")
        val qs = Quiz.pick("Tiere", GameLevel.EASY, emptyList(), 1)
        assertEquals(3, qs.size)
        assertTrue(qs.all { it.level == 1 })
        g = Quiz.submit(g, "a", "Tiere", qs, listOf(15, 0, 12), "A")
        assertEquals(27, g.score("a")); assertEquals("b", g.current)
        assertEquals(qs, g.quiz!!.questions)
        g = Quiz.submit(g, "b", null, null, listOf(0, 0, 0), "B")
        assertTrue(g.finished)
        assertTrue(g.quiz!!.questions.isEmpty())
        assertEquals(3, g.quiz!!.used.size)
        assertEquals(15, Quiz.points(GameLevel.EASY, true, 25))
        assertEquals(0, Quiz.points(GameLevel.HARD, false, 15))
    }

    @Test
    fun quizCategoryChooserRotates() {
        var g = Games.new(GameKind.QUIZ, listOf("a", "b", "c"), GameLevel.EASY, 3, "a")
        val qs = Quiz.pick("Tiere", GameLevel.EASY, emptyList(), 1)
        // Runde 1: a wählt, dann b, c
        g = Quiz.submit(g, "a", "Tiere", qs, listOf(1, 1, 1), "A")
        g = Quiz.submit(g, "b", null, null, listOf(0, 0, 0), "B")
        g = Quiz.submit(g, "c", null, null, listOf(0, 0, 0), "C")
        // Runde 2: b beginnt und wählt die Kategorie
        assertEquals(2, g.round); assertEquals("b", g.current); assertTrue(g.quiz!!.questions.isEmpty())
        g = Quiz.submit(g, "b", "Sport", qs, listOf(0, 0, 0), "B")
        assertEquals("Sport", g.quiz!!.category); assertEquals("c", g.current)
        g = Quiz.submit(g, "c", null, null, listOf(0, 0, 0), "C")
        assertEquals("a", g.current); assertEquals(2, g.round)
        g = Quiz.submit(g, "a", null, null, listOf(0, 0, 0), "A")
        // Runde 3: c beginnt
        assertEquals(3, g.round); assertEquals("c", g.current); assertEquals(null, g.quiz!!.category)
        g = Quiz.submit(g, "c", "Tiere", qs, listOf(0, 0, 0), "C")
        g = Quiz.submit(g, "a", null, null, listOf(0, 0, 0), "A")
        assertFalse(g.finished)
        g = Quiz.submit(g, "b", null, null, listOf(0, 0, 0), "B")
        assertTrue(g.finished)
        // Überspringen am Rundenende: nächste Runde beginnt trotzdem der Richtige
        var h = Games.new(GameKind.QUIZ, listOf("a", "b"), GameLevel.EASY, 5, "a")
        h = Quiz.submit(h, "a", "Tiere", qs, listOf(0, 0, 0), "A")
        h = Games.advance(h.copy(moves = h.moves + 1))
        assertEquals(2, h.round); assertEquals("b", h.current)
    }

    @Test
    fun wordsGuessing() {
        var g = Games.new(GameKind.WORDS, listOf("a", "b"), GameLevel.MEDIUM, 1, "a")
        g = Words.startRound(g, "a", "Katze" to "Tier", "A", 1)
        // Eigenes Wort: der Wortgeber rät nicht mit
        assertEquals("b", g.current); assertEquals("a", g.words!!.setter)
        g = Words.guess(g, "b", "a", "B")
        assertEquals(4, g.score("b")); assertEquals("b", g.current)
        assertEquals("_A___", Words.revealed(g.words!!))
        g = Words.guess(g, "b", "q", "B")
        assertEquals(1, g.words!!.wrong)
        g = Words.guess(g, "b", "katze", "B")
        assertTrue(g.words!!.over); assertEquals("b", g.words!!.solvedBy); assertTrue(g.finished)
        assertTrue(Words.validWord("Straße")); assertFalse(Words.validWord("ab")); assertFalse(Words.validWord("Hallo1"))
        assertTrue(WordBank.words.all { Words.validWord(it.word) })
    }

    @Test
    fun wordsTurnPassesOnlyOnMiss() {
        var g = Games.new(GameKind.WORDS, listOf("a", "b", "c"), GameLevel.MEDIUM, 2, "a")
        g = Words.startRound(g, "a", "Katze" to "", "A", 1)
        assertEquals("b", g.current)
        g = Words.guess(g, "b", "k", "B"); assertEquals("b", g.current)      // richtig: bleibt dran
        g = Words.guess(g, "b", "t", "B"); assertEquals("b", g.current)
        g = Words.guess(g, "b", "x", "B"); assertEquals("c", g.current)      // falsch: nächster (Wortgeber wird übersprungen)
        g = Words.guess(g, "c", "zz", "C"); assertEquals("b", g.current)     // falsches Wort: auch weiter
    }

    @Test
    fun wordsSetterGetsPointsWhenNobodySolves() {
        var g = Games.new(GameKind.WORDS, listOf("a", "b"), GameLevel.HARD, 2, "a")
        g = Words.startRound(g, "a", "Xylophon" to "", "A", 1)
        "QJKDWV".forEach { c -> g = Words.guess(g, "b", c.toString(), "B") }
        assertTrue(g.words!!.over); assertNull(g.words!!.solvedBy)
        assertEquals(15, g.score("a")); assertFalse(g.finished)
    }

    @Test
    fun islandGatherBuildAndAges() {
        var g = Games.new(GameKind.ISLAND, listOf("a", "b"), GameLevel.EASY, 0, "a", seed = 42)
        val s0 = g.island!!
        assertEquals(81, s0.tiles.length)
        "FRBCW".forEach { assertTrue(it in s0.tiles, "$it fehlt") }
        val forest = s0.tiles.indexOf('F')
        val r = Island.gather(s0, forest, GameLevel.EASY, "A")!!
        assertEquals(5, r.state.res["holz"]) // 2 Start + 2 + 1 (leicht)
        assertNull(Island.gather(r.state, forest, GameLevel.EASY, "A"), "Feld in dieser Runde schon abgeerntet")
        g = Island.apply(g, "a", r)!!
        assertEquals(1, g.moves); assertEquals("a", g.current); assertEquals(3, g.island!!.actionsLeft)
        g = Island.apply(g, "a", null, endTurn = true)!!
        assertEquals("b", g.current); assertEquals(4, g.island!!.actionsLeft)
        // Bauen: genug Rohstoffe geben und Lagerfeuer setzen
        val rich = g.island!!.copy(res = mapOf("holz" to 20, "stein" to 20, "fasern" to 20, "beeren" to 20))
        val grass = rich.tiles.indices.first { rich.tiles[it] == 'G' }
        val built = Island.build(rich, "feuer", grass, GameLevel.EASY, "B")!!
        assertEquals("feuer", built.state.buildings[grass])
        assertNull(Island.build(built.state, "werkbank", grass, GameLevel.EASY, "B"), "Feld belegt")
        assertNull(Island.build(rich, "huette", grass, GameLevel.EASY, "B"), "Zeitalter fehlt")
        assertFalse(Island.canAgeUp(built.state, GameLevel.EASY))
        var s = built.state
        val free = s.tiles.indices.filter { s.tiles[it] == 'G' && it != grass }
        s = Island.build(s.copy(actionsLeft = 9), "unterstand", free[0], GameLevel.EASY, "B")!!.state
        s = Island.build(s, "werkbank", free[1], GameLevel.EASY, "B")!!.state
        assertTrue(Island.canAgeUp(s, GameLevel.EASY))
        s = Island.ageUp(s, GameLevel.EASY, "B")!!.state
        assertEquals(1, s.age)
        // Werkzeug nur einmal
        s = Island.craft(s.copy(res = s.res + ("holz" to 10) + ("stein" to 10)), "axt", GameLevel.EASY, "B")!!.state
        assertNull(Island.craft(s, "axt", GameLevel.EASY, "B"))
    }

    @Test
    fun islandRoundEndProducesAndNeverEnds() {
        var g = Games.new(GameKind.ISLAND, listOf("a"), GameLevel.HARD, 0, "a", seed = 7)
        val grass = g.island!!.tiles.indexOf('G')
        g = g.copy(island = g.island!!.copy(buildings = mapOf(grass to "huehner"), animals = mapOf(grass to 3)))
        g = Island.apply(g, "a", null, endTurn = true)!!
        assertEquals(2, g.round)
        assertEquals(3, g.island!!.res["eier"])
        assertFalse(g.finished)
        repeat(30) { g = Island.apply(g, "a", null, endTurn = true)!! }
        assertFalse(g.finished)
        assertTrue(g.island!!.res.values.all { it >= 0 })
    }

    @Test
    fun serialization() {
        val g = Games.new(GameKind.ISLAND, players, GameLevel.MEDIUM, 0, "a", seed = 3)
        val json = FamilyJson.encodeToString(GameData.serializer(), g)
        assertEquals(g, FamilyJson.decodeFromString(GameData.serializer(), json))
    }
}
