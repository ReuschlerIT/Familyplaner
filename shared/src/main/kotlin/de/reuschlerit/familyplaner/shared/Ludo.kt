package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import kotlin.random.Random

// ============================================================================
// 0.26.0: „Raus mit dir!“ – Laufspiel mit Würfel: Figuren einmal ums Feld ins eigene Ziel bringen und andere rauswerfen.
// Felder einer Figur: -1 = Haus, 0–39 = Weg ab dem eigenen Startfeld, ab 40 = Ziel.
// ============================================================================

/** Ein Schritt: würfeln ([token] = -1) oder mit der gewürfelten Zahl ziehen. */
@Serializable
data class LudoStep(val by: Int, val die: Int, val token: Int = -1)

@Serializable
data class LudoState(
    /** Farbe je Person (0–3, im Uhrzeigersinn). */
    val seats: List<Int>,
    val tokens: List<List<Int>>,
    /** Gewürfelte Zahl, mit der noch gezogen werden muss; 0 = würfeln. */
    val die: Int = 0,
    val tries: Int = 0,
    /** Rauswürfe je Person. */
    val kicks: List<Int>,
    /** Schritte des letzten Zugs (auch die des Computers), zum Nachspielen. */
    val log: List<LudoStep> = emptyList(),
    /** 0.27.0: selbst gewählte Farbe je Person (Index in [Ludo.COLORS]); leer = Farbe des Platzes. */
    val colors: List<Int> = emptyList(),
) {
    fun color(by: Int) = colors.getOrNull(by) ?: seats[by]
}

object Ludo {
    const val TRACK = 40
    const val MAX_PLAYERS = 4
    fun count(level: GameLevel) = if (level == GameLevel.EASY) 2 else 4

    /** 0.27.0: Farben zur Auswahl; die ersten vier gehören ohne Auswahl zu den Plätzen. */
    val COLORS = listOf("Rot", "Blau", "Gelb", "Grün", "Lila", "Orange", "Schwarz")

    /** Plätze reihum; zu zweit sitzt man sich gegenüber. */
    fun seats(players: Int) = if (players == 2) listOf(0, 2) else List(players) { it }
    fun validColors(c: List<Int>, players: Int) = c.isEmpty() || (c.size == players && c.distinct().size == c.size && c.all { it in COLORS.indices })

    /** 0.27.0: Farbe wechseln – nur die eigene, nur eine freie, und nur solange alle eigenen Figuren im Haus stehen. */
    fun recolor(g: GameData, member: String, color: Int, names: (String) -> String = { it }): GameData? {
        val s = g.ludo ?: return null; val by = g.players.indexOf(member)
        if (g.finished || by < 0 || color !in COLORS.indices || s.tokens[by].any { it >= 0 } || s.tokens.indices.any { s.color(it) == color }) return null
        return g.copy(ludo = s.copy(colors = s.tokens.indices.map { if (it == by) color else s.color(it) }, log = emptyList()), moves = g.moves + 1, lastBy = member, lastMove = "${names(member)} spielt jetzt mit ${COLORS[color]}")
    }
    /** Ist [new] genau ein Farbwechsel von [caller]? Geht auch, wenn andere am Zug sind. */
    fun isRecolor(old: GameData, new: GameData, caller: String): Boolean {
        val c = new.ludo?.colors?.getOrNull(old.players.indexOf(caller)) ?: return false
        return recolor(old, caller, c)?.copy(lastBy = new.lastBy, lastMove = new.lastMove) == new
    }

    fun create(level: GameLevel, players: Int, colors: List<Int>? = null): LudoState = LudoState(
        seats = seats(players), colors = colors?.takeIf { it != seats(players) && validColors(it, players) }.orEmpty(),
        tokens = List(players) { List(count(level)) { -1 } }, kicks = List(players) { 0 })

    /** Feld auf dem gemeinsamen Weg (0–39) oder null. */
    fun field(s: LudoState, by: Int, pos: Int): Int? = if (pos in 0 until TRACK) (s.seats[by] * 10 + pos) % TRACK else null

    private fun target(s: LudoState, by: Int, token: Int, die: Int): Int? {
        val own = s.tokens[by]; val p = own[token]
        val t = if (p < 0) (if (die == 6) 0 else return null) else p + die
        if (t >= TRACK + own.size || t in own) return null
        // Im Ziel wird nicht übersprungen
        if (t >= TRACK && own.any { it in maxOf(TRACK, p + 1) until t }) return null
        return t
    }

