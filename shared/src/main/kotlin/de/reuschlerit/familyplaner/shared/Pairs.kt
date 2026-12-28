package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import kotlin.random.Random

// ============================================================================
// 0.25.0: Familien-Paare. Karten aufdecken und gleiche Paare finden – mit Standardmotiven oder Fotos aus der Galerie.
// Ein Zug sind immer zwei Karten; wer ein Paar findet, ist noch einmal dran.
// ============================================================================

/** Ein Zug: wer welche zwei Karten aufgedeckt hat. [move] = Zugzähler, damit die App Verpasstes nachspielen kann. */
@Serializable
data class PairsTurn(val by: String, val a: Int, val b: Int, val move: Int)

@Serializable
data class PairsState(
    /** Je Karte der Index in [motifs]; jedes Motiv kommt genau zweimal vor. */
    val cards: List<Int>,
    /** Emojis oder (bei [gallery]) Bild-IDs. */
    val motifs: List<String>,
    val gallery: Boolean = false,
    /** Je Karte: Index der Person, die sie gewonnen hat; -1 = liegt noch. */
    val owner: List<Int>,
    /** Paare hintereinander der Person am Zug. */
    val streak: Int = 0,
    /** Diese Mitspielenden bekommen nach einem Fehlversuch einen zweiten Versuch. */
    val helped: List<String> = emptyList(),
    val retry: Boolean = false,
    /** Serienpaare je Person (gibt zusätzliche XP). */
    val combos: Map<String, Int> = emptyMap(),
    val log: List<PairsTurn> = emptyList(),
) {
    val left: Int get() = owner.count { it < 0 } / 2
}

/** Auswahl beim Start: Motive (Emojis oder Bild-IDs) und wer einen zweiten Versuch bekommt. */
data class PairsSetup(val motifs: List<String>, val gallery: Boolean = false, val helped: List<String> = emptyList())

object Pairs {
    const val MAX_PLAYERS = 6
    private const val LOG = 24

    /** Standardmotive (nur Emojis, die auch ältere Geräte darstellen). */
    val THEMES: Map<String, List<String>> = linkedMapOf(
        "Tiere" to "🐶 🐱 🐭 🐰 🦊 🐻 🐼 🐯 🦁 🐮 🐷 🐸 🐵 🐔 🐧 🦉 🐢 🐙 🐬 🦋".split(' '),
        "Essen" to "🍎 🍌 🍓 🍇 🍉 🍒 🍍 🥕 🌽 🍕 🍔 🍟 🍦 🍩 🍪 🎂 🍫 🧀 🥚 🥨".split(' '),
        "Fahrzeuge" to "🚗 🚌 🚓 🚑 🚒 🚜 🚲 🏍️ 🚂 🚁 🚀 ⛵ 🚢 🚚 🚕 🛴 🚠 🛸".split(' '),
        "Natur" to "🌞 🌙 ⭐ 🌈 ⛄ 🌻 🌹 🌵 🌴 🍀 🍁 🍄 🌊 🔥 ⚡ 🌍 ☔ 🌷".split(' '),
        "Dinge" to "⚽ 🏀 🎈 🎁 🎸 🥁 🎨 🔑 ⏰ 📚 💡 🧦 👑 🎩 ☂️ 🎺 ✂️ 🔔".split(' '),
    )
    const val MIXED = "Gemischt"

    fun pairs(level: GameLevel) = when (level) { GameLevel.EASY -> 6; GameLevel.MEDIUM -> 10; GameLevel.HARD -> 15 }

    fun motifs(theme: String, level: GameLevel, r: Random = Random.Default): List<String> =
        (THEMES[theme] ?: THEMES.values.flatten()).shuffled(r).take(pairs(level))

    fun create(level: GameLevel, players: List<String>, setup: PairsSetup?, seed: Int): PairsState {
        val r = Random(seed)
        val m = setup?.motifs?.distinct()?.take(pairs(level))?.takeIf { it.size == pairs(level) } ?: motifs(MIXED, level, r)
        val own = setup != null && m == setup.motifs.distinct().take(pairs(level))
        val cards = (m.indices + m.indices).shuffled(r)
        return PairsState(cards, m, own && setup!!.gallery, List(cards.size) { -1 }, helped = setup?.helped.orEmpty().filter { it in players })
    }

