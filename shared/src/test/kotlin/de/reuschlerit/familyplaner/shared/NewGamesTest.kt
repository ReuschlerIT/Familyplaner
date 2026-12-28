package de.reuschlerit.familyplaner.shared

import kotlin.random.Random
import kotlin.test.*

/** 0.25.0: Familien-Paare, Schatzsuche auf See, Malen & Raten. */
class NewGamesTest {
    private val n = { s: String -> s.uppercase() }

    // ---------------------------------------------------------------- Familien-Paare

    private fun pairsGame(players: List<String> = listOf("a", "b"), setup: PairsSetup? = null, level: GameLevel = GameLevel.EASY) =
        Games.new(GameKind.PAIRS, players, level, 1, "a", 5, setup).also { assertNull(Games.validate(null, it, "a", false)) }
    private fun mate(g: GameData, i: Int) = g.pairs!!.cards.indices.first { it != i && g.pairs!!.cards[it] == g.pairs!!.cards[i] }
    private fun other(g: GameData, i: Int) = g.pairs!!.cards.indices.first { g.pairs!!.owner[it] < 0 && g.pairs!!.cards[it] != g.pairs!!.cards[i] }

    @Test
    fun pairsStreakAndTurns() {
        var g = pairsGame()
        val x = Pairs.turn(g, "a", 0, mate(g, 0), "A")!!
        assertNull(Games.validate(g, x, "a", false)); g = x
        assertEquals("a", g.current); assertEquals(10, g.score("a"))
        val i = g.pairs!!.owner.indexOf(-1)
        g = Pairs.turn(g, "a", i, mate(g, i), "A")!!
        assertEquals(25, g.score("a")); assertEquals(1, g.pairs!!.combos["a"])
        assertNull(Pairs.turn(g, "a", 0, mate(g, 0), "A"), "liegt nicht mehr")
        val j = g.pairs!!.owner.indexOf(-1)
        val miss = Pairs.turn(g, "a", j, other(g, j), "A")!!
        assertNull(Games.validate(g, miss, "a", false)); assertEquals("b", miss.current); assertEquals(0, miss.pairs!!.streak)
        assertNull(Pairs.turn(miss, "a", j, mate(g, j), "A"))
        // Schummeln: fremde Punkte, falscher Besitz
        assertNotNull(Games.validate(g, miss.copy(scores = mapOf("a" to 999)), "a", false))
        assertNotNull(Games.validate(g, miss.copy(pairs = miss.pairs!!.copy(owner = miss.pairs!!.owner.map { 0 })), "a", false))
        // Überspringen nur durch Admins
        val skip = Pairs.skip(miss.copy(moves = miss.moves + 1))
        assertNull(Games.validate(miss, skip, "a", true)); assertNotNull(Games.validate(miss, skip, "b", false))
    }

    @Test
    fun pairsSecondTryGalleryAndXp() {
        val photos = List(6) { java.util.UUID(1, it.toLong()).toString() }
        var g = pairsGame(setup = PairsSetup(photos, true, listOf("a", "fremd")))
        assertTrue(g.pairs!!.gallery); assertEquals(listOf("a"), g.pairs!!.helped); assertEquals(photos, g.pairs!!.motifs)
        assertNotNull(Games.validate(null, g.copy(pairs = g.pairs!!.copy(motifs = photos.map { "x$it" })), "a", false))
        g = Pairs.turn(g, "a", 0, other(g, 0), "A")!!; assertEquals("a", g.current)
        g = Pairs.turn(g, "a", 0, other(g, 0), "A")!!; assertEquals("b", g.current)
        // Zu wenige Fotos: Standardmotive
        assertFalse(pairsGame(setup = PairsSetup(photos.take(3), true)).pairs!!.gallery)
        while (!g.finished) { val i = g.pairs!!.owner.indexOf(-1); val nx = Pairs.turn(g, "b", i, mate(g, i), "B")!!; assertNull(Games.validate(g, nx, "b", false)); g = nx }
        assertTrue(Pairs.complete(g)); assertEquals(6, Pairs.found(g, "b"))
        val xp = Xp.forFinishedGame(g)
        assertEquals(30 + 6 + 2 * 5, xp["b"]!!.first); assertEquals(10, xp["a"]!!.first)
        // Vorzeitig beendet: kein Sieg
        val early = Pairs.turn(pairsGame(), "a", 0, mate(pairsGame(), 0), "A")!!.let { it.copy(finished = true, moves = it.moves + 1) }
        assertEquals(3, Xp.forFinishedGame(early)["a"]!!.first)
        Pairs.THEMES.values.forEach { assertTrue(it.size >= 15 && it.distinct().size == it.size) }
        assertEquals(Pairs.THEMES.values.flatten().size, Pairs.THEMES.values.flatten().distinct().size)
    }

