package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import kotlin.random.Random

// ============================================================================
// 0.31.0: Kartenstapel – Farbe auf Farbe oder Zahl auf Zahl ablegen. Wer zuerst keine Karten mehr hat, gewinnt die Runde.
// 110 Karten: je Farbe zweimal 1–10, dazu je zweimal Aussetzen, Richtungswechsel und Zwei ziehen, außerdem sechs Farbwünsche.
// Karte = Nummer: 0–103 (Farbe = Nummer / 26, Art = Nummer % 26 / 2), ab 104 Farbwunsch.
// ============================================================================

/** Ein Schritt: [card] legen (bei Farbwunsch mit [wish]), -1 = ziehen oder nach dem Ziehen behalten ([keep]). */
@Serializable
data class CardStep(val by: Int, val card: Int = -1, val wish: Int = -1, val keep: Boolean = false)

/** Stand vor dem letzten Zug, damit die App ihn nachspielen kann. */
@Serializable
data class CardsBefore(val top: Int, val color: Int, val counts: List<Int>)

/** Ergebnis einer Runde. */
@Serializable
data class CardsRound(val round: Int, val winner: Int, val points: Int, val hands: List<List<Int>>, val top: Int)

@Serializable
data class CardsState(
    val seed: Int,
    val hands: List<List<Int>>,
    /** Nachziehstapel, oberste Karte zuletzt. */
    val deck: List<Int>,
    /** Abgelegte Karten, oberste zuletzt. */
    val pile: List<Int>,
    /** Farbe, die gerade gilt (nach einem Farbwunsch nicht die der obersten Karte). */
    val color: Int,
    /** 1 = im Uhrzeigersinn, -1 = andersherum. */
    val dir: Int = 1,
    /** Stufe „Schwer“: so viele Karten muss die Person am Zug ziehen, wenn sie nicht selbst „Zwei ziehen“ legt. */
    val pending: Int = 0,
    /** Gerade gezogene Karte, die noch gelegt werden darf; -1 = keine. */
    val drew: Int = -1,
    /** Wie oft der Ablagestapel schon neu gemischt wurde. */
    val mixes: Int = 0,
    /** Gewonnene Runden je Person. */
    val wins: List<Int>,
    val log: List<CardStep> = emptyList(),
    val before: CardsBefore? = null,
    val last: CardsRound? = null,
) {
    val top: Int get() = pile.last()
}

object Cards {
    const val MIN_PLAYERS = 2
    const val MAX_PLAYERS = 6
    const val COUNT = 110
    const val SKIP = 10
    const val REVERSE = 11
    const val DRAW2 = 12
    const val WISH = 13
    val COLORS = listOf("Rot", "Blau", "Grün", "Gelb")

    fun isWish(card: Int) = card >= 104
    /** Farbe 0–3 oder -1 beim Farbwunsch. */
    fun color(card: Int) = if (isWish(card)) -1 else card / 26
    /** 0–9 = Zahl 1–10, danach [SKIP], [REVERSE], [DRAW2], [WISH]. */
    fun type(card: Int) = if (isWish(card)) WISH else card % 26 / 2
    fun value(card: Int) = when (val t = type(card)) { in 0..9 -> t + 1; WISH -> 40; else -> 20 }
    fun name(card: Int, wish: Int = -1): String = when (val t = type(card)) {
        WISH -> "Farbwunsch" + (COLORS.getOrNull(wish)?.let { " ($it)" } ?: "")
        else -> COLORS[color(card)] + " " + when (t) { SKIP -> "Aussetzen"; REVERSE -> "Richtungswechsel"; DRAW2 -> "Zwei ziehen"; else -> "${t + 1}" }
    }
    fun handSize(level: GameLevel) = if (level == GameLevel.EASY) 5 else 7
    fun sorted(hand: List<Int>) = hand.sortedWith(compareBy({ if (isWish(it)) 9 else color(it) }, { type(it) }, { it }))

    fun deal(players: Int, level: GameLevel, seed: Int): CardsState {
        val all = (0 until COUNT).shuffled(Random(seed)); val n = handSize(level)
        val hands = List(players) { p -> all.subList(p * n, (p + 1) * n).toList() }
        val rest = all.drop(players * n)
        val first = rest.last { type(it) < 10 }
        return CardsState(seed, hands, rest - first, listOf(first), color(first), wins = List(players) { 0 })
    }

    fun fits(s: CardsState, card: Int): Boolean {
        if (s.drew >= 0 && card != s.drew) return false
        if (s.pending > 0) return type(card) == DRAW2
        return isWish(card) || color(card) == s.color || (!isWish(s.top) && type(card) == type(s.top))
    }

