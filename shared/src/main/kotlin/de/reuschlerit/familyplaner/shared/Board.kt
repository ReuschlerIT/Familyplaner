package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import kotlin.random.Random

// ============================================================================
// Brettspiele für zwei: Tic-Tac-Toe (3 × 3, drei in einer Reihe) und
// „Vier in einer Reihe“ (7 Spalten × 6 Reihen, Steine fallen nach unten).
// Gegen ein Familienmitglied oder gegen den Computer ([Board.CPU]).
// Der Server spielt jeden Zug nach und lehnt alles ab, was nicht regelgerecht ist.
// ============================================================================

@Serializable
data class BoardState(
    val cols: Int,
    val rows: Int,
    /** Zeilenweise von oben nach unten: -1 = leer, 0/1 = Stein von players[0]/players[1]. */
    val cells: List<Int>,
    /** Wer die laufende Runde begonnen hat (Index in players). */
    val starter: Int = 0,
    /** null = Runde läuft, 0/1 = Sieger, -1 = unentschieden. */
    val winner: Int? = null,
    /** Zellen der Gewinnreihe (zum Hervorheben). */
    val line: List<Int> = emptyList(),
    /** Zuletzt gesetzte Zellen (für die Animation). */
    val last: Int? = null,
    val lastCpu: Int? = null,
    val draws: Int = 0,
    // 0.16.3 Mühle/Dame (Classic): Steine noch zu setzen, wer am Zug ist, Züge ohne Schlagen, letzter Zug (Mensch/Computer)
    val hand: List<Int> = emptyList(),
    val toMove: Int = 0,
    val quiet: Int = 0,
    val path: List<Int> = emptyList(),
    val take: Int? = null,
    val cpuPath: List<Int> = emptyList(),
    val cpuTake: Int? = null,
) {
    fun at(col: Int, row: Int) = cells[row * cols + col]
    val over: Boolean get() = winner != null
}

object Board {
    /** Spieler-ID des Computer-Gegners (kein Familienmitglied). */
    const val CPU = "cpu"

    val KINDS = setOf(GameKind.TICTACTOE, GameKind.CONNECT4)

    /** Brettspiel für zwei (auch Mühle und Dame, siehe [Classic]). */
    fun isBoard(kind: GameKind) = kind in KINDS || Classic.isClassic(kind)
    fun cols(kind: GameKind) = if (kind == GameKind.CONNECT4) 7 else 3
    fun rows(kind: GameKind) = if (kind == GameKind.CONNECT4) 6 else 3
    fun need(kind: GameKind) = if (kind == GameKind.CONNECT4) 4 else 3
    fun gravity(kind: GameKind) = kind == GameKind.CONNECT4

    fun create(kind: GameKind, starter: Int = 0, draws: Int = 0) = if (Classic.isClassic(kind)) Classic.create(kind, starter, draws) else
        BoardState(cols(kind), rows(kind), List(cols(kind) * rows(kind)) { -1 }, starter = starter, draws = draws)

    fun hasCpu(g: GameData) = CPU in g.players
    fun cpuIndex(g: GameData) = g.players.indexOf(CPU)

    /** Zellen, in die man setzen darf. Bei „Vier in einer Reihe“ je Spalte die unterste freie Zelle. */
    fun legal(kind: GameKind, b: BoardState): List<Int> {
        if (b.over) return emptyList()
        if (!gravity(kind)) return b.cells.indices.filter { b.cells[it] == -1 }
        return (0 until b.cols).mapNotNull { dropCell(b, it) }
    }

    /** Unterste freie Zelle einer Spalte (oder null, wenn voll). */
    fun dropCell(b: BoardState, col: Int): Int? {
        if (col !in 0 until b.cols) return null
        for (row in b.rows - 1 downTo 0) if (b.at(col, row) == -1) return row * b.cols + col
        return null
    }

    /** Setzt einen Stein und wertet aus (ohne Prüfung auf Gültigkeit). */
    fun place(kind: GameKind, b: BoardState, cell: Int, who: Int): BoardState {
        val cells = b.cells.toMutableList().also { it[cell] = who }
        val nb = b.copy(cells = cells)
        val line = winLine(nb, need(kind), cell)
        return when {
            line != null -> nb.copy(winner = who, line = line)
            cells.none { it == -1 } -> nb.copy(winner = -1, line = emptyList())
            else -> nb
        }
    }

    /** Gewinnreihe durch [cell] (oder null). */
    fun winLine(b: BoardState, need: Int, cell: Int): List<Int>? {
        val who = b.cells[cell]
        if (who < 0) return null
        val c0 = cell % b.cols
        val r0 = cell / b.cols
        for ((dc, dr) in listOf(1 to 0, 0 to 1, 1 to 1, 1 to -1)) {
            val line = mutableListOf(cell)
            var c = c0 + dc; var r = r0 + dr
            while (c in 0 until b.cols && r in 0 until b.rows && b.at(c, r) == who) { line += r * b.cols + c; c += dc; r += dr }
            c = c0 - dc; r = r0 - dr
            while (c in 0 until b.cols && r in 0 until b.rows && b.at(c, r) == who) { line += r * b.cols + c; c -= dc; r -= dr }
            if (line.size >= need) return line.sorted()
        }
        return null
    }