    /** Punkte für ein Paar: 10, dazu 5 je Paar, das direkt davor gefunden wurde (höchstens 20). */
    fun points(streakBefore: Int) = 10 + 5 * streakBefore.coerceIn(0, 4)

    /** Die Person am Zug deckt [a] und danach [b] auf. */
    fun turn(g: GameData, member: String, a: Int, b: Int, memberName: String): GameData? {
        val s = g.pairs ?: return null
        if (g.finished || g.current != member || a == b || a !in s.cards.indices || b !in s.cards.indices) return null
        if (s.owner[a] >= 0 || s.owner[b] >= 0) return null
        val base = g.copy(moves = g.moves + 1, lastBy = member)
        val log = (s.log + PairsTurn(member, a, b, base.moves)).takeLast(LOG)
        if (s.cards[a] == s.cards[b]) {
            val pts = points(s.streak)
            val owner = s.owner.mapIndexed { i, o -> if (i == a || i == b) g.turn else o }
            val out = Games.addScore(base, member, pts).copy(
                pairs = s.copy(owner = owner, streak = s.streak + 1, retry = false, log = log,
                    combos = if (s.streak > 0) s.combos + (member to (s.combos[member] ?: 0) + 1) else s.combos),
                lastMove = "$memberName findet ein Paar (+$pts)" + if (s.streak > 0) " – ${s.streak + 1} hintereinander!" else "",
            )
            return if (owner.all { it >= 0 }) out.copy(finished = true) else out
        }
        // Kein Paar: Jüngere dürfen auf Wunsch einmal nachlegen
        if (member in s.helped && !s.retry) return base.copy(pairs = s.copy(streak = 0, retry = true, log = log), lastMove = "$memberName hat noch einen Versuch")
        return base.copy(pairs = s.copy(streak = 0, retry = false, log = log), turn = (g.turn + 1) % g.players.size, lastMove = "$memberName: kein Paar")
    }

    /** Überspringen durch Admins. */
    fun skip(g: GameData): GameData = g.copy(turn = (g.turn + 1) % g.players.size, pairs = g.pairs?.copy(streak = 0, retry = false))

    fun found(g: GameData, member: String): Int = g.players.indexOf(member).let { i -> g.pairs?.owner?.count { it == i && i >= 0 } ?: 0 } / 2

    /** Alle Paare gefunden (nicht vorzeitig beendet)? */
    fun complete(g: GameData) = g.pairs?.owner?.all { it >= 0 } == true

    fun check(old: GameData, new: GameData, caller: String, admin: Boolean): String? {
        val o = old.pairs ?: return "bad_pairs"
        val n = new.pairs ?: return "bad_pairs"
        if (new.players != old.players) return "bad_players"
        if (n.log == o.log) {
            if (!admin || n.copy(streak = o.streak, retry = o.retry) != o || new.scores != old.scores) return "bad_pairs"
            return null
        }
        val t = n.log.lastOrNull() ?: return "bad_pairs"
        val e = turn(old, caller, t.a, t.b, "") ?: return "bad_pairs"
        if (e.pairs != n || e.scores != new.scores || e.turn != new.turn || e.finished != new.finished || e.round != new.round) return "bad_pairs"
        return null
    }

    fun validStart(g: GameData): Boolean {
        val s = g.pairs ?: return false
        val n = pairs(g.level)
        if (s.motifs.size != n || s.motifs.distinct().size != n || s.cards.sorted() != (0 until n).flatMap { listOf(it, it) }) return false
        val known = if (s.gallery) s.motifs.all { it.matches(Regex("[0-9a-f-]{36}")) } else THEMES.values.flatten().toSet().containsAll(s.motifs)
        return known && s == PairsState(s.cards, s.motifs, s.gallery, List(2 * n) { -1 }, helped = s.helped) && g.players.containsAll(s.helped)
    }
}