    private fun take(s: CardsState, who: Int, n: Int): CardsState {
        var deck = s.deck; var pile = s.pile; var mixes = s.mixes; val got = mutableListOf<Int>()
        repeat(n) {
            if (deck.isEmpty() && pile.size > 1) { mixes++; deck = pile.dropLast(1).shuffled(Random(s.seed + 7919 * mixes)); pile = listOf(pile.last()) }
            if (deck.isNotEmpty()) { got += deck.last(); deck = deck.dropLast(1) }
        }
        return s.copy(deck = deck, pile = pile, mixes = mixes, hands = s.hands.mapIndexed { i, h -> if (i == who) h + got else h })
    }

    fun winner(s: CardsState): Int? = s.hands.indexOfFirst { it.isEmpty() }.takeIf { it >= 0 }

    /** Schritt ausführen: neuer Stand und wer danach dran ist. */
    fun step(s: CardsState, turn: Int, a: CardStep, level: GameLevel): Pair<CardsState, Int>? {
        if (a.by != turn || winner(s) != null) return null
        val n = s.hands.size
        fun after(k: Int, dir: Int = s.dir) = Math.floorMod(turn + k * dir, n)
        if (a.card < 0) {
            if (a.keep) return if (s.drew < 0) null else s.copy(drew = -1) to after(1)
            if (s.drew >= 0) return null
            if (s.pending > 0) return take(s, turn, s.pending).copy(pending = 0) to after(1)
            val t = take(s, turn, 1)
            val card = t.hands[turn].last().takeIf { t.hands[turn].size > s.hands[turn].size }
            return if (card != null && fits(t, card)) t.copy(drew = card) to turn else t to after(1)
        }
        if (a.card !in s.hands[turn] || !fits(s, a.card)) return null
        if (isWish(a.card) != (a.wish in 0..3)) return null
        val type = type(a.card)
        val base = s.copy(hands = s.hands.mapIndexed { i, h -> if (i == turn) h - a.card else h }, pile = s.pile + a.card,
            color = if (isWish(a.card)) a.wish else color(a.card), drew = -1)
        if (winner(base) != null) return base.copy(pending = 0) to turn
        return when (type) {
            SKIP -> base to after(2)
            // Zu zweit wirkt der Richtungswechsel wie Aussetzen
            REVERSE -> if (n == 2) base to turn else base.copy(dir = -s.dir) to after(1, -s.dir)
            DRAW2 -> if (level == GameLevel.HARD) base.copy(pending = s.pending + 2) to after(1) else take(base, after(1), 2) to after(2)
            else -> base to after(1)
        }
    }

    /** Eigener Schritt und – falls dann der Computer dran ist – dessen Züge. Ist eine Runde vorbei, werden neue Karten verteilt. */
    fun play(g: GameData, steps: List<CardStep>, names: (String) -> String = { it }): GameData? {
        val s0 = g.cards ?: return null
        if (g.finished || steps.isEmpty() || steps.size > 200) return null
        val cpu = Board.cpuIndex(g)
        var s = s0; var turn = g.turn
        steps.forEachIndexed { i, a ->
            if (i > 0 && a.by != cpu) return null
            val (ns, nt) = step(s, turn, a, g.level) ?: return null
            s = ns; turn = nt
        }
        val before = CardsBefore(s0.top, s0.color, s0.hands.map { it.size })
        val base = g.copy(moves = g.moves + 1, lastBy = g.current, lastMove = describe(g, steps, names))
        val w = winner(s)
        if (w == null) return if (turn == cpu) null else base.copy(cards = s.copy(log = steps, before = before), turn = turn)
        val points = s.hands.sumOf { h -> h.sumOf(::value) }
        val wins = s.wins.mapIndexed { i, x -> if (i == w) x + 1 else x }
        val last = CardsRound(g.round, w, points, s.hands, s.top)
        val scored = Games.addScore(base, g.players[w], points).copy(lastMove = "${names(g.players[w])} gewinnt Runde ${g.round} (+$points)")
        if (g.round >= g.rounds) return scored.copy(finished = true, cards = s.copy(log = steps, before = before, wins = wins, last = last))
        // Reihum beginnt eine andere Person (nie der Computer)
        val humans = g.players.indices.filter { it != cpu }
        return scored.copy(round = g.round + 1, turn = humans[g.round % humans.size], cards = deal(g.players.size, g.level, s.seed * 31 + g.round).copy(wins = wins, last = last, log = steps))
    }

