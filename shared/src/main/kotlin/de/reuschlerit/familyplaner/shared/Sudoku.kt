package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import kotlin.random.Random

// ============================================================================
// 0.17.0: Sudoku – alle Mitspielenden lösen gleichzeitig dasselbe Rätsel (nicht reihum).
// Wer fertig ist, bekommt Punkte: Grundpunkte je Stufe, minus Fehler, plus Bonus für Schnelligkeit und Platz.
// Das Spiel endet, wenn alle fertig sind (oder Ersteller/Eltern es beenden).
// Felder als Text mit 81 Zeichen, zeilenweise; '0' = leer.
// ============================================================================

@Serializable
data class SudokuState(
    val puzzle: String = "",
    val solution: String = "",
    /** Eingetragener Stand je Mitglied (81 Zeichen, inkl. Vorgaben). */
    val boards: Map<String, String> = emptyMap(),
    /** Falsch eingetippte Zahlen je Mitglied. */
    val errors: Map<String, Int> = emptyMap(),
    /** Benötigte Zeit in Sekunden je Mitglied, das fertig ist. */
    val done: Map<String, Int> = emptyMap(),
    /** Wann jede Person angefangen hat (Millisekunden, für die Zeitmessung). */
    val started: Map<String, Long> = emptyMap(),
)

object Sudoku {
    fun givens(level: GameLevel) = when (level) { GameLevel.EASY -> 40; GameLevel.MEDIUM -> 32; GameLevel.HARD -> 26 }
    fun basePoints(level: GameLevel) = when (level) { GameLevel.EASY -> 100; GameLevel.MEDIUM -> 150; GameLevel.HARD -> 200 }

    fun row(i: Int) = i / 9
    fun col(i: Int) = i % 9
    fun box(i: Int) = (i / 27) * 3 + (i % 9) / 3

    /** Passt Ziffer [d] an Stelle [i] (ohne Widerspruch in Zeile, Spalte, Block)? */
    fun fits(cells: CharArray, i: Int, d: Char): Boolean {
        for (k in 0 until 81) if (k != i && cells[k] == d && (row(k) == row(i) || col(k) == col(i) || box(k) == box(i))) return false
        return true
    }

    /** Gültige, vollständig gelöste Tafel? */
    fun solved(s: String): Boolean {
        if (s.length != 81 || s.any { it !in '1'..'9' }) return false
        val c = s.toCharArray()
        return (0 until 81).all { fits(c, it, c[it]) }
    }

    private fun fill(c: CharArray, r: Random): Boolean {
        val i = c.indexOf('0')
        if (i < 0) return true
        for (d in ('1'..'9').shuffled(r)) {
            if (fits(c, i, d)) { c[i] = d; if (fill(c, r)) return true; c[i] = '0' }
        }
        return false
    }

    /** Anzahl Lösungen (bricht bei [limit] ab). */
    fun countSolutions(puzzle: String, limit: Int = 2): Int {
        val c = puzzle.toCharArray()
        var n = 0
        fun go() {
            if (n >= limit) return
            // Feld mit den wenigsten Möglichkeiten zuerst
            var best = -1; var bestOpts: List<Char> = emptyList()
            for (i in 0 until 81) if (c[i] == '0') {
                val opts = ('1'..'9').filter { fits(c, i, it) }
                if (best < 0 || opts.size < bestOpts.size) { best = i; bestOpts = opts; if (opts.size <= 1) break }
            }
            if (best < 0) { n++; return }
            for (d in bestOpts) { c[best] = d; go(); c[best] = '0'; if (n >= limit) return }
        }
        go()
        return n
    }

    /** Neues Rätsel mit eindeutiger Lösung: (Rätsel, Lösung). */
    fun generate(level: GameLevel, seed: Int): Pair<String, String> {
        val r = Random(seed)
        val full = CharArray(81) { '0' }.also { fill(it, r) }
        val solution = String(full)
        val c = full.copyOf()
        var filled = 81
        for (i in (0 until 81).shuffled(r)) {
            if (filled <= givens(level)) break
            val keep = c[i]; c[i] = '0'
            if (countSolutions(String(c)) != 1) c[i] = keep else filled--
        }
        return String(c) to solution
    }

    fun create(level: GameLevel, players: List<String>, seed: Int): SudokuState {
        val (p, s) = generate(level, seed)
        return SudokuState(puzzle = p, solution = s, boards = players.associateWith { p })
    }

