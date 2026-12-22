package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import kotlin.random.Random

// ============================================================================
// 0.19.0: Würfelglück – Würfelspiel mit fünf Würfeln und 13 Feldern (klassische Regeln).
// Reihum: bis zu dreimal würfeln, dazwischen Würfel festhalten, dann genau ein freies Feld eintragen.
// Jeder Wurf und jedes Eintragen ist ein Zug (moves + 1); der Server prüft beides (Dice.check).
// ============================================================================

@Serializable
enum class DiceField(val label: String, val upper: Boolean = false, val hint: String = "") {
    ONES("Einser", true, "Summe der Einsen"),
    TWOS("Zweier", true, "Summe der Zweien"),
    THREES("Dreier", true, "Summe der Dreien"),
    FOURS("Vierer", true, "Summe der Vieren"),
    FIVES("Fünfer", true, "Summe der Fünfen"),
    SIXES("Sechser", true, "Summe der Sechsen"),
    THREE_KIND("Dreierpasch", hint = "3 gleiche: Summe aller Würfel"),
    FOUR_KIND("Viererpasch", hint = "4 gleiche: Summe aller Würfel"),
    FULL_HOUSE("Full House", hint = "3 + 2 gleiche: 25 Punkte"),
    SMALL_STRAIGHT("Kleine Straße", hint = "4 in Folge: 30 Punkte"),
    LARGE_STRAIGHT("Große Straße", hint = "5 in Folge: 40 Punkte"),
    FIVE_KIND("Fünferpasch", hint = "5 gleiche: 50 Punkte"),
    CHANCE("Chance", hint = "Summe aller Würfel"),
}

@Serializable
data class DiceState(
    /** Fünf Würfel (1–6); 0 = in diesem Zug noch nicht gewürfelt. */
    val dice: List<Int> = List(5) { 0 },
    val held: List<Boolean> = List(5) { false },
    /** Würfe im aktuellen Zug (0–3). */
    val rolls: Int = 0,
    /** Eingetragene Felder je Spieler (Name des Feldes → Punkte). */
    val sheets: Map<String, Map<String, Int>> = emptyMap(),
    val history: List<String> = emptyList(),
)

object Dice {
    const val MAX_ROLLS = 3
    const val UPPER_BONUS_AT = 63
    const val UPPER_BONUS = 35
    val FIELDS = DiceField.entries.size

    fun create(players: List<String>) = DiceState(sheets = players.associateWith { emptyMap() })

    /** Punkte, die [dice] im Feld [f] bringen würden. */
    fun score(f: DiceField, dice: List<Int>): Int {
        if (dice.size != 5 || dice.any { it !in 1..6 }) return 0
        val counts = (1..6).map { v -> dice.count { it == v } }
        val sum = dice.sum()
        val distinct = dice.toSet()
        fun run(len: Int) = (1..(7 - len)).any { start -> (start until start + len).all { it in distinct } }
        return when (f) {
            DiceField.ONES -> counts[0] * 1
            DiceField.TWOS -> counts[1] * 2
            DiceField.THREES -> counts[2] * 3
            DiceField.FOURS -> counts[3] * 4
            DiceField.FIVES -> counts[4] * 5
            DiceField.SIXES -> counts[5] * 6
            DiceField.THREE_KIND -> if (counts.any { it >= 3 }) sum else 0
            DiceField.FOUR_KIND -> if (counts.any { it >= 4 }) sum else 0
            DiceField.FULL_HOUSE -> if (counts.contains(3) && counts.contains(2)) 25 else 0
            DiceField.SMALL_STRAIGHT -> if (run(4)) 30 else 0
            DiceField.LARGE_STRAIGHT -> if (run(5)) 40 else 0
            DiceField.FIVE_KIND -> if (counts.contains(5)) 50 else 0
            DiceField.CHANCE -> sum
        }
    }

    fun upper(sheet: Map<String, Int>) = DiceField.entries.filter { it.upper }.sumOf { sheet[it.name] ?: 0 }
    fun bonus(sheet: Map<String, Int>) = if (upper(sheet) >= UPPER_BONUS_AT) UPPER_BONUS else 0
    fun total(sheet: Map<String, Int>) = sheet.values.sum() + bonus(sheet)

