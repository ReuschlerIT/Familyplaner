package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.random.Random

// ============================================================================
// 0.25.0: Schatzsuche auf See. Beide verstecken Schiffe und Schatztruhen und suchen abwechselnd beim anderen.
// Treffer oder Truhe = noch einmal. Truhen geben ein Fernrohr (deckt 3 × 3 Felder auf) oder eine Salve (Kreuz aus 5 Feldern).
// ============================================================================

@Serializable
enum class SeaTool(val label: String, val emoji: String) { SHOT("Suchen", "🎯"), SCOPE("Fernrohr", "🔭"), SALVO("Salve", "💥") }

/** Eine Aktion: [by] = Index der Person. */
@Serializable
data class SeaAction(val by: Int, val cell: Int, val tool: SeaTool = SeaTool.SHOT)

/** Das Meer einer Person. */
@Serializable
data class SeaField(
    val ships: List<List<Int>> = emptyList(),
    val chests: List<Int> = emptyList(),
    /** Felder, die die andere Person schon untersucht hat. */
    val shots: List<Int> = emptyList(),
    /** Mit dem Fernrohr gesehen, aber noch nicht untersucht. */
    val spotted: List<Int> = emptyList(),
    val ready: Boolean = false,
    /** Vorräte der Person, der dieses Meer gehört. */
    val scopes: Int = 0,
    val salvos: Int = 0,
) {
    val shipCells: Set<Int> get() = ships.flatten().toSet()
    fun sunk(ship: List<Int>) = shots.containsAll(ship)
    val allSunk: Boolean get() = ships.isNotEmpty() && ships.all { sunk(it) }
}

@Serializable
data class SeaState(
    val size: Int,
    val fields: List<SeaField>,
    /** Aktionen des letzten Zugs in Reihenfolge (auch die des Computers) – zum Nachspielen und Prüfen. */
    val log: List<SeaAction> = emptyList(),
) {
    val placing: Boolean get() = fields.any { !it.ready }
}

object Sea {
    const val WIN_POINTS = 10
    const val CHEST_POINTS = 2

    fun size(l: GameLevel) = when (l) { GameLevel.EASY -> 6; GameLevel.MEDIUM -> 8; GameLevel.HARD -> 10 }
    fun fleet(l: GameLevel) = when (l) { GameLevel.EASY -> listOf(3, 2, 2); GameLevel.MEDIUM -> listOf(4, 3, 3, 2); GameLevel.HARD -> listOf(5, 4, 3, 3, 2) }
    fun chests(l: GameLevel) = if (l == GameLevel.EASY) 2 else 3

    fun create(level: GameLevel, players: List<String>, seed: Int): SeaState =
        SeaState(size(level), players.map { if (it == Board.CPU) randomField(level, Random(seed)).copy(ready = true) else SeaField() })

    /** Nachbarfelder (auch schräg) und das Feld selbst. */
    fun around(size: Int, cell: Int): List<Int> {
        val x = cell % size; val y = cell / size
        return (-1..1).flatMap { dy -> (-1..1).mapNotNull { dx -> if (x + dx in 0 until size && y + dy in 0 until size) (y + dy) * size + x + dx else null } }
    }

    /** Kreuz aus fünf Feldern. */
    fun cross(size: Int, cell: Int) = around(size, cell).filter { abs(it % size - cell % size) + abs(it / size - cell / size) <= 1 }

    /** Schiff der Länge [len] ab [cell]; null, wenn es über den Rand ragt. */
    fun ship(size: Int, cell: Int, len: Int, vertical: Boolean): List<Int>? {
        val x = cell % size; val y = cell / size
        if (cell !in 0 until size * size || (if (vertical) y else x) + len > size) return null
        return List(len) { if (vertical) cell + it * size else cell + it }
    }

    fun randomField(level: GameLevel, r: Random = Random.Default): SeaField {
        val n = size(level)
        while (true) {
            val ships = mutableListOf<List<Int>>(); val blocked = mutableSetOf<Int>()
            for (len in fleet(level)) {
                val s = (0 until 200).firstNotNullOfOrNull { ship(n, r.nextInt(n * n), len, r.nextBoolean())?.takeIf { s -> s.none { it in blocked } } } ?: break
                ships += s; blocked += s.flatMap { around(n, it) }
            }
            if (ships.size != fleet(level).size) continue
            val free = (0 until n * n) - ships.flatten().toSet()
            return SeaField(ships, free.shuffled(r).take(chests(level)))
        }
    }

    /** Richtige Schiffe, gerade, im Feld, ohne Berührung; Truhen auf freiem Wasser. */
    fun validField(level: GameLevel, f: SeaField): Boolean {
        val n = size(level)
        if (f.ships.map { it.size } != fleet(level)) return false
        if (f.ships.any { s -> s != ship(n, s[0], s.size, false) && s != ship(n, s[0], s.size, true) }) return false
        for (i in f.ships.indices) { val halo = f.ships[i].flatMap { around(n, it) }.toSet(); for (j in i + 1 until f.ships.size) if (f.ships[j].any { it in halo }) return false }
        return f.chests.size == chests(level) && f.chests.distinct().size == f.chests.size && f.chests.all { it in 0 until n * n && it !in f.shipCells }
    }