    private fun victim(s: LudoState, by: Int, pos: Int): Pair<Int, Int>? {
        val f = field(s, by, pos) ?: return null
        for (o in s.tokens.indices) if (o != by) s.tokens[o].forEachIndexed { i, p -> if (field(s, o, p) == f) return o to i }
        return null
    }

    /** Mit welchen Figuren darf gezogen werden? */
    fun options(s: LudoState, by: Int, die: Int, level: GameLevel): List<Int> {
        val own = s.tokens[by]
        val can = own.indices.filter { target(s, by, it, die) != null }
        // Bei einer 6 muss eine Figur aus dem Haus, danach muss das Startfeld wieder frei werden
        if (die == 6) can.filter { own[it] < 0 }.ifEmpty { null }?.let { return it }
        if (own.any { it < 0 }) can.filter { own[it] == 0 }.ifEmpty { null }?.let { return it }
        if (level == GameLevel.HARD) can.filter { victim(s, by, target(s, by, it, die)!!) != null }.ifEmpty { null }?.let { return it }
        return can
    }

    /** Drei Versuche, wenn ohne eine 6 gar nichts geht. */
    private fun maxTries(s: LudoState, by: Int) = if (s.tokens[by].any { it < 0 } && s.tokens[by].indices.all { i -> (1..5).all { target(s, by, i, it) == null } }) 3 else 1

    fun home(s: LudoState, by: Int) = s.tokens[by].count { it >= TRACK }
    fun winner(s: LudoState): Int? = s.tokens.indices.firstOrNull { home(s, it) == s.tokens[it].size }

    /** Schritt ausführen: neuer Stand und wer danach dran ist. */
    fun step(s: LudoState, turn: Int, a: LudoStep, level: GameLevel): Pair<LudoState, Int>? {
        if (a.by != turn || a.die !in 1..6 || winner(s) != null) return null
        val next = (turn + 1) % s.tokens.size
        if (a.token < 0) {
            if (s.die != 0) return null
            if (options(s, turn, a.die, level).isNotEmpty()) return s.copy(die = a.die) to turn
            return if (a.die == 6) s.copy(tries = 0) to turn
                else if (s.tries + 1 < maxTries(s, turn)) s.copy(tries = s.tries + 1) to turn
                else s.copy(tries = 0) to next
        }
        if (s.die != a.die || a.token !in options(s, turn, a.die, level)) return null
        val t = target(s, turn, a.token, a.die)!!
        val v = victim(s, turn, t)
        val tokens = s.tokens.mapIndexed { p, l -> l.mapIndexed { i, x -> if (p == turn && i == a.token) t else if (v == p to i) -1 else x } }
        val ns = s.copy(tokens = tokens, die = 0, tries = 0, kicks = s.kicks.mapIndexed { i, k -> if (i == turn && v != null) k + 1 else k })
        return ns to if (a.die == 6 || winner(ns) != null) turn else next
    }

    /** Eigener Schritt und – falls dann der Computer dran ist – dessen ganzer Zug. */
    fun play(g: GameData, steps: List<LudoStep>, names: (String) -> String = { it }): GameData? {
        val s0 = g.ludo ?: return null
        if (g.finished || steps.isEmpty() || steps.size > 200) return null
        val cpu = Board.cpuIndex(g)
        var s = s0; var turn = g.turn
        steps.forEachIndexed { i, a ->
            if (i > 0 && a.by != cpu) return null
            val (ns, nt) = step(s, turn, a, g.level) ?: return null
            s = ns; turn = nt
        }
        val win = winner(s)
        if (win == null && turn == cpu) return null
        val out = s.copy(log = steps)
        return g.copy(ludo = out, turn = turn, finished = win != null, moves = g.moves + 1, lastBy = g.current,
            scores = g.players.indices.associate { g.players[it] to 10 * home(s, it) + if (win == it) 20 else 0 }, lastMove = describe(s0, g, steps, names))
    }

