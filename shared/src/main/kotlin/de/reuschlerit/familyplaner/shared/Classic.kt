package de.reuschlerit.familyplaner.shared

import kotlin.random.Random

// ============================================================================
// 0.16.3: Mühle und Dame – Brettspiele für zwei, gegen ein Familienmitglied oder den Computer.
// Ein Zug ist ein Weg über Felder ([ClassicMove.path]) plus bei Mühle das geschlagene Feld ([ClassicMove.take]).
// Der Server spielt jeden Zug nach (Classic.check) und lehnt alles ab, was nicht regelgerecht ist.
//
// Mühle: 24 Punkte (3 Ringe × 8, im Uhrzeigersinn ab links oben). Erst je 9 Steine setzen, dann ziehen;
//   mit 3 Steinen darf man springen. Wer eine Mühle schließt, nimmt einen gegnerischen Stein – nie aus einer
//   Mühle (0.16.6: auch nicht, wenn alle Steine in Mühlen stehen; dann wird nichts genommen). Verloren: weniger als 3 Steine oder kein Zug mehr.
// Dame: 8 × 8, je 12 Steine auf den dunklen Feldern. Steine ziehen schräg vorwärts, schlagen vorwärts und
//   rückwärts; Schlagen ist Pflicht, mehrfach Schlagen auch. Wer die letzte Reihe erreicht, wird Dame
//   (zieht und schlägt beliebig weit schräg). Verloren: keine Steine oder kein Zug mehr.
// Beide: 50 Züge ohne Schlagen (Mühle: ohne Mühle) = unentschieden.
// ============================================================================

data class ClassicMove(val path: List<Int>, val take: Int? = null)

object Classic {
    val KINDS = setOf(GameKind.MILL, GameKind.CHECKERS)
    fun isClassic(kind: GameKind) = kind in KINDS

    const val QUIET_DRAW = 50
    private const val MILL_STONES = 9

    // ------------------------------------------------------------------ Mühle: Brett

    /** Position eines Punktes im 7 × 7-Raster (für die Anzeige). */
    fun millXY(p: Int): Pair<Int, Int> {
        val ring = p / 8; val k = p % 8; val s = 3 - ring
        val (dx, dy) = listOf(-1 to -1, 0 to -1, 1 to -1, 1 to 0, 1 to 1, 0 to 1, -1 to 1, -1 to 0)[k]
        return (3 + dx * s) to (3 + dy * s)
    }

    val MILL_NEIGHBORS: List<List<Int>> = List(24) { p ->
        val ring = p / 8; val k = p % 8
        buildList {
            add(ring * 8 + (k + 1) % 8); add(ring * 8 + (k + 7) % 8)
            if (k % 2 == 1) { if (ring > 0) add(p - 8); if (ring < 2) add(p + 8) }
        }
    }

    val MILLS: List<List<Int>> = buildList {
        for (r in 0..2) for (k in listOf(0, 2, 4, 6)) add(listOf(r * 8 + k, r * 8 + k + 1, r * 8 + (k + 2) % 8))
        for (k in listOf(1, 3, 5, 7)) add(listOf(k, 8 + k, 16 + k))
    }

    private fun inMill(cells: List<Int>, p: Int): Boolean {
        val who = cells[p]
        return who >= 0 && MILLS.any { m -> p in m && m.all { cells[it] == who } }
    }

    // ------------------------------------------------------------------ Gemeinsam

    fun create(kind: GameKind, starter: Int = 0, draws: Int = 0): BoardState = when (kind) {
        GameKind.MILL -> BoardState(24, 1, List(24) { -1 }, starter = starter, draws = draws, hand = listOf(MILL_STONES, MILL_STONES), toMove = starter)
        else -> BoardState(8, 8, List(64) { i ->
            val r = i / 8; val c = i % 8
            when { (r + c) % 2 == 0 -> -1; r < 3 -> 1; r > 4 -> 0; else -> -1 }
        }, starter = starter, draws = draws, toMove = starter)
    }

    /** Stein gehört [who]? (Dame: 0/1 = Stein, 2/3 = Dame.) */
    private fun owner(v: Int) = if (v < 0) -1 else v % 2
    private fun isKing(v: Int) = v >= 2