    /** Eigener Schritt samt Antwort des Computers. */
    fun act(g: GameData, a: CardStep, r: Random = Random.Default, names: (String) -> String = { it }): GameData? {
        val s = g.cards ?: return null; val cpu = Board.cpuIndex(g)
        val steps = mutableListOf(a)
        var (cur, turn) = step(s, g.turn, a, g.level) ?: return null
        while (cpu >= 0 && turn == cpu && winner(cur) == null) {
            val b = choose(cur, cpu, g.level, r)
            val (n, t) = step(cur, turn, b, g.level) ?: return null
            steps += b; cur = n; turn = t
        }
        return play(g, steps, names)
    }

    /** Welche Farbe hat man am häufigsten? */
    fun bestColor(hand: List<Int>, r: Random = Random.Default): Int = (0..3).shuffled(r).maxBy { c -> hand.count { color(it) == c } }

    private fun choose(s: CardsState, cpu: Int, level: GameLevel, r: Random): CardStep {
        val hand = s.hands[cpu]; val can = hand.filter { fits(s, it) }
        if (can.isEmpty()) return CardStep(cpu)
        val next = Math.floorMod(cpu + s.dir, s.hands.size)
        val card = if (level == GameLevel.EASY && r.nextInt(100) < 60) can.random(r) else can.maxBy { c ->
            val special = type(c) in SKIP..DRAW2
            (if (isWish(c)) -60 else 0) + (if (isWish(c) && hand.size <= 2) 90 else 0) + value(c) +
                (if (special) (if (s.hands[next].size <= 2) 60 else if (level == GameLevel.HARD) 6 else -8) else 0) +
                hand.count { it != c && color(it) == color(c) && !isWish(it) } * 4
        }
        return CardStep(cpu, card, if (isWish(card)) bestColor(hand - card, r) else -1)
    }

    private fun describe(g: GameData, steps: List<CardStep>, names: (String) -> String): String {
        var s = g.cards!!; var turn = g.turn; val out = mutableListOf<Pair<Int, String>>()
        for (a in steps) {
            val (n, t) = step(s, turn, a, g.level) ?: break
            val got = n.hands[a.by].size - s.hands[a.by].size
            if (!a.keep) out += a.by to if (a.card >= 0) "legt ${name(a.card, a.wish)}" else if (got == 1) "zieht eine Karte" else if (got > 1) "zieht $got Karten" else "setzt aus"
            s = n; turn = t
        }
        if (out.isEmpty()) return "${names(g.current ?: "")} behält die Karte"
        return out.takeLast(3).joinToString(" · ") { (by, t) -> "${names(g.players[by])} $t" }
    }

    /** Alle Runden gespielt (nicht vorzeitig beendet)? */
    fun over(g: GameData) = g.cards?.last?.round == g.rounds

    private fun skipState(s: CardsState) = s.copy(drew = -1, pending = 0, log = emptyList(), before = null)
    private fun nextHuman(g: GameData) = (1..g.players.size).map { Math.floorMod(g.turn + it * (g.cards?.dir ?: 1), g.players.size) }.first { g.players[it] != Board.CPU }
    /** Lange nicht gespielt: weiter zur nächsten Person (der Computer setzt dabei aus). */
    fun skip(g: GameData): GameData? = nextHuman(g).let { t -> if (t == g.turn) null else g.copy(cards = skipState(g.cards!!), turn = t) }

    fun check(old: GameData, new: GameData, caller: String, admin: Boolean): String? {
        val o = old.cards ?: return "bad_cards"; val n = new.cards ?: return "bad_cards"
        if (new.players != old.players) return "bad_players"
        if (admin && n == skipState(o) && new.scores == old.scores && new.round == old.round && !new.finished && new.turn == nextHuman(old) && new.turn != old.turn && caller != old.current) return null
        if (o == n) {
            if (new.scores != old.scores || new.turn != old.turn || new.round != old.round) return "bad_cards"
            return if (new.finished && !old.finished && !admin) "not_admin" else null
        }
        if (caller != old.current) return "not_your_turn"
        val e = play(old, n.log) ?: return "bad_cards"
        return if (e.cards != n || e.scores != new.scores || e.turn != new.turn || e.finished != new.finished || e.round != new.round) "bad_cards" else null
    }

    fun validStart(g: GameData) = g.players.size in MIN_PLAYERS..MAX_PLAYERS && g.players[0] != Board.CPU && g.turn == 0 && g.round == 1 && g.rounds in 1..20 &&
        g.cards.let { it != null && it == deal(g.players.size, g.level, it.seed) }
}
