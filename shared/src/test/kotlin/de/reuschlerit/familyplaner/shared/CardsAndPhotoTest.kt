package de.reuschlerit.familyplaner.shared

import kotlin.random.Random
import kotlin.test.*

/** 0.31.0: Kartenstapel, Geheimwort, Foto-Rätsel und XP vom Zahlenschieber. */
class CardsAndPhotoTest {
    private val n = { s: String -> s.uppercase() }
    private fun cards(players: List<String>, level: GameLevel = GameLevel.MEDIUM, rounds: Int = 1, seed: Int = 7) =
        Games.new(GameKind.CARDS, players, level, rounds, "a", seed).also { assertNull(Games.validate(null, it, "a", false)) }
    private fun red(num: Int) = (num - 1) * 2; private fun blue(num: Int) = 26 + (num - 1) * 2
    private fun table(level: GameLevel, top: Int, vararg hands: List<Int>, deck: List<Int> = listOf(90, 91, 92, 93, 94)) =
        CardsState(1, hands.toList(), deck, listOf(top), Cards.color(top), wins = hands.map { 0 })

    @Test
    fun deckAndDeal() {
        val s = Cards.deal(6, GameLevel.HARD, 3)
        assertEquals((0 until Cards.COUNT).toList(), (s.hands.flatten() + s.deck + s.pile).sorted())
        assertTrue(s.hands.all { it.size == 7 } && Cards.type(s.top) < 10)
        assertEquals("Blau 3", Cards.name(blue(3))); assertEquals("Farbwunsch (Gelb)", Cards.name(105, 3)); assertEquals("Rot Zwei ziehen", Cards.name(24))
        assertEquals(6, (0 until 110).count(Cards::isWish)); assertEquals(80, (0 until 110).count { Cards.type(it) < 10 })
    }

    @Test
    fun rules() {
        val skip = 20; val rev = 22; val two = 24; val wish = 104
        val s = table(GameLevel.MEDIUM, red(5), listOf(red(1), blue(5), blue(1), skip, rev, two, wish), listOf(red(2), 30), listOf(red(3), 31))
        fun st(c: Int, w: Int = -1) = Cards.step(s, 0, CardStep(0, c, w), GameLevel.MEDIUM)
        assertEquals(1, st(red(1))!!.second); assertEquals(1, st(blue(5))!!.first.color); assertNull(st(blue(1)))
        assertEquals(2, st(skip)!!.second); assertEquals(-1 to 2, st(rev)!!.let { it.first.dir to it.second })
        assertEquals(4 to 2, st(two)!!.let { it.first.hands[1].size to it.second })
        assertNull(st(wish)); assertNull(st(red(1), 2)); assertEquals(3 to 1, st(wish, 3)!!.let { it.first.color to it.second })
        assertNull(Cards.step(s, 0, CardStep(1, red(2)), GameLevel.MEDIUM))
        // Schwer: Zwei ziehen darf weitergegeben werden
        val h = table(GameLevel.HARD, red(5), listOf(two, red(1)), listOf(two + 26, red(2)), listOf(red(3), red(4)))
        val a = Cards.step(h, 0, CardStep(0, two), GameLevel.HARD)!!; assertEquals(2 to 1, a.first.pending to a.second)
        assertNull(Cards.step(a.first, 1, CardStep(1, red(2)), GameLevel.HARD))
        val b = Cards.step(a.first, 1, CardStep(1, two + 26), GameLevel.HARD)!!; assertEquals(4, b.first.pending)
        val c = Cards.step(b.first, 2, CardStep(2), GameLevel.HARD)!!; assertEquals(Triple(6, 0, 0), Triple(c.first.hands[2].size, c.first.pending, c.second))
    }