    // ------------------------------------------------------------------ Spielablauf

    private fun endRound(g: GameData, b: BoardState, names: (String) -> String): GameData {
        val w = b.winner ?: return g.copy(board = b)
        val scores = if (w >= 0) g.scores + (g.players[w] to g.score(g.players[w]) + 1) else g.scores
        val text = if (w >= 0) "${names(g.players[w])} gewinnt Runde ${g.round}!" else "Runde ${g.round}: unentschieden"
        val done = g.round >= g.rounds
        return g.copy(
            board = b.copy(draws = b.draws + if (w < 0) 1 else 0), scores = scores, lastMove = text,
            finished = done,
            // Die nächste Runde beginnt, wer diese Runde nicht begonnen hat.
            turn = if (done) g.turn else humanTurn(g, 1 - b.starter),
        )
    }

    /** Ist der Computer am Zug, bleibt die Reihe beim Menschen (sein Handy spielt für den Computer). */
    private fun humanTurn(g: GameData, idx: Int) = if (g.players[idx] == CPU) 1 - idx else idx

    /**
     * Der Spieler am Zug setzt in [cell]. Spielt der Computer mit, setzt er direkt danach in [cpuCell]
     * (vom Handy gewählt, z. B. mit [cpuMove]). Liefert null, wenn der Zug nicht erlaubt ist.
     */
    fun play(g: GameData, cell: Int, cpuCell: Int?, names: (String) -> String = { it }): GameData? {
        val b = g.board ?: return null
        if (g.finished || b.over || cell !in legal(g.kind, b)) return null
        var nb = place(g.kind, b, cell, g.turn).copy(last = cell, lastCpu = null)
        var out = g.copy(moves = g.moves + 1, lastBy = g.current, lastMove = null)
        if (!nb.over && hasCpu(g)) {
            val ci = cpuIndex(g)
            if (cpuCell == null || cpuCell !in legal(g.kind, nb)) return null
            nb = place(g.kind, nb, cpuCell, ci).copy(last = cell, lastCpu = cpuCell)
            if (nb.over) return endRound(out, nb, names)
            return out.copy(board = nb)
        }
        if (cpuCell != null) return null
        if (nb.over) return endRound(out, nb, names)
        out = out.copy(board = nb, turn = 1 - g.turn)
        return out
    }

    /** Nächste Runde: leeres Brett. Beginnt der Computer, setzt er gleich in [cpuCell]. */
    fun nextRound(g: GameData, cpuCell: Int?): GameData? {
        val b = g.board ?: return null
        if (g.finished || !b.over) return null
        val starter = 1 - b.starter
        var nb = create(g.kind, starter, b.draws)
        if (hasCpu(g) && g.players[starter] == CPU) {
            if (cpuCell == null || cpuCell !in legal(g.kind, nb)) return null
            nb = place(g.kind, nb, cpuCell, starter).copy(lastCpu = cpuCell)
        } else if (cpuCell != null) return null
        return g.copy(board = nb, round = g.round + 1, turn = humanTurn(g, starter), moves = g.moves + 1, lastBy = g.current,
            lastMove = "Runde ${g.round + 1} beginnt")
    }

    /**
     * Server-Prüfung: Der neue Stand muss genau aus einem erlaubten Zug entstehen.
     * Ohne Änderung am Brett darf nur der Admin das Spiel beenden.
     */
    fun check(old: GameData, new: GameData, caller: String, admin: Boolean): String? {
        if (Classic.isClassic(old.kind)) return Classic.check(old, new, caller, admin)
        val ob = old.board ?: return "bad_board"
        val nb = new.board ?: return "bad_board"
        if (new.players != old.players) return "bad_players"
        if (ob == nb) {
            if (new.scores != old.scores || new.round != old.round || new.turn != old.turn) return "bad_move"
            if (new.finished && !old.finished && !admin) return "not_admin"
            return null
        }
        if (caller != old.current) return "not_your_turn"
        if (nb.cols != ob.cols || nb.rows != ob.rows || nb.cells.size != ob.cells.size) return "bad_board"
        val cpu = cpuIndex(old)
        val expected = if (ob.over) {
            val cpuCells = nb.cells.indices.filter { nb.cells[it] >= 0 }
            if (cpuCells.size > 1) return "bad_move"
            nextRound(old, cpuCells.firstOrNull())
        } else {
            val added = nb.cells.indices.filter { ob.cells[it] == -1 && nb.cells[it] != -1 }
            val mine = added.filter { nb.cells[it] == old.turn }
            val theirs = added.filter { nb.cells[it] != old.turn }
            if (mine.size != 1 || theirs.size > 1 || (theirs.isNotEmpty() && nb.cells[theirs[0]] != cpu)) return "bad_move"
            play(old, mine[0], theirs.firstOrNull())
        } ?: return "bad_move"
        if (expected.board != nb || expected.scores != new.scores || expected.turn != new.turn ||
            expected.round != new.round || expected.finished != new.finished) return "bad_move"
        return null
    }