    /** Eigener Schritt samt Antwort des Computers. */
    fun act(g: GameData, a: LudoStep, r: Random = Random.Default, names: (String) -> String = { it }): GameData? {
        val s = g.ludo ?: return null; val cpu = Board.cpuIndex(g)
        val steps = mutableListOf(a)
        var (cur, turn) = step(s, g.turn, a, g.level) ?: return null
        while (cpu >= 0 && turn == cpu && winner(cur) == null) {
            val b = if (cur.die == 0) LudoStep(cpu, r.nextInt(1, 7)) else LudoStep(cpu, cur.die, choose(cur, cpu, g.level, r))
            val (n, t) = step(cur, turn, b, g.level) ?: return null
            steps += b; cur = n; turn = t
        }
        return play(g, steps, names)
    }

    private fun describe(s0: LudoState, g: GameData, steps: List<LudoStep>, names: (String) -> String): String {
        var s = s0; var turn = g.turn; val out = LinkedHashMap<Int, MutableList<String>>()
        for (a in steps) {
            val (ns, nt) = step(s, turn, a, g.level) ?: break
            val l = out.getOrPut(a.by) { mutableListOf() }
            if (a.token < 0) l += "würfelt ${a.die}" else {
                victim(s, a.by, target(s, a.by, a.token, a.die)!!)?.let { l += "wirft ${names(g.players[it.first])} raus" }
                if (home(ns, a.by) > home(s, a.by)) l += "bringt eine Figur ins Ziel"
            }
            s = ns; turn = nt
        }
        return out.entries.joinToString(" · ") { (by, l) -> "${names(g.players[by])} ${l.takeLast(3).joinToString(", ").ifEmpty { "zieht" }}" }
    }

    /** Figur des Computers: rauswerfen, ins Ziel, aus der Gefahr, sonst die vorderste. */
    private fun choose(s: LudoState, cpu: Int, level: GameLevel, r: Random): Int {
        val o = options(s, cpu, s.die, level)
        if (level == GameLevel.EASY && r.nextInt(100) < 60) return o.random(r)
        fun danger(pos: Int): Int { val f = field(s, cpu, pos) ?: return 0
            return s.tokens.indices.filter { it != cpu }.sumOf { p -> s.tokens[p].count { q -> field(s, p, q)?.let { (f - it + TRACK) % TRACK in 1..6 && q + (f - it + TRACK) % TRACK < TRACK } == true } } }
        return o.maxBy { i ->
            val p = s.tokens[cpu][i]; val t = target(s, cpu, i, s.die)!!
            val v = victim(s, cpu, t)
            (if (v != null) 100 + s.tokens[v.first][v.second] * 2 else 0) + (if (t >= TRACK && p < TRACK) 90 else 0) +
                (if (level == GameLevel.HARD) (danger(p) - danger(t)) * 25 else 0) + (if (p >= TRACK) -20 else p / 4)
        }
    }

    fun check(old: GameData, new: GameData, caller: String, admin: Boolean): String? {
        val o = old.ludo ?: return "bad_ludo"; val n = new.ludo ?: return "bad_ludo"
        if (new.players != old.players) return "bad_players"
        // Überspringen oder beenden
        if (admin && n == skipState(o) && new.scores == old.scores && new.round == old.round && !new.finished && new.turn == nextHuman(old) && new.turn != old.turn && caller != old.current) return null
        if (o == n) {
            if (new.scores != old.scores || new.turn != old.turn || new.round != old.round) return "bad_ludo"
            return if (new.finished && !old.finished && !admin) "not_admin" else null
        }
        if (caller != old.current) return "not_your_turn"
        val e = play(old, n.log) ?: return "bad_ludo"
        return if (e.ludo != n || e.scores != new.scores || e.turn != new.turn || e.finished != new.finished || e.round != new.round) "bad_ludo" else null
    }

    private fun skipState(s: LudoState) = s.copy(die = 0, tries = 0, log = emptyList())
    private fun nextHuman(g: GameData) = (1..g.players.size).map { (g.turn + it) % g.players.size }.first { g.players[it] != Board.CPU }
    /** Lange nicht gezogen: weiter zur nächsten Person (der Computer setzt dabei aus). */
    fun skip(g: GameData): GameData? = nextHuman(g).let { t -> if (t == g.turn) null else g.copy(ludo = skipState(g.ludo!!), turn = t) }

    fun validStart(g: GameData) = g.players.size in 2..MAX_PLAYERS && g.players[0] != Board.CPU && g.turn == 0 && g.ludo.let { it != null && validColors(it.colors, g.players.size) && it.copy(colors = emptyList()) == create(g.level, g.players.size) }
}
