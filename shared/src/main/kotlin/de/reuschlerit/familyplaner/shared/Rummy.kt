package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import kotlin.random.Random

// ============================================================================
// 0.16.6: Zahlen-Rommé – Legespiel mit Zahlensteinen für 2–4 Personen (auch mit dem Computer).
//
// 106 Steine: Zahlen 1–13 in vier Farben, jeder Stein doppelt, dazu 2 Joker. Jede Person bekommt 14 Steine.
// Wer dran ist, legt Reihen aus oder zieht einen Stein (dann ist der Zug vorbei).
//   Reihe = Folge (≥ 3 aufeinanderfolgende Zahlen einer Farbe) oder Gruppe (3–4 gleiche Zahlen, alle Farben verschieden).
//   Der Joker ersetzt jeden Stein. Erstes Auslegen: mindestens 30 Punkte in eigenen neuen Reihen ohne Joker (0.16.7),
//   je nach Wahl beim Start als Summe aller Reihen oder in einer einzelnen Reihe (0.27.1);
//   im selben Zug dürfen zusätzlich weitere eigene Reihen mit Joker gelegt werden – sie zählen nicht zu den 30 (0.18.2);
//   Sobald diese 30 Punkte liegen, darf man noch im selben Zug an Reihen auf dem Tisch anlegen und sie umbauen (0.19.7).
//   Danach darf man anlegen und die Reihen auf dem Tisch beliebig umbauen – am Ende des Zugs muss alles gültig sein
//   und mindestens ein eigener Stein gelegt sein.
// Wer zuerst keine Steine mehr hat, gewinnt die Runde und bekommt die Punkte der anderen (Joker 30).
// Ist der Stapel leer und passen alle nacheinander, gewinnt, wer die wenigsten Punkte auf der Hand hat.
//
// Steine sind Zahlen 0–105: Farbe = id / 26, Zahl = id % 13 + 1, 104/105 = Joker.
// Hinweis: Alle Mitspieler-Apps bekommen den ganzen Spielstand; die App zeigt fremde Steine nur nicht an.
// ============================================================================

@Serializable
data class RummyState(
    /** Nachziehstapel (der nächste Stein steht vorn). */
    val pool: List<Int> = emptyList(),
    /** Steine auf der Hand je Spieler (Index wie [GameData.players]). */
    val racks: List<List<Int>> = emptyList(),
    /** Reihen auf dem Tisch (je Reihe in Anzeige-Reihenfolge). */
    val table: List<List<Int>> = emptyList(),
    /** Hat die Erstauslage (30 Punkte) geschafft, je Spieler. */
    val opened: List<Boolean> = emptyList(),
    /** Wer die Runde begonnen hat. */
    val starter: Int = 0,
    /** Züge nacheinander ohne Auslegen bei leerem Stapel (alle gepasst = Rundenende). */
    val passes: Int = 0,
    /** null = Runde läuft; sonst Index des Siegers (-1 = unentschieden). */
    val winner: Int? = null,
    /** Zuletzt gelegte Steine (zum Hervorheben). */
    val last: List<Int> = emptyList(),
    /** Punkte der letzten Runde je Spieler (Anzeige nach Rundenende). */
    val gain: List<Int> = emptyList(),
    /** 0.16.9: zuletzt gezogener Stein je Spieler (-1 = keiner) – wird auf der Hand hervorgehoben. */
    val drawn: List<Int> = emptyList(),
    /** 0.27.1: Erstes Auslegen: eine einzelne Reihe muss 30 Punkte haben (sonst zählt die Summe aller eigenen Reihen). */
    val oneRow: Boolean = false,
) {
    val over: Boolean get() = winner != null
}

/**
 * 0.21.0: Zwischenstand beim Auslegen, live für die Mitspielenden. Wird nie gespeichert; gültig nur, solange der
 * Spielstand noch bei [moves] steht. Verraten werden nur gelegte Steine, die Ablage nur als Anzahl.
 */
@Serializable
data class RummyLive(val gameId: String, val moves: Int, val table: List<List<Int>> = emptyList(), val rack: Int = 0)