    // ------------------------------------------------------------------ Computer-Gegner

    /** Zug des Computers ([me] = sein Steinindex). Leicht: oft zufällig; Mittel: gewinnen/abwehren; Schwer: rechnet voraus. */
    fun cpuMove(kind: GameKind, b: BoardState, me: Int, level: GameLevel, r: Random = Random.Default): Int {
        val moves = legal(kind, b)
        require(moves.isNotEmpty())
        val other = 1 - me
        val win = moves.firstOrNull { place(kind, b, it, me).winner == me }
        val block = moves.firstOrNull { place(kind, b, it, other).winner == other }
        return when (level) {
            GameLevel.EASY -> when {
                win != null && r.nextInt(100) < 60 -> win
                block != null && r.nextInt(100) < 30 -> block
                else -> moves.random(r)
            }
            GameLevel.MEDIUM -> win ?: block ?: if (kind == GameKind.TICTACTOE) {
                listOf(4, 0, 2, 6, 8).filter { it in moves }.let { if (it.isNotEmpty() && r.nextInt(100) < 70) it.random(r) else moves.random(r) }
            } else {
                // Keine Steilvorlage geben: nicht unter die Gewinnzelle des Gegners setzen.
                val safe = moves.filter { m -> val nb = place(kind, b, m, me); legal(kind, nb).none { place(kind, nb, it, other).winner == other } }
                val pool = safe.ifEmpty { moves }
                pool.sortedBy { kotlin.math.abs(it % b.cols - b.cols / 2) + r.nextInt(2) }.first()
            }
            GameLevel.HARD -> win ?: block ?: best(kind, b, me, if (kind == GameKind.TICTACTOE) 9 else 6, r)
        }
    }

    private fun best(kind: GameKind, b: BoardState, me: Int, depth: Int, r: Random): Int {
        val moves = order(kind, b, legal(kind, b))
        var bestScore = Int.MIN_VALUE
        val bests = mutableListOf<Int>()
        for (m in moves) {
            val s = -negamax(kind, place(kind, b, m, me), 1 - me, depth - 1, -1_000_000, 1_000_000)
            if (s > bestScore) { bestScore = s; bests.clear(); bests += m } else if (s == bestScore) bests += m
        }
        return bests.random(r)
    }

    private fun order(kind: GameKind, b: BoardState, moves: List<Int>) =
        if (kind == GameKind.CONNECT4) moves.sortedBy { kotlin.math.abs(it % b.cols - b.cols / 2) } else moves

    /** Bewertung aus Sicht von [who] (der jetzt am Zug ist). */
    private fun negamax(kind: GameKind, b: BoardState, who: Int, depth: Int, alpha0: Int, beta: Int): Int {
        b.winner?.let { w -> return if (w < 0) 0 else if (w == who) 10_000 + depth else -10_000 - depth }
        if (depth == 0) return heuristic(kind, b, who)
        var alpha = alpha0
        var value = -1_000_000
        for (m in order(kind, b, legal(kind, b))) {
            value = maxOf(value, -negamax(kind, place(kind, b, m, who), 1 - who, depth - 1, -beta, -alpha))
            alpha = maxOf(alpha, value)
            if (alpha >= beta) break
        }
        return value
    }

    /** Offene Reihen zählen: je mehr eigene Steine in einem noch möglichen Fenster, desto besser. */
    private fun heuristic(kind: GameKind, b: BoardState, who: Int): Int {
        val need = need(kind)
        var score = 0
        for (row in 0 until b.rows) for (col in 0 until b.cols) {
            for ((dc, dr) in listOf(1 to 0, 0 to 1, 1 to 1, 1 to -1)) {
                val endC = col + dc * (need - 1); val endR = row + dr * (need - 1)
                if (endC !in 0 until b.cols || endR !in 0 until b.rows) continue
                var mine = 0; var theirs = 0
                for (k in 0 until need) { val v = b.at(col + dc * k, row + dr * k); if (v == who) mine++ else if (v >= 0) theirs++ }
                if (theirs == 0) score += when (mine) { 3 -> 50; 2 -> 6; 1 -> 1; else -> 0 }
                if (mine == 0) score -= when (theirs) { 3 -> 60; 2 -> 6; 1 -> 1; else -> 0 }
            }
        }
        if (kind == GameKind.CONNECT4) for (row in 0 until b.rows) { val v = b.at(b.cols / 2, row); if (v == who) score += 3 else if (v >= 0) score -= 3 }
        return score
    }
}