    // ---------------------------------------------------------------- Schatzsuche

    @Test
    fun seaFieldsAreValid() {
        for (l in GameLevel.entries) repeat(200) { assertTrue(Sea.validField(l, Sea.randomField(l, Random(it)))) }
        val f = Sea.randomField(GameLevel.EASY, Random(1))
        assertFalse(Sea.validField(GameLevel.EASY, f.copy(chests = listOf(f.ships[0][0], f.chests[1]))))
        assertFalse(Sea.validField(GameLevel.EASY, f.copy(ships = listOf(listOf(0, 1, 2), listOf(6, 7), listOf(30, 31)))), "Berührung")
        assertFalse(Sea.validField(GameLevel.EASY, f.copy(ships = listOf(listOf(4, 5, 6), listOf(18, 19), listOf(30, 31)))), "über den Rand")
    }

    @Test
    fun seaForTwo() {
        var g = Games.new(GameKind.SEA, listOf("a", "b", "c"), GameLevel.EASY, 3, "a", 1)
        assertEquals(2, g.players.size); assertNull(Games.validate(null, g, "a", false))
        for (p in listOf("a", "b")) { assertEquals(p, g.current); val x = Sea.place(g, p, Sea.randomField(GameLevel.EASY, Random(3)), p)!!; assertNull(Games.validate(g, x, p, false)); g = x }
        assertEquals("a", g.current); assertFalse(g.sea!!.placing)
        val foe = g.sea!!.fields[1]
        val chest = Sea.play(g, listOf(SeaAction(0, foe.chests[0])), n)!!
        assertNull(Games.validate(g, chest, "a", false)); assertEquals("a", chest.current); assertEquals(1, chest.sea!!.fields[0].scopes); assertEquals(2, chest.score("a"))
        assertNotNull(Games.validate(g, chest.copy(sea = chest.sea!!.copy(fields = chest.sea!!.fields.map { it.copy(scopes = 5) })), "a", false))
        g = chest
        val scope = Sea.play(g, listOf(SeaAction(0, foe.ships[0][1], SeaTool.SCOPE)), n)!!
        assertNull(Games.validate(g, scope, "a", false)); assertEquals("a", scope.current); assertTrue(foe.ships[0][1] in scope.sea!!.fields[1].spotted)
        assertNull(Sea.play(scope, listOf(SeaAction(0, 0, SeaTool.SCOPE)), n), "kein Fernrohr mehr")
        g = scope
        val water = (0 until 36).first { it !in foe.shipCells && it !in foe.chests }
        val miss = Sea.play(g, listOf(SeaAction(0, water)), n)!!
        assertEquals("b", miss.current); assertNull(Games.validate(g, miss, "a", false))
        assertNotNull(Games.validate(g, miss.copy(finished = true), "a", false))
        for (c in foe.ships.flatten()) { val x = Sea.play(g, listOf(SeaAction(0, c)), n)!!; assertNull(Games.validate(g, x, "a", false)); g = x }
        assertTrue(g.finished); assertEquals(0, Sea.winner(g))
        assertEquals(30 + 3, Xp.forFinishedGame(g)["a"]!!.first)
    }

    @Test
    fun seaAgainstComputer() {
        val wins = GameLevel.entries.associateWith { 0 }.toMutableMap()
        for (l in GameLevel.entries) repeat(30) { seed ->
            val r = Random(seed)
            var g = Games.new(GameKind.SEA, listOf("a", Board.CPU), l, 1, "a", seed)
            assertNull(Games.validate(null, g, "a", false))
            g = Sea.place(g, "a", Sea.randomField(l, r), "A")!!
            var guard = 0
            while (!g.finished) {
                assertTrue(guard++ < 300); assertEquals("a", g.current)
                val s = g.sea!!; val a = SeaAction(0, (0 until s.size * s.size).filter { it !in s.fields[1].shots }.random(r))
                val (ns, again) = Sea.step(s, a)!!
                val x = Sea.play(g, listOf(a) + if (again || ns.fields[1].allSunk) emptyList() else Sea.cpuTurn(ns, 1, l, r), n)!!
                assertNull(Games.validate(g, x, "a", false)); g = x
            }
            assertTrue(g.score(g.players[Sea.winner(g)!!]) > g.score(g.players[1 - Sea.winner(g)!!]))
            if (Sea.winner(g) == 1) wins[l] = wins[l]!! + 1
        }
        assertTrue(wins[GameLevel.HARD]!! >= 27, "schwer gewinnt gegen Zufall: $wins")
    }