object Rummy {
    const val TILES = 106
    const val HAND = 14
    const val OPEN = 30
    const val JOKER_VALUE = 30
    const val MIN_PLAYERS = 2
    const val MAX_PLAYERS = 4
    /** 0.16.7: Grün statt Orange (Orange war schwer von Rot zu unterscheiden). */
    val COLORS = listOf("Rot", "Blau", "Grün", "Schwarz")

    fun isJoker(t: Int) = t >= 104
    fun color(t: Int) = if (isJoker(t)) -1 else t / 26
    fun number(t: Int) = if (isJoker(t)) 0 else t % 13 + 1
    /** Strafpunkte eines Steins auf der Hand. */
    fun penalty(t: Int) = if (isJoker(t)) JOKER_VALUE else number(t)
    fun handValue(rack: List<Int>) = rack.sumOf(::penalty)

    // ------------------------------------------------------------------ Reihen

    /** Anfang einer Folge: [low] = Joker nach vorn (niedrigster Anfang), sonst nach hinten (höchster). */
    private fun runStart(m: List<Int>, low: Boolean = false): Int? {
        val real = m.filterNot(::isJoker)
        if (m.size !in 3..13 || real.isEmpty()) return null
        if (real.map(::color).distinct().size != 1) return null
        val nums = real.map(::number)
        if (nums.distinct().size != nums.size) return null
        val lo = nums.min(); val hi = nums.max()
        if (hi - lo + 1 > m.size) return null
        return if (low) maxOf(1, hi - m.size + 1) else minOf(lo, 14 - m.size)
    }

    private fun isGroup(m: List<Int>): Boolean {
        val real = m.filterNot(::isJoker)
        if (m.size !in 3..4 || real.isEmpty()) return false
        return real.map(::number).distinct().size == 1 && real.map(::color).distinct().size == real.size
    }

    /** Punktwert einer gültigen Reihe (Joker zählt wie der ersetzte Stein) oder null, wenn sie ungültig ist. */
    fun meldValue(m: List<Int>): Int? {
        val run = runStart(m)?.let { s -> (s until s + m.size).sum() }
        val group = if (isGroup(m)) number(m.first { !isJoker(it) }) * m.size else null
        return listOfNotNull(run, group).maxOrNull()
    }

    fun valid(m: List<Int>) = meldValue(m) != null

    /**
     * Reihe ordnen: Folgen aufsteigend mit Jokern in den Lücken, Gruppen nach Farbe. Ungültiges bleibt sortiert.
     * [low]: übrige Joker vorn statt hinten (0.16.7: beim Anlegen vorne).
     */
    fun arrange(m: List<Int>, low: Boolean = false): List<Int> {
        val real = m.filterNot(::isJoker); val jokers = m.filter(::isJoker)
        val s = runStart(m, low)
        if (s != null && !(isGroup(m) && real.size >= 2 && real.map(::number).distinct().size == 1)) {
            val byNum = real.associateBy(::number)
            val j = jokers.toMutableList()
            return (s until s + m.size).map { n -> byNum[n] ?: j.removeAt(0) }
        }
        if (isGroup(m)) return real.sortedBy(::color) + jokers
        return real.sortedWith(compareBy(::color, ::number)) + jokers
    }

    /** Hand sortieren: nach Farbe und Zahl (789) oder nach Zahl und Farbe (777). */
    fun sortRack(rack: List<Int>, byNumber: Boolean): List<Int> =
        if (byNumber) rack.sortedWith(compareBy({ if (isJoker(it)) 99 else number(it) }, ::color, { it }))
        else rack.sortedWith(compareBy({ if (isJoker(it)) 9 else color(it) }, ::number, { it }))

    // ------------------------------------------------------------------ Geben

    fun deal(players: Int, starter: Int, seed: Int, oneRow: Boolean = false): RummyState {
        val tiles = (0 until TILES).shuffled(Random(seed))
        return RummyState(
            pool = tiles.drop(players * HAND),
            racks = List(players) { p -> sortRack(tiles.subList(p * HAND, (p + 1) * HAND), false) },
            opened = List(players) { false }, starter = starter, oneRow = oneRow,
        )
    }