    /** Eigenes Meer festlegen. Danach versteckt die andere Person, dann beginnt die erste. */
    fun place(g: GameData, member: String, f: SeaField, memberName: String): GameData? {
        val s = g.sea ?: return null
        if (g.finished || g.current != member || s.fields[g.turn].ready || !validField(g.level, f)) return null
        val fields = s.fields.mapIndexed { i, x -> if (i == g.turn) SeaField(f.ships, f.chests, ready = true) else x }
        return g.copy(sea = s.copy(fields = fields), turn = fields.indexOfFirst { !it.ready }.coerceAtLeast(0), moves = g.moves + 1, lastBy = member,
            lastMove = "$memberName hat Schiffe und Truhen versteckt")
    }

    private fun gain(chest: Int) = if (chest % 2 == 0) SeaTool.SCOPE else SeaTool.SALVO

    /** Wirkung einer Aktion. Liefert den neuen Stand und ob [SeaAction.by] noch einmal darf. */
    fun step(s: SeaState, a: SeaAction): Pair<SeaState, Boolean>? {
        val foe = 1 - a.by
        val f = s.fields.getOrNull(foe) ?: return null
        val me = s.fields[a.by]
        if (a.cell !in 0 until s.size * s.size || f.allSunk || me.allSunk) return null
        if (a.tool == SeaTool.SCOPE) {
            val fresh = around(s.size, a.cell).filter { it !in f.shots && it !in f.spotted }
            if (me.scopes < 1 || fresh.isEmpty()) return null
            return s.with(foe, f.copy(spotted = f.spotted + fresh)).with(a.by, me.copy(scopes = me.scopes - 1)) to true
        }
        val cells = (if (a.tool == SeaTool.SALVO) cross(s.size, a.cell) else listOf(a.cell)).filter { it !in f.shots }
        if (cells.isEmpty() || (a.tool == SeaTool.SALVO && me.salvos < 1)) return null
        val got = cells.mapNotNull { c -> f.chests.indexOf(c).takeIf { it >= 0 } }.map(::gain)
        val nf = f.copy(shots = f.shots + cells, spotted = f.spotted - cells.toSet())
        val nm = me.copy(scopes = me.scopes + got.count { it == SeaTool.SCOPE }, salvos = me.salvos + got.count { it == SeaTool.SALVO } - if (a.tool == SeaTool.SALVO) 1 else 0)
        return s.with(foe, nf).with(a.by, nm) to (got.isNotEmpty() || cells.any { it in f.shipCells })
    }

    private fun SeaState.with(i: Int, f: SeaField) = copy(fields = fields.mapIndexed { j, x -> if (i == j) f else x })

    fun hits(s: SeaState, by: Int) = s.fields[1 - by].let { f -> f.shots.count { it in f.shipCells } }
    fun chestsFound(s: SeaState, by: Int) = s.fields[1 - by].let { f -> f.chests.count { it in f.shots } }

    /** Index der Person, die alle Schiffe gefunden hat. */
    fun winner(g: GameData): Int? = g.sea?.fields?.let { f -> if (f.size != 2) null else if (f[1].allSunk) 0 else if (f[0].allSunk) 1 else null }

    /** Zug aus einer eigenen Aktion und – nach einem Fehlversuch – allen Aktionen des Computers. */
    fun play(g: GameData, actions: List<SeaAction>, names: (String) -> String = { it }): GameData? {
        val s0 = g.sea ?: return null
        if (g.finished || s0.placing || actions.isEmpty() || actions.size > 250) return null
        val cpu = Board.cpuIndex(g)
        var s = s0; var turn = g.turn
        actions.forEachIndexed { i, a ->
            if (a.by != turn || (i > 0 && a.by != cpu)) return null
            val (ns, again) = step(s, a) ?: return null
            s = ns
            if (!again) turn = 1 - turn
        }
        val over = s.fields.any { it.allSunk }
        // Der Computer spielt sofort zu Ende; danach ist immer der Mensch dran
        if (!over && turn == cpu) return null
        s = s.copy(log = actions)
        val scores = g.players.indices.associate { i ->
            g.players[i] to hits(s, i) + CHEST_POINTS * chestsFound(s, i) + if (s.fields[1 - i].allSunk) WIN_POINTS else 0 }
        return g.copy(sea = s, turn = if (over) g.turn else turn, scores = scores, finished = over, moves = g.moves + 1, lastBy = g.current, lastMove = describe(s0, actions, g, names))
    }