    // ---------------------------------------------------------------- Malen & Raten

    private val pic = listOf(DrawStroke(1, 10, listOf(0, 0, 500, 500)))
    private fun act(g: GameData, m: String, k: DrawActionKind, text: String = "", admin: Boolean = false, sec: Int = 0, strokes: List<DrawStroke> = emptyList()) =
        Draw.apply(g, m, DrawAction(k, Draw.turnKey(g), text, sec, strokes), admin, n, 1)

    @Test
    fun drawRound() {
        var g = Games.new(GameKind.DRAW, listOf("a", "b", "c"), GameLevel.EASY, 1, "a", 2)
        assertNull(Games.validate(null, g, "a", false))
        assertNotNull(Games.validate(null, Games.new(GameKind.DRAW, listOf("a"), GameLevel.EASY, 1, "a", 2), "a", false))
        assertNull(act(g, "b", DrawActionKind.CHOOSE, g.draw!!.offer[0])); assertNull(act(g, "a", DrawActionKind.CHOOSE, "Quatsch"))
        assertFalse(Draw.canAct(g, "b"))
        val w = g.draw!!.offer[0]
        g = act(g, "a", DrawActionKind.CHOOSE, w)!!
        assertTrue(Draw.canAct(g, "b")); assertNull(act(g, "a", DrawActionKind.GUESS, w))
        g = act(g, "b", DrawActionKind.GUESS, "Falsch")!!; assertEquals("Falsch", g.draw!!.guesses.single().text)
        g = act(g, "b", DrawActionKind.GUESS, "der ${w.uppercase()} ", sec = 12)!!
        assertEquals(14, g.score("b")); assertEquals(5, g.score("a")); assertFalse(w in g.draw!!.guesses.map { it.text })
        assertNull(act(g, "b", DrawActionKind.GUESS, w), "schon erraten")
        // Direkt gespeicherte Änderungen nimmt der Server nicht an
        assertNotNull(Games.validate(g, g.copy(moves = g.moves + 1, scores = mapOf("a" to 500)), "a", true))
        assertNull(act(g, "a", DrawActionKind.FINISH)); assertNull(act(g, "a", DrawActionKind.FINISH, strokes = listOf(DrawStroke(1, 1, listOf(0, 2000)))))
        g = act(g, "a", DrawActionKind.FINISH, strokes = pic)!!
        assertEquals("a", g.current); assertNull(act(g, "b", DrawActionKind.NEXT))
        val old = DrawAction(DrawActionKind.GIVE_UP, Draw.turnKey(g))
        g = Draw.apply(g, "c", old, false, n, 1)!!
        assertEquals("b", g.current); assertEquals(w, g.draw!!.last!!.word); assertNull(g.draw!!.word); assertFalse(w in g.draw!!.offer)
        assertNull(Draw.apply(g, "c", old, false, n, 1), "gehört zum vorigen Bild")
        g = act(g, "x", DrawActionKind.NEXT, admin = true)!!; assertEquals("c", g.current)
        g = act(g, "c", DrawActionKind.CHOOSE, g.draw!!.offer[1])!!
        g = act(g, "c", DrawActionKind.FINISH, strokes = pic)!!
        g = act(g, "a", DrawActionKind.GIVE_UP)!!; g = act(g, "b", DrawActionKind.GIVE_UP)!!
        assertTrue(g.finished)
        val xp = Xp.forFinishedGame(g); assertEquals(32, xp["b"]!!.first); assertEquals(12, xp["a"]!!.first); assertEquals(10, xp["c"]!!.first)
        assertEquals(g, FamilyJson.decodeFromString(GameData.serializer(), FamilyJson.encodeToString(GameData.serializer(), g)))
    }

    @Test
    fun drawWordsAndMatching() {
        assertTrue(Draw.matches("Käse", "kaese")); assertTrue(Draw.matches("U-Boot", "u boot")); assertTrue(Draw.matches("Fuß", "Der Fuss"))
        assertTrue(Draw.near("Banane", "Bannane")); assertTrue(Draw.near("Hammer", "Hamer")); assertFalse(Draw.near("Hund", "Katze")); assertFalse(Draw.near("Eis", "Ei"))
        assertEquals("_ - _ _ _ _", Draw.blanks("U-Boot"))
        GameLevel.entries.forEach { assertTrue(Draw.words(it).size >= 70) }
        assertEquals(15, Draw.points(0)); assertEquals(10, Draw.points(500)); assertEquals(15, Draw.points(-5))
    }
}