    /** Alle Steine genau einmal vorhanden? */
    fun complete(st: RummyState): Boolean {
        val all = st.pool + st.racks.flatten() + st.table.flatten()
        return all.size == TILES && all.toSet() == (0 until TILES).toSet()
    }

    // ------------------------------------------------------------------ Zug prüfen

    /**
     * Prüft einen Zug von Spieler [who]: neuer Tisch [table], neue Hand [rack].
     * Liefert null (in Ordnung) oder einen Hinweis für die Anzeige.
     */
    fun checkTurn(st: RummyState, who: Int, table: List<List<Int>>, rack: List<Int>): String? {
        val old = st.racks.getOrNull(who) ?: return "Ungültiger Spieler."
        if (!old.containsAll(rack) || rack.toSet().size != rack.size) return "Ungültige Hand."
        val played = old.filter { it !in rack.toSet() }
        if (played.isEmpty()) return "Lege mindestens einen eigenen Stein – oder ziehe einen Stein."
        val newTiles = table.flatten()
        if (newTiles.size != newTiles.toSet().size || newTiles.toSet() != (st.table.flatten() + played).toSet()) return "Steine fehlen oder sind doppelt."
        table.firstOrNull { !valid(it) }?.let { bad ->
            return if (bad.size < 3) "Jede Reihe braucht mindestens 3 Steine." else "Diese Reihe passt nicht: ${bad.joinToString(" ") { label(it) }}"
        }
        if (!st.opened.getOrElse(who) { false }) {
            // 0.16.7: Die ersten 30 Punkte nur aus eigenen Reihen ohne Joker. 0.19.7: Liegen sie, darf man im selben Zug
            // auch die Reihen auf dem Tisch benutzen und umbauen. Am Ende zählt deshalb, ob aus den gelegten eigenen
            // Steinen 30 Punkte ohne Joker gelegt werden konnten – nicht, ob diese Reihen noch unverändert daliegen.
            val points = openingValue(played, table, st.oneRow)
            if (points < OPEN) return if (st.oneRow) "Fürs erste Auslegen brauchst du eine einzelne Reihe mit $OPEN Punkten ohne Joker (deine beste hat $points)." else if (played.any(::isJoker))
                "Fürs erste Auslegen brauchst du $OPEN Punkte aus eigenen Reihen ohne Joker (jetzt $points). Reihen mit Joker zählen nicht dazu."
                else "Fürs erste Auslegen brauchst du $OPEN Punkte aus eigenen Steinen (jetzt $points)."
        }
        return null
    }

    /** 0.21.0: Zwischenstand von [caller] prüfen: am Zug, passender Stand, alle Tisch-Steine noch da, Neues nur von der eigenen Ablage. */
    fun cleanLive(g: GameData, live: RummyLive, caller: String): RummyLive? {
        val s = g.rummy ?: return null
        if (g.finished || s.over || g.current != caller || live.moves != g.moves) return null
        val own = s.racks.getOrNull(g.turn) ?: return null
        val now = live.table.flatten()
        val before = s.table.flatten().toSet()
        if (now.toSet().size != now.size || !now.containsAll(before) || (now - before).any { it !in own }) return null
        return live.copy(table = live.table.filter { it.isNotEmpty() }, rack = own.size - (now.size - before.size))
    }

    /** Punkte fürs erste Auslegen: nur neue Reihen ohne Joker zählen (0.18.2). */
    fun openingPoints(fresh: List<List<Int>>) = fresh.filter { m -> m.none(::isJoker) }.sumOf { meldValue(it) ?: 0 }