    private fun describe(before: SeaState, actions: List<SeaAction>, g: GameData, names: (String) -> String): String {
        var s = before
        return actions.mapNotNull { a ->
            val f = s.fields[1 - a.by]; val ns = step(s, a)!!.first; val nf = ns.fields[1 - a.by]; s = ns
            val fresh = nf.shots - f.shots.toSet()
            val what = when {
                a.tool == SeaTool.SCOPE -> "schaut durchs Fernrohr"
                nf.ships.any { nf.sunk(it) && !f.sunk(it) } -> "versenkt ein Schiff"
                fresh.any { it in f.shipCells } -> "trifft ein Schiff"
                fresh.any { it in f.chests } -> "findet eine Truhe"
                else -> "findet nur Wasser"
            }
            a.by to what
        }.let { l -> l.groupBy({ it.first }, { it.second }).map { (by, w) -> "${names(g.players[by])} ${w.distinct().joinToString(", ")}" } }.joinToString(" · ")
    }

    fun check(old: GameData, new: GameData, caller: String, admin: Boolean): String? {
        val o = old.sea ?: return "bad_sea"
        val n = new.sea ?: return "bad_sea"
        if (new.players != old.players) return "bad_players"
        if (o == n) {
            if (new.scores != old.scores || new.turn != old.turn || new.round != old.round) return "bad_sea"
            return if (new.finished && !old.finished && !admin) "not_admin" else null
        }
        if (caller != old.current) return "not_your_turn"
        val e = (if (o.placing) place(old, caller, n.fields.getOrNull(old.turn) ?: return "bad_sea", "") else play(old, n.log)) ?: return "bad_sea"
        if (e.sea != n || e.scores != new.scores || e.turn != new.turn || e.finished != new.finished || e.round != new.round) return "bad_sea"
        return null
    }

    fun validStart(g: GameData): Boolean {
        val s = g.sea ?: return false
        if (g.players.size != 2 || g.players[0] == Board.CPU || s.size != size(g.level) || s.log.isNotEmpty() || s.fields.size != 2) return false
        return g.players.indices.all { i ->
            val f = s.fields[i]
            if (g.players[i] == Board.CPU) validField(g.level, f) && f == SeaField(f.ships, f.chests, ready = true) else f == SeaField()
        }
    }

    // ------------------------------------------------------------------ Computer

    /** Alle Aktionen des Computers ab [s] (er ist am Zug), bis er nur Wasser findet oder gewinnt. */
    fun cpuTurn(s: SeaState, cpu: Int, level: GameLevel, r: Random = Random.Default): List<SeaAction> {
        val out = mutableListOf<SeaAction>(); var cur = s
        while (!cur.fields[1 - cpu].allSunk) {
            val a = cpuAction(cur, cpu, level, r)
            val (n, again) = step(cur, a) ?: error("bad cpu move")
            out += a; cur = n
            if (!again) break
        }
        return out
    }

    /** Der Computer nutzt nur, was er sehen darf: untersuchte Felder und was sein Fernrohr gezeigt hat. */
    private fun cpuAction(s: SeaState, cpu: Int, level: GameLevel, r: Random): SeaAction {
        val f = s.fields[1 - cpu]; val me = s.fields[cpu]; val n = s.size
        val open = (0 until n * n).filter { it !in f.shots }
        f.spotted.firstOrNull { it in f.shipCells || it in f.chests }?.let { return SeaAction(cpu, it) }
        val dull = level == GameLevel.EASY && r.nextInt(100) < 55
        if (dull) return SeaAction(cpu, open.filter { it !in f.spotted }.ifEmpty { open }.random(r))
        val sunkShips = f.ships.filter { f.sunk(it) }
        val wounded = f.shots.filter { c -> c in f.shipCells && sunkShips.none { c in it } }.toSet()
        // Untersuchtes Wasser, gesehenes Wasser und die Nachbarfelder versenkter Schiffe scheiden aus
        val water = f.shots.filter { it !in f.shipCells }.toSet() + f.spotted + sunkShips.flatten().flatMap { around(n, it) }
        val weight = IntArray(n * n)
        for (len in f.ships.filter { !f.sunk(it) }.map { it.size }) for (c in 0 until n * n) for (v in listOf(false, true)) {
            val p = ship(n, c, len, v) ?: continue
            if (p.any { it in water }) continue
            val w = if (wounded.isEmpty()) 1 else p.count { it in wounded } * 50
            p.forEach { if (it !in wounded) weight[it] += w }
        }
        val best = open.maxOf { weight[it] }
        val pick = if (level == GameLevel.HARD || wounded.isNotEmpty()) open.filter { weight[it] == best }.random(r)
            else open.filter { weight[it] > 0 }.ifEmpty { open }.random(r)
        if (wounded.isEmpty()) {
            if (me.scopes > 0 && around(n, pick).any { it !in f.shots && it !in f.spotted }) return SeaAction(cpu, pick, SeaTool.SCOPE)
            if (me.salvos > 0) return SeaAction(cpu, pick, SeaTool.SALVO)
        }
        return SeaAction(cpu, pick)
    }
}