    @Test
    fun drawKeepAndReshuffle() {
        val s = table(GameLevel.MEDIUM, red(5), listOf(blue(1), blue(2)), listOf(blue(3), blue(4)), deck = listOf(red(9)))
        val d = Cards.step(s, 0, CardStep(0), GameLevel.MEDIUM)!!
        assertEquals(red(9) to 0, d.first.drew to d.second)
        assertNull(Cards.step(d.first, 0, CardStep(0), GameLevel.MEDIUM)); assertNull(Cards.step(s, 0, CardStep(0, keep = true), GameLevel.MEDIUM))
        assertEquals(1, Cards.step(d.first, 0, CardStep(0, keep = true), GameLevel.MEDIUM)!!.second)
        // Stapel leer: Ablage wird neu gemischt; ist gar nichts da, geht es einfach weiter
        val e = s.copy(deck = emptyList(), pile = listOf(70, 72, red(5)))
        assertEquals(1 to 1, Cards.step(e, 0, CardStep(0), GameLevel.MEDIUM)!!.first.let { it.mixes to it.pile.size })
        assertEquals(1, Cards.step(s.copy(deck = emptyList()), 0, CardStep(0), GameLevel.MEDIUM)!!.second)
    }

    /** Ganze Spiele gegen den Computer in allen Stufen; jeder Zug muss die Serverprüfung bestehen. */
    @Test
    fun wholeGames() {
        for (level in GameLevel.entries) for (players in listOf(listOf("a", Board.CPU), listOf("a", "b", "c", Board.CPU), listOf("a", "b"))) for (seed in 1..6) {
            var g = cards(players, level, 2, seed); val r = Random(seed); var k = 0
            while (!g.finished) {
                assertTrue(k++ < 2000)
                val me = g.turn; val s = g.cards!!; val can = s.hands[me].filter { Cards.fits(s, it) }
                val a = if (can.isEmpty()) CardStep(me) else can.random(r).let { CardStep(me, it, if (Cards.isWish(it)) r.nextInt(4) else -1) }
                val x = assertNotNull(Cards.act(g, a, r, n))
                assertNull(Games.validate(g, x, g.current!!, false)); assertNotNull(Games.validate(g, x, "z", false))
                assertEquals((0 until Cards.COUNT).toList(), x.cards!!.let { it.hands.flatten() + it.deck + it.pile }.sorted())
                assertNotEquals(Board.CPU, x.current)
                g = x
            }
            assertTrue(Cards.over(g)); assertEquals(2, g.cards!!.wins.sum()); assertTrue(Xp.forFinishedGame(g).isNotEmpty())
        }
        val g = cards(listOf("a", "b", Board.CPU))
        val sk = Cards.skip(g.copy(moves = 1))!!; assertEquals("b", sk.current)
        assertNull(Games.validate(g, sk, "b", true)); assertNotNull(Games.validate(g, sk, "b", false))
        assertNotNull(Games.validate(g, g.copy(moves = 1, scores = mapOf("a" to 500)), "a", true))
        val stop = g.copy(moves = 5, finished = true, scores = mapOf("a" to 30, "b" to 0))
        assertEquals(3, Xp.forFinishedGame(stop)["a"]!!.first)
        assertNotNull(Games.validate(null, g.copy(cards = g.cards!!.copy(hands = listOf(listOf(104), listOf(1), listOf(2)))), "a", false))
    }

    private fun GameData.act(m: String, k: PartyActionKind, vararg items: String, ms: Long = 1000) = Party.apply(this, m, PartyAction(k, Party.key(this), items.toList(), ms), false, 5L, n, 3)