    /** 0.19.7: Punkte fürs erste Auslegen, die in den gelegten eigenen Steinen [played] stecken (auch nach einem Umbau). */
    fun openingValue(played: List<Int>, table: List<List<Int>>, oneRow: Boolean = false): Int {
        // 0.27.1: nur die beste einzelne Reihe zählt
        if (oneRow) return bestRow(played)?.let { meldValue(it) } ?: 0
        val own = played.toSet()
        // Reihen, die noch so daliegen, wie sie gelegt wurden
        val laid = openingPoints(table.filter { m -> m.all { it in own } && valid(m) })
        if (laid >= OPEN) return laid
        // Der Computer zieht gleich danach und legt an die neuen Reihen an: zählt der eigene Teil jeder Reihe
        val parts = openingPoints(table.map { m -> m.filter { it in own } }.filter { it.isNotEmpty() && valid(it) })
        if (parts >= OPEN) return parts
        // Sonst die beste Aufteilung suchen; mehrmals, weil es jeden Stein doppelt gibt
        var left = played.filterNot(::isJoker); var sum = 0
        while (left.size >= 3) {
            val best = bestSet(left, 0, byPoints = true)
            if (best.isEmpty()) break
            sum += best.sumOf { meldValue(it)!! }
            left = left - best.flatten().toSet()
        }
        return maxOf(laid, parts, sum)
    }

    /** Wertvollste einzelne Reihe ohne Joker aus [tiles]. */
    private fun bestRow(tiles: List<Int>): List<Int>? = candidates(tiles, 0).maxByOrNull { meldValue(it)!! }

    /** Eigene Reihen fürs erste Auslegen des Computers, oder null, wenn die 30 Punkte nicht reichen. */
    private fun openingRows(rack: List<Int>, oneRow: Boolean, limit: Int = 4000): List<List<Int>>? {
        if (!oneRow) return bestSet(rack, 0, byPoints = true, limit = limit).takeIf { openingPoints(it) >= OPEN }
        val row = bestRow(rack)?.takeIf { meldValue(it)!! >= OPEN } ?: return null
        return listOf(row) + bestSet(rack - row.toSet(), 0, byPoints = true, limit = limit)
    }

    fun label(t: Int) = if (isJoker(t)) "★" else "${COLORS[color(t)].take(2)}${number(t)}"

    // ------------------------------------------------------------------ Spielablauf

    private fun st(g: GameData) = g.rummy

    /** Auslegen. Null = ungültig. Spielt der Computer mit, zieht er gleich danach. */
    fun play(g: GameData, table: List<List<Int>>, rack: List<Int>, names: (String) -> String = { it }, r: Random = Random.Default): GameData? {
        val s = st(g) ?: return null
        if (g.finished || s.over) return null
        val who = g.turn
        if (checkTurn(s, who, table, rack) != null) return null
        val played = s.racks[who].filter { it !in rack.toSet() }
        val ns = applyPlay(s, who, table, rack)
        val text = "${names(g.players[who])} legt ${played.size} ${if (played.size == 1) "Stein" else "Steine"}"
        return afterTurn(g.copy(rummy = ns, moves = g.moves + 1, lastBy = g.current), text, names, r)
    }

    /** Stein ziehen (bei leerem Stapel: passen). */
    fun draw(g: GameData, names: (String) -> String = { it }, r: Random = Random.Default): GameData? {
        val s = st(g) ?: return null
        if (g.finished || s.over) return null
        val who = g.turn
        val (ns, text) = applyDraw(s, who, names(g.players[who]))
        return afterTurn(g.copy(rummy = ns, moves = g.moves + 1, lastBy = g.current), text, names, r)
    }

    /** Nächste Runde geben. */
    fun nextRound(g: GameData, seed: Int, names: (String) -> String = { it }, r: Random = Random.Default): GameData? {
        val s = st(g) ?: return null
        if (g.finished || !s.over) return null
        val starter = (s.starter + 1) % g.players.size
        val ns = deal(g.players.size, starter, seed, s.oneRow)
        val base = g.copy(rummy = ns, round = g.round + 1, turn = starter, moves = g.moves + 1, lastBy = g.current)
        return runCpu(base, "Runde ${g.round + 1} beginnt", names, r)
    }

    private fun applyPlay(s: RummyState, who: Int, table: List<List<Int>>, rack: List<Int>): RummyState {
        val played = s.racks[who].filter { it !in rack.toSet() }
        val ns = s.copy(
            table = table.map { if (valid(it) && (it == arrange(it, low = true) || it == arrange(it))) it else arrange(it) }, racks = s.racks.toMutableList().also { it[who] = rack },
            opened = s.opened.toMutableList().also { it[who] = true }, passes = 0, last = played,
            drawn = withDrawn(s, who, -1),
        )
        return if (rack.isEmpty()) ns.copy(winner = who) else ns
    }