    /** Würfeln: alle nicht festgehaltenen Würfel neu. */
    fun roll(g: GameData, member: String, random: Random = Random.Default): GameData? {
        val st = g.dice ?: return null
        if (g.finished || g.current != member || st.rolls >= MAX_ROLLS) return null
        val first = st.rolls == 0
        val dice = st.dice.mapIndexed { i, v -> if (!first && st.held[i]) v else random.nextInt(1, 7) }
        return g.copy(
            dice = st.copy(dice = dice, held = if (first) List(5) { false } else st.held, rolls = st.rolls + 1),
            moves = g.moves + 1, lastBy = member, lastMove = null,
        )
    }

    /** Würfel festhalten oder loslassen (kein Zug – wird mit dem nächsten Wurf gespeichert). */
    fun toggleHold(st: DiceState, i: Int): DiceState =
        if (st.rolls == 0 || st.rolls >= MAX_ROLLS || i !in 0..4) st else st.copy(held = st.held.mapIndexed { j, h -> if (j == i) !h else h })

    /** Feld eintragen und den Zug beenden. */
    fun take(g: GameData, member: String, f: DiceField, memberName: String): GameData? {
        val st = g.dice ?: return null
        if (g.finished || g.current != member || st.rolls == 0) return null
        val sheet = st.sheets[member].orEmpty()
        if (f.name in sheet) return null
        val pts = score(f, st.dice)
        val newSheet = sheet + (f.name to pts)
        val sheets = st.sheets + (member to newSheet)
        val line = "$memberName: ${f.label} – $pts ${if (pts == 1) "Punkt" else "Punkte"}" +
            if (bonus(newSheet) > 0 && bonus(sheet) == 0) " · Bonus +$UPPER_BONUS!" else ""
        val done = g.players.all { p -> (sheets[p]?.size ?: 0) >= FIELDS }
        val base = g.copy(
            dice = st.copy(dice = List(5) { 0 }, held = List(5) { false }, rolls = 0, sheets = sheets, history = (listOf(line) + st.history).take(12)),
            scores = g.players.associateWith { total(sheets[it].orEmpty()) },
            moves = g.moves + 1, lastBy = member, lastMove = line,
        )
        if (done) return base.copy(finished = true, round = FIELDS)
        return Games.advance(base).let { if (it.round > FIELDS) it.copy(round = FIELDS) else it }
    }

    /** Server: erlaubter Zug? (Wurf oder Eintragen; Admins dürfen überspringen/beenden.) */
    fun check(old: GameData, new: GameData, caller: String, admin: Boolean): String? {
        val o = old.dice ?: return "bad_dice"
        val n = new.dice ?: return "bad_dice"
        if (n.dice.size != 5 || n.held.size != 5 || n.dice.any { it !in 0..6 }) return "bad_dice"
        // Überspringen/Beenden durch Admins: Eintragungen bleiben unverändert
        if (admin && caller != old.current) return if (n.sheets == o.sheets) null else "bad_dice"
        if (n.rolls == o.rolls + 1 && n.rolls <= MAX_ROLLS && n.sheets == o.sheets) {
            if (n.dice.any { it == 0 }) return "bad_dice"
            if (o.rolls > 0) for (i in 0..4) if (n.held[i] && n.dice[i] != o.dice[i]) return "bad_dice"
            if (new.turn != old.turn || new.scores != old.scores) return "bad_dice"
            return null
        }
        if (n.rolls == 0 && o.rolls > 0) {
            // Eintragen: genau ein neues Feld beim aktuellen Spieler, Punkte passend zu den alten Würfeln
            val before = o.sheets[caller].orEmpty()
            val after = n.sheets[caller].orEmpty()
            val added = after.keys - before.keys
            if (added.size != 1 || after.size != before.size + 1 || before.any { (k, v) -> after[k] != v }) return "bad_dice"
            val f = runCatching { DiceField.valueOf(added.first()) }.getOrNull() ?: return "bad_dice"
            if (after[f.name] != score(f, o.dice)) return "bad_dice"
            if (n.sheets.filterKeys { it != caller } != o.sheets.filterKeys { it != caller }) return "bad_dice"
            return null
        }
        return "bad_dice"
    }
}