    /** Wie viele Felder hat [member] schon richtig? (0–81) */
    fun progress(st: SudokuState, member: String): Int {
        val b = st.boards[member] ?: st.puzzle
        return b.indices.count { b[it] != '0' && b[it] == st.solution.getOrNull(it) }
    }

    /** Punkte für eine fertige Person: Grundpunkte − 10 je Fehler, + Zeitbonus, + Platzbonus. */
    fun points(level: GameLevel, errors: Int, seconds: Int, place: Int): Int =
        maxOf(10, basePoints(level) - errors * 10) + maxOf(0, 60 - seconds / 60) + when (place) { 1 -> 30; 2 -> 15; 3 -> 5; else -> 0 }

    /**
     * Eigenen Stand übernehmen (aus dem aktuellen Spielstand [g], damit Fortschritt anderer erhalten bleibt).
     * Ist die Tafel gelöst, wird die Person als fertig eingetragen und bekommt Punkte; sind alle fertig, endet das Spiel.
     */
    fun update(g: GameData, member: String, board: String, errors: Int, seconds: Int, memberName: String, startedAt: Long? = null): GameData? {
        val st = g.sudoku ?: return null
        if (g.finished || member !in g.players || member in st.done) return null
        if (board.length != 81 || board.indices.any { st.puzzle[it] != '0' && board[it] != st.puzzle[it] }) return null
        // Nur richtige Zahlen werden gespeichert (falsche zeigt die App nur kurz an)
        if (board.indices.any { board[it] != '0' && board[it] != st.solution[it] }) return null
        // Bereits gespeicherte Felder (z. B. von einem anderen Gerät) behalten
        val merged = String(CharArray(81) { i -> if (board[i] != '0') board[i] else (st.boards[member] ?: st.puzzle)[i] })
        var ns = st.copy(boards = st.boards + (member to merged), errors = st.errors + (member to maxOf(errors, st.errors[member] ?: 0)),
            started = if (member in st.started || startedAt == null) st.started else st.started + (member to startedAt))
        if (ns == st) return null
        var out = g.copy(sudoku = ns, moves = g.moves + 1, lastBy = member)
        if (merged == st.solution) {
            val place = st.done.size + 1
            val pts = points(g.level, ns.errors[member] ?: 0, seconds, place)
            ns = ns.copy(done = ns.done + (member to seconds))
            out = Games.addScore(out.copy(sudoku = ns), member, pts)
                .copy(lastMove = "$memberName hat das Sudoku gelöst – Platz $place (+$pts)")
            if (g.players.all { it in ns.done }) out = out.copy(finished = true)
        }
        return out
    }

    /** Server-Prüfung: Jede Person ändert nur den eigenen Stand, Vorgaben und Lösung bleiben, nur richtige Zahlen. */
    fun check(old: GameData, new: GameData, caller: String, admin: Boolean): String? {
        val os = old.sudoku ?: return "bad_board"
        val ns = new.sudoku ?: return "bad_board"
        if (new.players != old.players) return "bad_players"
        if (ns.puzzle != os.puzzle || ns.solution != os.solution) return "bad_move"
        if (os == ns) {
            if (new.scores != old.scores) return "bad_move"
            if (new.finished && !old.finished && !admin) return "not_admin"
            return null
        }
        if (caller !in old.players) return "not_player"
        if (caller in os.done) return "bad_move"
        for (p in old.players) if (p != caller && (ns.boards[p] != os.boards[p] || ns.errors[p] != os.errors[p] || ns.done[p] != os.done[p] ||
                ns.started[p] != os.started[p] || new.score(p) != old.score(p))) return "bad_move"
        val b = ns.boards[caller] ?: return "bad_move"
        if (b.length != 81 || b.indices.any { (os.puzzle[it] != '0' && b[it] != os.puzzle[it]) || (b[it] != '0' && b[it] != os.solution[it]) }) return "bad_move"
        if (caller in ns.done && b != os.solution) return "bad_move"
        if (new.score(caller) < old.score(caller) || new.score(caller) - old.score(caller) > 400) return "bad_move"
        if (new.finished && !old.finished && !old.players.all { it in ns.done }) return "bad_move"
        return null
    }

    fun validStart(g: GameData): Boolean {
        val s = g.sudoku ?: return false
        return solved(s.solution) && s.puzzle.length == 81 && s.puzzle.indices.all { s.puzzle[it] == '0' || s.puzzle[it] == s.solution[it] } &&
            g.players.all { s.boards[it] == s.puzzle } && s.done.isEmpty() && s.errors.isEmpty() && s.started.isEmpty()
    }
}