    private fun withDrawn(s: RummyState, who: Int, t: Int): List<Int> =
        List(s.racks.size) { i -> if (i == who) t else s.drawn.getOrElse(i) { -1 } }

    private fun applyDraw(s: RummyState, who: Int, name: String): Pair<RummyState, String> {
        if (s.pool.isNotEmpty()) {
            val t = s.pool.first()
            return s.copy(pool = s.pool.drop(1), racks = s.racks.toMutableList().also { it[who] = it[who] + t }, passes = 0, last = emptyList(),
                drawn = withDrawn(s, who, t)) to "$name zieht einen Stein"
        }
        val ns = s.copy(passes = s.passes + 1, last = emptyList())
        if (ns.passes < s.racks.size) return ns to "$name passt"
        // Alle haben gepasst: wenigste Punkte auf der Hand gewinnt
        val values = s.racks.map(::handValue)
        val best = values.min()
        return ns.copy(winner = if (values.count { it == best } > 1) -1 else values.indexOf(best)) to "$name passt"
    }

    /** Nach einem Zug: Rundenende auswerten, sonst weiter zum Nächsten (Computer zieht sofort). */
    private fun afterTurn(g: GameData, text: String, names: (String) -> String, r: Random): GameData {
        val s = g.rummy!!
        if (s.over) return endRound(g, text, names)
        return runCpu(g.copy(turn = (g.turn + 1) % g.players.size), text, names, r)
    }

    private fun runCpu(g0: GameData, text0: String, names: (String) -> String, r: Random): GameData {
        var g = g0; var text = text0
        var guard = 0
        while (g.players[g.turn] == Board.CPU && guard++ < MAX_PLAYERS) {
            val s = g.rummy!!
            val who = g.turn
            val m = cpuTurn(s, who, g.level, r)
            val (ns, t) = if (m == null) applyDraw(s, who, names(Board.CPU))
            else applyPlay(s, who, m.first, m.second) to "${names(Board.CPU)} legt ${s.racks[who].size - m.second.size} ${if (s.racks[who].size - m.second.size == 1) "Stein" else "Steine"}${if (rebuilt(s.table, m.first)) " und baut den Tisch um" else ""}"
            text = "$text · $t"
            g = g.copy(rummy = ns)
            if (ns.over) return endRound(g, text, names)
            g = g.copy(turn = (who + 1) % g.players.size)
        }
        return g.copy(lastMove = text)
    }

    private fun endRound(g: GameData, text: String, names: (String) -> String): GameData {
        val s = g.rummy!!
        val w = s.winner ?: return g
        val values = s.racks.map(::handValue)
        val gain = List(g.players.size) { i -> if (i == w) values.indices.filter { it != w }.sumOf { values[it] - values[w] } else 0 }
        var scores = g.scores
        if (w >= 0) scores = scores + (g.players[w] to g.score(g.players[w]) + gain[w])
        val result = if (w >= 0) "🏆 ${names(g.players[w])} gewinnt Runde ${g.round} (+${gain[w]})" else "Runde ${g.round}: unentschieden"
        val done = g.round >= g.rounds
        // Die nächste Runde startet ein Mensch: wer als Nächstes beginnt, sonst der Mensch danach
        val next = (1..g.players.size).map { (s.starter + it) % g.players.size }.first { g.players[it] != Board.CPU }
        return g.copy(rummy = s.copy(gain = gain), scores = scores, finished = done, lastMove = "$text · $result", turn = if (done) g.turn else next)
    }

    // ------------------------------------------------------------------ Server