    /** Alle erlaubten Züge für [who]. */
    fun legal(kind: GameKind, b: BoardState, who: Int = b.toMove): List<ClassicMove> =
        if (b.over) emptyList() else if (kind == GameKind.MILL) millMoves(b, who) else checkersMoves(b, who)

    /** Zug ausführen und auswerten (ohne Prüfung). */
    fun apply(kind: GameKind, b: BoardState, m: ClassicMove): BoardState {
        val who = b.toMove
        val cells = b.cells.toMutableList()
        var hand = b.hand
        var captured = false
        if (kind == GameKind.MILL) {
            if (m.path.size == 1) { cells[m.path[0]] = who; hand = hand.toMutableList().also { it[who]-- } }
            else { cells[m.path[1]] = who; cells[m.path[0]] = -1 }
            m.take?.let { cells[it] = -1; captured = true }
        } else {
            val from = m.path.first(); var v = cells[from]
            cells[from] = -1
            for (i in 0 until m.path.size - 1) {
                jumped(b.cells, m.path[i], m.path[i + 1])?.let { cells[it] = -1; captured = true }
            }
            val to = m.path.last()
            if (!isKing(v) && (if (who == 0) to / 8 == 0 else to / 8 == 7)) v += 2
            cells[to] = v
        }
        val quiet = if (captured || (kind == GameKind.CHECKERS && !isKing(b.cells[m.path.first()]))) 0 else b.quiet + 1
        val nb = b.copy(cells = cells, hand = hand, toMove = 1 - who, quiet = quiet, path = m.path, take = m.take, cpuPath = emptyList(), cpuTake = null)
        return evaluate(kind, nb)
    }

    /** Sieger bestimmen, wenn der Spieler am Zug verloren hat (oder Remis). */
    private fun evaluate(kind: GameKind, b: BoardState): BoardState {
        val who = b.toMove
        val stones = b.cells.count { owner(it) == who }
        val lost = if (kind == GameKind.MILL) (b.hand[who] == 0 && stones < 3) || legal(kind, b, who).isEmpty()
        else stones == 0 || legal(kind, b, who).isEmpty()
        return when {
            lost -> b.copy(winner = 1 - who)
            b.quiet >= QUIET_DRAW -> b.copy(winner = -1)
            else -> b
        }
    }

    // ------------------------------------------------------------------ Mühle: Züge

    private fun millMoves(b: BoardState, who: Int): List<ClassicMove> {
        val steps: List<List<Int>> = if (b.hand.getOrElse(who) { 0 } > 0) b.cells.indices.filter { b.cells[it] == -1 }.map { listOf(it) }
        else {
            val mine = b.cells.indices.filter { b.cells[it] == who }
            val fly = mine.size == 3
            mine.flatMap { f -> (if (fly) b.cells.indices.filter { b.cells[it] == -1 } else MILL_NEIGHBORS[f].filter { b.cells[it] == -1 }).map { listOf(f, it) } }
        }
        return steps.flatMap { path ->
            val cells = b.cells.toMutableList()
            if (path.size == 2) cells[path[0]] = -1
            cells[path.last()] = who
            if (!inMill(cells, path.last())) listOf(ClassicMove(path))
            else {
                val theirs = cells.indices.filter { cells[it] == 1 - who }
                // 0.16.6: Steine in einer Mühle sind immer geschützt (auch bei den letzten drei)
                val free = theirs.filter { !inMill(cells, it) }
                if (free.isEmpty()) listOf(ClassicMove(path)) else free.map { ClassicMove(path, it) }
            }
        }
    }

    // ------------------------------------------------------------------ Dame: Züge