    @Test
    fun secretWord() {
        val p = listOf("a", "b", "c", "d")
        var g = Games.new(GameKind.SECRET, p, GameLevel.EASY, 2, "a", 5); assertNull(Games.validate(null, g, "a", false))
        assertNotNull(Games.validate(null, Games.new(GameKind.SECRET, listOf("a", "b"), GameLevel.EASY, 2, "a"), "a", false))
        val x = g.party!!.now.focus!!; val word = g.party!!.now.text
        assertEquals(listOf("a"), Party.waitingFor(g)); assertNull(g.act("b", PartyActionKind.SUBMIT, "Hallo"))
        for (m in p) { assertTrue(Party.canAct(g, m)); g = g.act(m, PartyActionKind.SUBMIT, if (m == "b") "" else " rund  und bunt ")!! }
        assertTrue(g.party!!.review); assertEquals(listOf("rund und bunt"), g.party!!.now.entries["a"])
        val honest = p - x
        assertNull(g.act(honest[0], PartyActionKind.CONFIRM, honest[0])); assertNull(g.act(honest[0], PartyActionKind.CONFIRM, "quatsch"))
        g = g.act(honest[0], PartyActionKind.CONFIRM, x)!!; g = g.act(honest[1], PartyActionKind.CONFIRM, x)!!; g = g.act(honest[2], PartyActionKind.CONFIRM, honest[0])!!
        assertFalse(g.round == 2)
        g = g.act(x, PartyActionKind.CONFIRM, word.lowercase() + " ")!!
        assertEquals(2, g.round); assertEquals(10, g.score(x)); assertEquals(10, g.score(honest[0])); assertEquals(0, g.score(honest[2]))
        assertTrue("erwischt" in g.lastMove!!); assertEquals(listOf("b"), Party.waitingFor(g)); assertNotEquals(word, g.party!!.now.text)
        // Gleichstand: nicht erwischt
        val r = PartyRound(text = "Hund", focus = "a", votes = mapOf("b" to "a", "c" to "b", "a" to "Katze"))
        assertEquals(mapOf("b" to 10, "c" to 0, "a" to 15), Secret.points(r).mapValues { it.value.sum() })
        assertTrue(Secret.points(PartyRound(text = "Hund", focus = "a")).isEmpty())
        GameLevel.entries.forEach { l -> assertTrue(Secret.words(l).size >= 50) }
    }

    @Test
    fun photoRiddle() {
        val ids = List(8) { java.util.UUID(1, it.toLong()).toString() }
        fun new(l: GameLevel, photos: List<String> = ids) = Games.new(GameKind.PHOTO, listOf("a", "b", "c"), l, 2, "a", 4, photos = photos)
        var g = new(GameLevel.EASY); assertNull(Games.validate(null, g, "a", false))
        val first = g.party!!.now; assertEquals(4, first.choices.size); assertTrue(first.text in first.choices)
        assertNotNull(Games.validate(null, new(GameLevel.EASY, ids.take(3)), "a", false)); assertNotNull(Games.validate(null, new(GameLevel.EASY, List(8) { "x$it" }), "a", false))
        g = g.act("a", PartyActionKind.SUBMIT, first.text, ms = 9000)!!; g = g.act("b", PartyActionKind.SUBMIT, first.text, ms = 4000)!!
        g = g.act("c", PartyActionKind.SUBMIT, first.choices.first { it != first.text }, ms = 100)!!
        assertEquals(mapOf("a" to 7, "b" to 10, "c" to 0), g.scores); assertEquals(2, g.round); assertNotEquals(first.text, g.party!!.now.text)
        // Schwer: selbst eintippen, die anderen prüfen
        var h = new(GameLevel.HARD); assertNull(Games.validate(null, h, "a", false)); assertTrue(h.party!!.now.choices.isEmpty())
        h = h.act("a", PartyActionKind.SUBMIT, "Omas Garten", ms = 5000)!!; h = h.act("b", PartyActionKind.SUBMIT, "Quark", ms = 100)!!; h = h.act("c", PartyActionKind.SUBMIT, "")!!
        assertTrue(h.party!!.review)
        h = h.act("a", PartyActionKind.OBJECT, "b|0")!!; h = h.act("c", PartyActionKind.OBJECT, "b|0")!!
        for (m in listOf("a", "b", "c")) h = h.act(m, PartyActionKind.CONFIRM)!!
        assertEquals(mapOf("a" to 10, "b" to 0, "c" to 0), h.scores)
    }

    @Test
    fun sliderXp() {
        assertEquals(listOf(0, 1, 3, 20), listOf(100L, 200L, 2500L, 90_000L).map(Xp::forSlider))
        assertEquals(listOf(0, 3, 8, 15), listOf(0L, 600L, 1200L, 3800L).map { Xp.forArcade(ArcadeGame.PUZZLE, it) }); assertEquals(0, Xp.forArcade(ArcadeGame.STACK, 5000))
        assertTrue(ArcadeGame.PUZZLE.xp && ArcadeGame.SLIDER.xp && !ArcadeGame.STACK.xp)
    }
}