    /** Server-Prüfung eines neuen Stands (Steine vollständig, Tisch gültig, fremde Hände unverändert). */
    fun check(old: GameData, new: GameData, caller: String, admin: Boolean): String? {
        val os = old.rummy ?: return "bad_board"
        val ns = new.rummy ?: return "bad_board"
        if (new.players != old.players) return "bad_players"
        if (ns.oneRow != os.oneRow) return "bad_move"
        if (ns.racks.size != new.players.size || ns.opened.size != new.players.size) return "bad_board"
        if (os == ns) {
            if (new.scores != old.scores || new.round != old.round) return "bad_move"
            if (new.finished && !old.finished && !admin) return "not_admin"
            return null
        }
        if (caller != old.current) return "not_your_turn"
        if (!complete(ns)) return "bad_move"
        if (ns.table.any { !valid(it) }) return "bad_move"
        if (new.scores.any { (k, v) -> v < old.score(k) }) return "bad_move"
        if (new.round == old.round + 1) {
            if (!os.over || ns.table.isNotEmpty()) return "bad_move"
            return null
        }
        if (new.round != old.round || os.over) return "bad_move"
        // Hände anderer Menschen bleiben gleich
        old.players.forEachIndexed { i, p -> if (p != caller && p != Board.CPU && ns.racks[i] != os.racks[i]) return "bad_move" }
        // Der Stapel wird nur von vorn abgetragen
        if (ns.pool != os.pool.takeLast(ns.pool.size)) return "bad_move"
        // 0.16.7: Erstauslage des Ziehenden: 30 Punkte ohne Joker; 0.18.2: weitere eigene Reihen mit Joker dürfen dazu
        val me = old.players.indexOf(caller)
        if (me >= 0 && !os.opened.getOrElse(me) { false }) {
            // 0.19.7: … und nach diesen 30 Punkten darf der Tisch schon im selben Zug umgebaut werden
            val played = os.racks[me].filter { it !in ns.racks[me].toSet() }
            if (played.isNotEmpty() && openingValue(played, ns.table, os.oneRow) < OPEN) return "bad_move"
        }
        return null
    }

    fun validStart(g: GameData): Boolean {
        val s = g.rummy ?: return false
        return g.players.size in MIN_PLAYERS..MAX_PLAYERS && g.players.count { it == Board.CPU } <= 1 && g.players[0] != Board.CPU &&
            complete(s) && s.table.isEmpty() && s.racks.size == g.players.size && s.racks.all { it.size == HAND } && !s.over
    }

    // ------------------------------------------------------------------ Computer

    /** Alle möglichen Reihen aus [tiles] (je Zahl/Farbe ein Stein), mit höchstens [maxJokers] Jokern. */
    fun candidates(tiles: List<Int>, maxJokers: Int): List<List<Int>> {
        val jokers = tiles.filter(::isJoker).take(maxJokers)
        val real = tiles.filterNot(::isJoker)
        val out = mutableListOf<List<Int>>()
        for (c in 0..3) {
            val byNum = real.filter { color(it) == c }.groupBy(::number).mapValues { it.value.first() }
            for (s in 1..11) {
                var missing = 0
                for (e in s..13) {
                    if (e !in byNum) missing++
                    if (missing > jokers.size) break
                    if (e - s >= 2) {
                        val reals = (s..e).mapNotNull { byNum[it] }
                        if (reals.isNotEmpty()) out += reals + jokers.take(missing)
                    }
                }
            }
        }
        for (n in 1..13) {
            val byColor = real.filter { number(it) == n }.groupBy(::color).mapValues { it.value.first() }.values.toList()
            if (byColor.size >= 3) {
                out += byColor
                if (byColor.size == 4) byColor.forEach { skip -> out += byColor - skip }
            }
            for (j in 1..jokers.size) {
                if (byColor.size + j in 3..4 && byColor.size >= 1) out += byColor.take(4 - j) + jokers.take(j)
            }
        }
        return out.filter(::valid).distinctBy { it.toSet() }
    }