    private val DIRS = listOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1)
    private fun sq(r: Int, c: Int) = if (r in 0..7 && c in 0..7) r * 8 + c else null

    /** Feld des übersprungenen Steins zwischen [a] und [b] (oder null bei einfachem Zug). */
    private fun jumped(cells: List<Int>, a: Int, b: Int): Int? {
        val dr = Integer.signum(b / 8 - a / 8); val dc = Integer.signum(b % 8 - a % 8)
        var r = a / 8 + dr; var c = a % 8 + dc
        while (r * 8 + c != b) { if (cells[r * 8 + c] >= 0) return r * 8 + c; r += dr; c += dc }
        return null
    }

    private fun checkersMoves(b: BoardState, who: Int): List<ClassicMove> {
        val mine = b.cells.indices.filter { owner(b.cells[it]) == who }
        // Der ziehende Stein verlässt sein Feld (darf es beim Mehrfachschlagen wieder überqueren)
        val caps = mine.flatMap { f -> captures(b.cells.toMutableList().also { it[f] = -1 }, f, b.cells[f], who, listOf(f), emptySet()) }
        if (caps.isNotEmpty()) return caps.map { ClassicMove(it) }
        val fwd = if (who == 0) -1 else 1
        return mine.flatMap { f ->
            val king = isKing(b.cells[f]); val r = f / 8; val c = f % 8
            DIRS.filter { king || it.first == fwd }.flatMap { (dr, dc) ->
                val out = mutableListOf<ClassicMove>()
                var k = 1
                while (true) {
                    val t = sq(r + dr * k, c + dc * k) ?: break
                    if (b.cells[t] >= 0) break
                    out += ClassicMove(listOf(f, t))
                    if (!king) break
                    k++
                }
                out
            }
        }
    }

    /** Alle vollständigen Schlagfolgen ab [at] (Stein [v]); [taken] darf nicht nochmal übersprungen werden. */
    private fun captures(cells: List<Int>, at: Int, v: Int, who: Int, path: List<Int>, taken: Set<Int>): List<List<Int>> {
        val king = isKing(v); val r = at / 8; val c = at % 8
        val out = mutableListOf<List<Int>>()
        for ((dr, dc) in DIRS) {
            var k = 1
            // Dame: bis zum ersten Stein gleiten
            if (king) while (true) { val t = sq(r + dr * k, c + dc * k) ?: break; if (cells[t] != -1) break; k++ }
            val over = sq(r + dr * k, c + dc * k) ?: continue
            if (owner(cells[over]) != 1 - who || over in taken) continue
            var j = k + 1
            while (true) {
                val land = sq(r + dr * j, c + dc * j) ?: break
                if (cells[land] != -1) break
                val more = captures(cells, land, v, who, path + land, taken + over)
                if (more.isEmpty()) out += path + land else out += more
                if (!king) break
                j++
            }
        }
        return out
    }

    // ------------------------------------------------------------------ Spielablauf (wie Board)

    private fun humanTurn(g: GameData, idx: Int) = if (g.players[idx] == Board.CPU) 1 - idx else idx

    private fun endRound(g: GameData, b: BoardState, names: (String) -> String): GameData {
        val w = b.winner ?: return g.copy(board = b)
        val scores = if (w >= 0) g.scores + (g.players[w] to g.score(g.players[w]) + 1) else g.scores
        val text = if (w >= 0) "${names(g.players[w])} gewinnt Runde ${g.round}!" else "Runde ${g.round}: unentschieden"
        val done = g.round >= g.rounds
        return g.copy(board = b.copy(draws = b.draws + if (w < 0) 1 else 0), scores = scores, lastMove = text, finished = done,
            turn = if (done) g.turn else humanTurn(g, 1 - b.starter))
    }

    /** Der Spieler am Zug zieht [m]; spielt der Computer mit, zieht er direkt danach [cpu]. Null = nicht erlaubt. */
    fun play(g: GameData, m: ClassicMove, cpu: ClassicMove?, names: (String) -> String = { it }): GameData? {
        val b = g.board ?: return null
        if (g.finished || b.over || b.toMove != g.turn || m !in legal(g.kind, b)) return null
        var nb = apply(g.kind, b, m)
        val out = g.copy(moves = g.moves + 1, lastBy = g.current, lastMove = null)
        if (!nb.over && Board.hasCpu(g)) {
            if (cpu == null || cpu !in legal(g.kind, nb)) return null
            nb = apply(g.kind, nb, cpu).copy(path = m.path, take = m.take, cpuPath = cpu.path, cpuTake = cpu.take)
            return if (nb.over) endRound(out, nb, names) else out.copy(board = nb)
        }
        if (cpu != null) return null
        return if (nb.over) endRound(out, nb, names) else out.copy(board = nb, turn = nb.toMove)
    }

    /** Nächste Runde. Beginnt der Computer, zieht er gleich [cpu]. */
    fun nextRound(g: GameData, cpu: ClassicMove?): GameData? {
        val b = g.board ?: return null
        if (g.finished || !b.over) return null
        val starter = 1 - b.starter
        var nb = create(g.kind, starter, b.draws)
        if (Board.hasCpu(g) && g.players[starter] == Board.CPU) {
            if (cpu == null || cpu !in legal(g.kind, nb)) return null
            nb = apply(g.kind, nb, cpu).copy(path = emptyList(), take = null, cpuPath = cpu.path, cpuTake = cpu.take)
        } else if (cpu != null) return null
        return g.copy(board = nb, round = g.round + 1, turn = humanTurn(g, starter), moves = g.moves + 1, lastBy = g.current,
            lastMove = "Runde ${g.round + 1} beginnt")
    }

    /** Server-Prüfung: Der neue Stand muss genau aus den angegebenen Zügen entstehen. */
    fun check(old: GameData, new: GameData, caller: String, admin: Boolean): String? {
        val ob = old.board ?: return "bad_board"
        val nb = new.board ?: return "bad_board"
        if (new.players != old.players) return "bad_players"
        if (ob == nb) {
            if (new.scores != old.scores || new.round != old.round || new.turn != old.turn) return "bad_move"
            if (new.finished && !old.finished && !admin) return "not_admin"
            return null
        }
        if (caller != old.current) return "not_your_turn"
        val cpu = nb.cpuPath.takeIf { it.isNotEmpty() }?.let { ClassicMove(it, nb.cpuTake) }
        val expected = (if (ob.over) nextRound(old, cpu) else play(old, ClassicMove(nb.path, nb.take), cpu)) ?: return "bad_move"
        if (expected.board != nb || expected.scores != new.scores || expected.turn != new.turn ||
            expected.round != new.round || expected.finished != new.finished) return "bad_move"
        return null
    }

    // ------------------------------------------------------------------ Computer

    /** Zug des Computers: Leicht zufällig (schlägt gern), Mittel 2 Halbzüge voraus, Schwer 4. */
    fun cpuMove(kind: GameKind, b: BoardState, level: GameLevel, r: Random = Random.Default): ClassicMove {
        val moves = legal(kind, b)
        require(moves.isNotEmpty())
        val me = b.toMove
        if (level == GameLevel.EASY) {
            val good = moves.filter { it.take != null || it.path.size > 2 || (kind == GameKind.CHECKERS && jumped(b.cells, it.path[0], it.path[1]) != null) }
            return if (good.isNotEmpty() && r.nextInt(100) < 60) good.random(r) else moves.random(r)
        }
        val depth = when { level == GameLevel.MEDIUM -> 2; kind == GameKind.MILL -> 3; else -> 4 }
        var best = Int.MIN_VALUE
        val bests = mutableListOf<ClassicMove>()
        for (m in moves) {
            val s = -negamax(kind, apply(kind, b, m), depth - 1, -1_000_000, 1_000_000, me)
            if (s > best) { best = s; bests.clear(); bests += m } else if (s == best) bests += m
        }
        return bests.random(r)
    }

    private fun negamax(kind: GameKind, b: BoardState, depth: Int, alpha0: Int, beta: Int, root: Int): Int {
        val who = b.toMove
        b.winner?.let { w -> return if (w < 0) 0 else if (w == who) 100_000 + depth else -100_000 - depth }
        if (depth == 0) return score(kind, b, who)
        var alpha = alpha0
        var value = -1_000_000
        for (m in legal(kind, b)) {
            value = maxOf(value, -negamax(kind, apply(kind, b, m), depth - 1, -beta, -alpha, root))
            alpha = maxOf(alpha, value)
            if (alpha >= beta) break
        }
        return value
    }

    private fun score(kind: GameKind, b: BoardState, who: Int): Int {
        if (kind == GameKind.MILL) {
            val mine = b.cells.count { it == who } + b.hand[who]; val theirs = b.cells.count { it == 1 - who } + b.hand[1 - who]
            val mobility = millMoves(b, who).size - millMoves(b, 1 - who).size
            val mills = MILLS.count { m -> m.all { b.cells[it] == who } } - MILLS.count { m -> m.all { b.cells[it] == 1 - who } }
            return (mine - theirs) * 100 + mills * 20 + mobility * 2
        }
        var s = 0
        b.cells.forEachIndexed { i, v ->
            if (v < 0) return@forEachIndexed
            val adv = if (owner(v) == 0) 7 - i / 8 else i / 8
            val worth = if (isKing(v)) 300 else 100 + adv * 4
            s += if (owner(v) == who) worth else -worth
        }
        return s
    }
}