    /** Beste Auswahl sich nicht überschneidender Reihen (nach Punkten oder Steinzahl). */
    fun bestSet(tiles: List<Int>, maxJokers: Int, byPoints: Boolean, limit: Int = 4000): List<List<Int>> {
        val cands = candidates(tiles, maxJokers).sortedByDescending { if (byPoints) meldValue(it)!! else it.size }
        var best = emptyList<List<Int>>(); var bestScore = 0; var nodes = 0
        fun score(set: List<List<Int>>) = if (byPoints) set.sumOf { meldValue(it)!! } else set.sumOf { it.size } * 100 + set.sumOf { meldValue(it)!! }
        fun dfs(start: Int, used: Set<Int>, chosen: List<List<Int>>) {
            if (++nodes > limit) return
            val sc = score(chosen)
            if (sc > bestScore) { bestScore = sc; best = chosen }
            for (i in start until cands.size) {
                val m = cands[i]
                if (m.any { it in used }) continue
                dfs(i + 1, used + m, chosen + listOf(m))
            }
        }
        dfs(0, emptySet(), emptyList())
        return best
    }

    /**
     * 0.27.0: „Schwer“ baut den ganzen Tisch um: nimmt Steine und Joker aus fremden Reihen und bildet daraus neue.
     * Beim ersten Auslegen zuerst die 30 Punkte aus eigenen Steinen, danach darf auch hier umgebaut werden (0.19.7).
     */
    private fun hardTurn(s: RummyState, who: Int, opened: Boolean): Pair<List<List<Int>>, List<Int>>? {
        val rack = s.racks[who]
        val own = if (opened) emptyList() else openingRows(rack, s.oneRow) ?: return null
        val left = rack - own.flatten().toSet()
        // Ein Joker auf der Hand wird aufgespart, solange niemand fast fertig ist
        val hurry = s.pool.isEmpty() || s.racks.withIndex().any { (i, l) -> i != who && l.size <= 4 }
        val b = RummySolver.best(s.table + own, left, jokerCost = if (hurry) -100 else 150)
        fun turn(table: List<List<Int>>, rest: List<Int>) = (table to sortRack(rest, false)).takeIf { checkTurn(s, who, table, rest) == null }
        return b?.let { turn(it.table, left - it.used) } ?: if (own.isEmpty()) null else turn(s.table + own, left)
    }

    /** Hat [table] Steine aus früheren Reihen herausgenommen? */
    fun rebuilt(old: List<List<Int>>, table: List<List<Int>>) = old.any { m -> table.none { it.containsAll(m) } }

    /** Zug des Computers: neuer Tisch und Hand, oder null = ziehen. */
    fun cpuTurn(s: RummyState, who: Int, level: GameLevel, r: Random = Random.Default): Pair<List<List<Int>>, List<Int>>? {
        val rack = s.racks[who]
        if (level == GameLevel.EASY && r.nextInt(100) < 25) return null
        val opened = s.opened.getOrElse(who) { false }
        if (level == GameLevel.HARD) hardTurn(s, who, opened)?.let { return it }
        val jokers = if (level == GameLevel.EASY || !opened) 0 else 2   // Erstauslage ohne Joker (0.16.7)
        val limit = if (level == GameLevel.EASY) 60 else 4000
        val melds = if (opened) bestSet(rack, jokers, byPoints = false, limit = limit) else openingRows(rack, s.oneRow, limit) ?: return null
        var table = s.table + melds
        var left = rack.filter { t -> melds.none { t in it } }
        // Anlegen an Reihen auf dem Tisch (nicht auf Leicht; beim ersten Auslegen erst nach den 30 Punkten, 0.16.9)
        if (level != GameLevel.EASY) {
            var changed = true
            while (changed) {
                changed = false
                for (t in left.sortedBy { if (isJoker(it)) 1 else 0 }) {
                    // Joker nur anlegen, wenn er der letzte Stein ist (Schwer) bzw. immer (Mittel)
                    if (isJoker(t) && level == GameLevel.HARD && left.size > 1) continue
                    if (isJoker(t) && !opened) continue   // erster Zug: keine Joker
                    // Nur an Reihen, die schon vor dem Zug lagen oder eigene neue sind (kein Umbauen nötig)
                    val i = table.indexOfFirst { valid(it + t) }
                    if (i >= 0) { table = table.toMutableList().also { it[i] = arrange(it[i] + t) }; left = left - t; changed = true; break }
                }
            }
        }
        if (left.size == rack.size) return null
        if (melds.isEmpty() && !opened) return null
        return table.map(::arrange) to sortRack(left, false)
    }
}
