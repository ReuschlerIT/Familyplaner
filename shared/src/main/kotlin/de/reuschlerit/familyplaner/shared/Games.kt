package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import kotlin.math.ceil
import kotlin.random.Random

// ============================================================================
// Familienspiele: Quiz, Strichmännchen (Wörter raten) und die Familieninsel.
// Alle Spieler sind reihum am Zug. Der Spielstand ist ein Datensatz (RecordTypes.GAME);
// der Server lässt nur den Spieler schreiben, der am Zug ist.
// ============================================================================

@Serializable
enum class GameKind(val title: String, val emoji: String, val description: String) {
    QUIZ("Familien-Quiz", "❓", "Reihum Fragen beantworten – jede Runde wählt ein anderer die Kategorie."),
    WORDS("Strichmännchen", "✏️", "Buchstaben raten, bevor das Strichmännchen fertig ist. Wer richtig rät, bleibt dran."),
    ISLAND("Familieninsel", "🏝️", "Gemeinsam eine Insel aufbauen: sammeln, basteln, bauen, Tiere halten. Ohne Gewinner."),
    TICTACTOE("Tic-Tac-Toe", "⭕", "Zu zweit auf 3 × 3 Feldern: Wer zuerst drei in einer Reihe hat, gewinnt die Runde."),
    CONNECT4("Vier in einer Reihe", "🔴", "Steine in Spalten fallen lassen: Wer zuerst vier verbindet, gewinnt die Runde."),
}

@Serializable
enum class GameLevel(val label: String) { EASY("Leicht"), MEDIUM("Mittel"), HARD("Schwer") }

@Serializable
data class GameData(
    val kind: GameKind,
    val title: String = "",
    val level: GameLevel = GameLevel.MEDIUM,
    /** Mitglieder in Spielreihenfolge. */
    val players: List<String>,
    /** Index in [players]: wer ist am Zug. */
    val turn: Int = 0,
    val round: Int = 1,
    /** Anzahl Runden (Quiz, Strichmännchen); 0 = endlos (Insel). */
    val rounds: Int = 5,
    val finished: Boolean = false,
    val scores: Map<String, Int> = emptyMap(),
    /** Zählt jeden Zug; der Server verlangt genau +1 (verhindert, dass ein alter Stand einen neueren überschreibt). */
    val moves: Int = 0,
    val lastMove: String? = null,
    val lastBy: String? = null,
    val createdBy: String? = null,
    val quiz: QuizState? = null,
    val words: WordsState? = null,
    val island: IslandState? = null,
    /** Tic-Tac-Toe und Vier in einer Reihe. */
    val board: BoardState? = null,
) {
    val current: String? get() = players.getOrNull(turn)
    fun score(member: String) = scores[member] ?: 0
}

object Games {
    const val MAX_PLAYERS = 8

    fun new(kind: GameKind, players: List<String>, level: GameLevel, rounds: Int, createdBy: String, seed: Int = Random.nextInt()): GameData {
        val p = players.distinct().take(if (Board.isBoard(kind)) 2 else MAX_PLAYERS)
        return GameData(
            kind = kind, title = kind.title, level = level, players = p,
            rounds = if (kind == GameKind.ISLAND) 0 else rounds.coerceIn(1, 20),
            board = if (Board.isBoard(kind)) Board.create(kind) else null,
            scores = p.associateWith { 0 }, createdBy = createdBy,
            quiz = if (kind == GameKind.QUIZ) QuizState() else null,
            words = if (kind == GameKind.WORDS) WordsState() else null,
            island = if (kind == GameKind.ISLAND) Island.create(seed, level) else null,
        )
    }

    /** Nächster Spieler (optional einen überspringen, z. B. wer das Wort ausgedacht hat). Am Ende der Reihe beginnt eine neue Runde. */
    fun advance(g: GameData, skip: String? = null): GameData {
        if (g.kind == GameKind.QUIZ) return advanceQuiz(g, skip)
        var turn = g.turn
        var round = g.round
        var wrapped = false
        repeat(g.players.size) {
            turn = (turn + 1) % g.players.size
            if (turn == 0) { round++; wrapped = true }
            if (g.players[turn] != skip || g.players.size == 1) return finishIfDone(g.copy(turn = turn, round = round), wrapped)
        }
        return finishIfDone(g.copy(turn = turn, round = round), wrapped)
    }

    /**
     * 0.16.2: Im Quiz beginnt jede Runde ein anderer Spieler (reihum) und wählt die Kategorie.
     * Runde 1 beginnt Spieler 1, Runde 2 Spieler 2 usw.; die Runde endet, wenn alle einmal dran waren.
     */
    private fun advanceQuiz(g: GameData, skip: String?): GameData {
        val n = g.players.size
        var turn = g.turn
        var round = g.round
        var wrapped = false
        repeat(n) {
            val next = (turn + 1) % n
            if (next == Quiz.starter(round, n)) { round++; wrapped = true; turn = Quiz.starter(round, n) } else turn = next
            if (g.players[turn] != skip || n == 1) return finishIfDone(g.copy(turn = turn, round = round), wrapped)
        }
        return finishIfDone(g.copy(turn = turn, round = round), wrapped)
    }

    private fun finishIfDone(g: GameData, wrapped: Boolean): GameData =
        if (g.kind == GameKind.QUIZ && g.rounds > 0 && g.round > g.rounds) g.copy(finished = true, round = g.rounds) else g

    fun addScore(g: GameData, member: String, points: Int) = g.copy(scores = g.scores + (member to g.score(member) + points))

    /** Rangliste (höchste Punkte zuerst). */
    fun ranking(g: GameData): List<Pair<String, Int>> = g.players.map { it to g.score(it) }.sortedByDescending { it.second }

    /**
     * Prüft einen Zug (Server). Liefert einen Fehlercode oder null.
     * [admin]: Ersteller, Eltern oder wenn der Spieler am Zug lange nicht gespielt hat – darf überspringen und beenden.
     */
    fun validate(old: GameData?, new: GameData, caller: String, admin: Boolean): String? {
        if (new.players.isEmpty() || new.players.size > MAX_PLAYERS || new.players.distinct().size != new.players.size) return "bad_players"
        if (new.turn !in new.players.indices) return "bad_turn"
        if (new.scores.keys.any { it !in new.players }) return "bad_scores"
        if (new.title.length > 60) return "bad_title"
        val humans = new.players.filter { it != Board.CPU }
        if (humans.isEmpty()) return "bad_players"
        if (Board.isBoard(new.kind)) {
            if (new.players.size != 2) return "bad_players"
            if (new.board == null) return "bad_board"
        } else if (Board.CPU in new.players) return "bad_players"
        if (old == null) {
            if (caller !in new.players && !admin) return "not_player"
            if (new.moves != 0 || new.finished) return "bad_start"
            if (new.scores.values.any { it != 0 }) return "bad_start"
            if (Board.isBoard(new.kind) && (new.board != Board.create(new.kind) || new.players[0] == Board.CPU)) return "bad_start"
            return null
        }
        if (old.kind != new.kind) return "bad_kind"
        if (new.moves != old.moves + 1) return "stale"
        if (old.finished && !admin) return "finished"
        if (old.players != new.players && !admin) return "not_admin"
        if (caller != old.current && !admin) return "not_your_turn"
        if (Board.isBoard(new.kind)) return Board.check(old, new, caller, admin)
        return null
    }
}

// ============================================================================ Quiz

@Serializable
data class QuizQuestion(val id: Int, val cat: String, val level: Int, val q: String, val a: List<String>, val correct: Int = 0)

@Serializable
data class QuizState(
    /** Kategorie und Fragen der laufenden Runde – alle Spieler bekommen dieselben Fragen. */
    val category: String? = null,
    val questions: List<QuizQuestion> = emptyList(),
    val used: List<Int> = emptyList(),
    /** Punkte je Frage der letzten Antworten, je Spieler (für die Anzeige „wer hatte was richtig“). */
    val results: Map<String, List<Int>> = emptyMap(),
)

object Quiz {
    const val PER_ROUND = 3
    const val MATH = "Rechnen"

    fun seconds(level: GameLevel) = when (level) { GameLevel.EASY -> 25; GameLevel.MEDIUM -> 20; GameLevel.HARD -> 15 }
    fun basePoints(level: GameLevel) = when (level) { GameLevel.EASY -> 10; GameLevel.MEDIUM -> 15; GameLevel.HARD -> 20 }

    /** Punkte für eine Antwort: Grundpunkte plus bis zu 5 Punkte für Schnelligkeit. */
    fun points(level: GameLevel, correct: Boolean, secondsLeft: Int): Int =
        if (!correct) 0 else basePoints(level) + ceil(secondsLeft.coerceIn(0, seconds(level)) * 5.0 / seconds(level)).toInt()

    /** Wer Runde [round] beginnt und die Kategorie wählt (reihum, 0.16.2). */
    fun starter(round: Int, players: Int): Int = if (players <= 0) 0 else Math.floorMod(round - 1, players)

    fun categories(): List<String> = (QuizBank.questions.map { it.cat }.distinct() + MATH)

    /** Drei Kategorien zur Auswahl (je Runde anders). */
    fun offer(seed: Int): List<String> = categories().shuffled(Random(seed)).take(3)

    private fun levels(level: GameLevel): List<Int> = when (level) { GameLevel.EASY -> listOf(1); GameLevel.MEDIUM -> listOf(2, 1); GameLevel.HARD -> listOf(3, 2) }

    /** Fragen einer Kategorie: zuerst passende Schwierigkeit und noch nicht gestellte. */
    fun pick(category: String, level: GameLevel, used: List<Int>, seed: Int): List<QuizQuestion> {
        if (category == MATH) return List(PER_ROUND) { mathQuestion(level, Random(seed * 31 + it)) }
        val r = Random(seed)
        val pool = QuizBank.questions.filter { it.cat == category }
        val wanted = levels(level)
        val ordered = wanted.flatMap { lv -> pool.filter { it.level == lv && it.id !in used }.shuffled(r) } +
            pool.filter { it.level !in wanted && it.id !in used }.shuffled(r) +
            pool.filter { it.id in used }.shuffled(r)
        return ordered.take(PER_ROUND)
    }

    fun mathQuestion(level: GameLevel, r: Random): QuizQuestion {
        val (q, ans) = when (level) {
            GameLevel.EASY -> { val a = r.nextInt(1, 11); val b = r.nextInt(1, 11); if (r.nextBoolean()) "$a + $b" to a + b else { val x = maxOf(a, b); val y = minOf(a, b); "$x − $y" to x - y } }
            GameLevel.MEDIUM -> when (r.nextInt(3)) {
                0 -> { val a = r.nextInt(2, 11); val b = r.nextInt(2, 11); "$a × $b" to a * b }
                1 -> { val a = r.nextInt(20, 100); val b = r.nextInt(10, 60); "$a + $b" to a + b }
                else -> { val b = r.nextInt(2, 10); val x = r.nextInt(2, 11); "${b * x} : $b" to x }
            }
            GameLevel.HARD -> when (r.nextInt(3)) {
                0 -> { val a = r.nextInt(11, 26); val b = r.nextInt(3, 13); "$a × $b" to a * b }
                1 -> { val a = r.nextInt(2, 10); val b = r.nextInt(2, 10); val c = r.nextInt(2, 20); "$a × $b + $c" to a * b + c }
                else -> { val p = listOf(10, 20, 25, 50).random(r); val v = listOf(40, 60, 80, 120, 200, 300).random(r); "$p % von $v" to v * p / 100 }
            }
        }
        val wrong = mutableSetOf<Int>()
        while (wrong.size < 3) { val d = r.nextInt(-10, 11); if (d != 0 && ans + d >= 0) wrong += ans + d }
        return QuizQuestion(-1, MATH, 0, "Wie viel ist $q?", listOf(ans.toString()) + wrong.map { it.toString() })
    }

    /** Antwortreihenfolge für die Anzeige (für alle gleich, aber nicht immer A richtig). */
    fun shuffledAnswers(q: QuizQuestion, salt: Int): List<Pair<Int, String>> =
        q.a.mapIndexed { i, s -> i to s }.shuffled(Random(q.q.hashCode() * 31 + salt))

    /**
     * Der Spieler am Zug hat die Fragen der Runde beantwortet ([pointsPerQuestion]).
     * Wählt er als Erster der Runde eine Kategorie, übergibt er [category] und [questions].
     */
    fun submit(g: GameData, member: String, category: String?, questions: List<QuizQuestion>?, pointsPerQuestion: List<Int>, memberName: String): GameData {
        val st = g.quiz ?: QuizState()
        val qs = st.questions.ifEmpty { questions.orEmpty() }
        val total = pointsPerQuestion.sum()
        val correct = pointsPerQuestion.count { it > 0 }
        val lastOfRound = (g.turn + 1) % g.players.size == starter(g.round, g.players.size)
        val newState = st.copy(
            category = if (lastOfRound) null else (st.category ?: category),
            questions = if (lastOfRound) emptyList() else qs,
            used = (st.used + qs.map { it.id }.filter { it >= 0 }).distinct().takeLast(400),
            results = (if (g.turn == starter(g.round, g.players.size)) emptyMap() else st.results) + (member to pointsPerQuestion),
        )
        val scored = Games.addScore(g, member, total)
        return Games.advance(scored.copy(quiz = newState, moves = g.moves + 1, lastBy = member,
            lastMove = "$memberName: $correct von ${qs.size} richtig (+$total)"))
    }
}

// ============================================================================ Strichmännchen

@Serializable
data class WordsState(
    val word: String = "",
    val hint: String = "",
    val guessed: String = "",
    val wrong: Int = 0,
    /** Wer sich das Wort ausgedacht hat (rät in dieser Runde nicht mit). */
    val setter: String? = null,
    val solvedBy: String? = null,
    val over: Boolean = false,
)

object Words {
    val LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÜ"

    fun maxWrong(level: GameLevel) = when (level) { GameLevel.EASY -> 10; GameLevel.MEDIUM -> 8; GameLevel.HARD -> 6 }
    private fun letterPoints(level: GameLevel) = when (level) { GameLevel.EASY -> 3; GameLevel.MEDIUM -> 4; GameLevel.HARD -> 5 }

    fun normalize(word: String): String = word.trim().uppercase().replace("ß", "SS")

    /** Eigenes Wort: 3–20 Buchstaben, nur A–Z und Umlaute. */
    fun validWord(word: String): Boolean = normalize(word).let { w -> w.length in 3..20 && w.all { it in LETTERS } }

    fun randomWord(level: GameLevel, seed: Int): Pair<String, String> {
        val pool = WordBank.words.filter { it.level == when (level) { GameLevel.EASY -> 1; GameLevel.MEDIUM -> 2; GameLevel.HARD -> 3 } }
        val w = pool.random(Random(seed))
        return normalize(w.word) to w.hint
    }

    fun revealed(st: WordsState): String = st.word.map { if (it in st.guessed || st.over) it else '_' }.joinToString("")
    fun solved(st: WordsState): Boolean = st.word.isNotEmpty() && st.word.all { it in st.guessed }

    /** Neue Runde: Zufallswort oder eigenes Wort ([own], dann ist der Spieler Wortgeber und gibt den Zug weiter). */
    fun startRound(g: GameData, member: String, own: Pair<String, String>?, memberName: String, seed: Int): GameData {
        val prev = g.words ?: WordsState()
        val newRound = prev.over
        val base = g.copy(round = if (newRound) g.round + 1 else g.round)
        if (own != null && g.players.size > 1) {
            val st = WordsState(word = normalize(own.first), hint = own.second.trim().take(40), setter = member)
            return Games.advance(base.copy(words = st, moves = g.moves + 1, lastBy = member, lastMove = "$memberName hat sich ein Wort ausgedacht"), skip = member).copy(round = base.round)
        }
        val (w, hint) = randomWord(g.level, seed)
        return base.copy(words = WordsState(word = w, hint = hint), moves = g.moves + 1, lastBy = member, lastMove = "Neues Wort: ${w.length} Buchstaben")
    }

    /** Buchstabe oder ganzes Wort raten. */
    fun guess(g: GameData, member: String, guess: String, memberName: String): GameData {
        val st = g.words ?: return g
        if (st.over || st.word.isEmpty()) return g
        val text = normalize(guess)
        var scored = g
        var next: WordsState
        val move: String
        // 0.16.1: Wer richtig rät, bleibt dran – erst ein Fehler gibt den Zug weiter
        var hit = false
        if (text.length == 1) {
            val c = text[0]
            if (c !in LETTERS || c in st.guessed) return g
            val hits = st.word.count { it == c }
            next = st.copy(guessed = st.guessed + c, wrong = st.wrong + if (hits == 0) 1 else 0)
            if (hits > 0) scored = Games.addScore(scored, member, hits * letterPoints(g.level))
            hit = hits > 0
            move = if (hits > 0) "$memberName: „$c“ kommt ${hits}× vor (+${hits * letterPoints(g.level)})" else "$memberName: „$c“ ist nicht drin"
        } else if (text == st.word) {
            val hidden = st.word.count { it !in st.guessed }
            next = st.copy(guessed = st.guessed + st.word.toSet().joinToString(""))
            scored = Games.addScore(scored, member, 10 + hidden * 2)
            move = "$memberName hat das Wort erraten! (+${10 + hidden * 2})"
        } else {
            next = st.copy(wrong = st.wrong + 1)
            move = "$memberName: „${text.take(20)}“ ist es nicht"
        }
        if (solved(next)) {
            val bonus = if (text.length == 1) 10 else 0
            if (bonus > 0) scored = Games.addScore(scored, member, bonus)
            next = next.copy(solvedBy = member, over = true)
        } else if (next.wrong >= maxWrong(g.level)) {
            next = next.copy(over = true)
            next.setter?.let { scored = Games.addScore(scored, it, 15) }
        }
        var out = scored.copy(words = next, moves = g.moves + 1, lastBy = member, lastMove = move)
        if (next.over && out.round >= out.rounds) return out.copy(finished = true)
        if (hit && !next.over) return out
        out = Games.advance(out, skip = next.setter.takeIf { !next.over })
        return out.copy(round = g.round)
    }
}

// ============================================================================ Familieninsel

@Serializable
data class IslandState(
    val seed: Int,
    val size: Int = 9,
    /** Ein Zeichen je Feld: W Wasser, S Strand, P Palme, G Wiese, F Wald, R Fels, B Beerenstrauch, C Lehm. */
    val tiles: String,
    val buildings: Map<Int, String> = emptyMap(),
    val res: Map<String, Int> = emptyMap(),
    val tools: List<String> = emptyList(),
    /** Tiere je Gebäudefeld. */
    val animals: Map<Int, Int> = emptyMap(),
    /** Felder mit Saat: Feld → Runde der Aussaat. */
    val fields: Map<Int, Int> = emptyMap(),
    /** In dieser Runde schon abgeerntete Felder. */
    val used: List<Int> = emptyList(),
    val age: Int = 0,
    val actionsLeft: Int = 3,
    val log: List<String> = emptyList(),
    val event: String? = null,
)

object Island {
    data class Res(val key: String, val name: String, val emoji: String)
    data class Building(
        val id: String, val name: String, val emoji: String, val age: Int, val cost: Map<String, Int>,
        val on: String = "G", val animal: String? = null, val product: String? = null, val text: String,
    )
    data class Recipe(val id: String, val name: String, val emoji: String, val age: Int, val cost: Map<String, Int>, val gives: Map<String, Int> = emptyMap(), val tool: Boolean = false, val needs: String? = "werkbank", val text: String)
    data class Age(val name: String, val emoji: String, val needs: List<String>, val res: Map<String, Int>)

    val RESOURCES = listOf(
        Res("holz", "Holz", "🪵"), Res("stein", "Stein", "🪨"), Res("fasern", "Fasern", "🌿"), Res("beeren", "Beeren", "🫐"),
        Res("fisch", "Fisch", "🐟"), Res("lehm", "Lehm", "🟤"), Res("seil", "Seil", "🪢"), Res("bretter", "Bretter", "🟫"),
        Res("ziegel", "Ziegel", "🧱"), Res("gemuese", "Gemüse", "🥕"), Res("weizen", "Weizen", "🌾"), Res("mehl", "Mehl", "🥣"),
        Res("brot", "Brot", "🍞"), Res("eier", "Eier", "🥚"), Res("wolle", "Wolle", "🧶"), Res("milch", "Milch", "🥛"),
        Res("honig", "Honig", "🍯"), Res("blumen", "Blumen", "🌷"),
    )
    val RES = RESOURCES.associateBy { it.key }

    val TOOLS = mapOf("axt" to "🪓 Axt", "spitzhacke" to "⛏️ Spitzhacke", "korb" to "🧺 Korb", "angel" to "🎣 Angel", "hacke" to "🔨 Hacke")

    val AGES = listOf(
        Age("Gestrandet", "🏕️", emptyList(), emptyMap()),
        Age("Lager", "⛺", listOf("feuer", "unterstand", "werkbank"), mapOf("beeren" to 5)),
        Age("Dorf", "🛖", listOf("huette", "acker", "brunnen"), mapOf("holz" to 10, "stein" to 8)),
        Age("Bauernhof", "🐄", listOf("huehner", "weide", "haus"), mapOf("gemuese" to 6)),
        Age("Inselstadt", "🏘️", listOf("stall", "muehle", "markt"), mapOf("brot" to 4, "milch" to 4)),
    )

    val BUILDINGS = listOf(
        Building("feuer", "Lagerfeuer", "🔥", 0, mapOf("holz" to 3, "stein" to 1), "GS", text = "Wärme und Licht – der Anfang von allem."),
        Building("unterstand", "Unterstand", "⛺", 0, mapOf("holz" to 4, "fasern" to 3), "GS", text = "Ein Dach über dem Kopf."),
        Building("werkbank", "Werkbank", "🛠️", 0, mapOf("holz" to 4, "stein" to 2), text = "Hier werden Werkzeuge und Seile gebastelt."),
        Building("huette", "Hütte", "🛖", 1, mapOf("holz" to 6, "fasern" to 4, "seil" to 1), text = "Gemütliches Zuhause. +1 Aktion für alle, solange sie steht."),
        Building("acker", "Gemüseacker", "🌱", 1, mapOf("holz" to 2), text = "Säen und nach 2 Runden Gemüse ernten (Hacke nötig)."),
        Building("brunnen", "Brunnen", "⛲", 1, mapOf("stein" to 6, "lehm" to 2), text = "Frisches Wasser – Felder wachsen schneller."),
        Building("steg", "Bootssteg", "⛵", 1, mapOf("holz" to 5, "seil" to 2), "S", product = "fisch", text = "Bringt jede Runde 2 Fisch."),
        Building("huehner", "Hühnerstall", "🐔", 2, mapOf("bretter" to 4, "fasern" to 3), animal = "🐔", product = "eier", text = "Jedes Huhn legt pro Runde ein Ei."),
        Building("weide", "Schafweide", "🐑", 2, mapOf("holz" to 8, "seil" to 2), animal = "🐑", product = "wolle", text = "Schafe geben Wolle."),
        Building("ofen", "Lehmofen", "♨️", 2, mapOf("lehm" to 6, "stein" to 3), "GS", text = "Zum Ziegelbrennen und Brotbacken."),
        Building("haus", "Haus", "🏠", 2, mapOf("ziegel" to 4, "bretter" to 4), text = "Ein richtiges Haus für die Familie."),
        Building("garten", "Blumengarten", "🌷", 2, mapOf("fasern" to 3, "beeren" to 2), product = "blumen", text = "Blumen – und Bienen fühlen sich wohl."),
        Building("stall", "Kuhstall", "🐄", 3, mapOf("bretter" to 6, "ziegel" to 4), animal = "🐄", product = "milch", text = "Kühe geben Milch."),
        Building("feld", "Weizenfeld", "🌾", 3, mapOf("holz" to 2, "seil" to 1), text = "Säen und nach 2 Runden Weizen ernten."),
        Building("muehle", "Windmühle", "⚙️", 3, mapOf("bretter" to 6, "stein" to 6), text = "Mahlt Weizen zu Mehl."),
        Building("bienen", "Bienenstock", "🐝", 3, mapOf("bretter" to 2, "blumen" to 3), animal = "🐝", product = "honig", text = "Bienen machen Honig."),
        Building("schweine", "Schweinekoppel", "🐖", 3, mapOf("bretter" to 4, "seil" to 2), animal = "🐖", product = "gemuese", text = "Glückliche Schweine wühlen Gemüse aus dem Boden."),
        Building("markt", "Marktplatz", "🏪", 3, mapOf("bretter" to 6, "ziegel" to 6), text = "Tauschen: 3 gleiche gegen 1 andere Ware."),
        Building("leuchtturm", "Leuchtturm", "🗼", 4, mapOf("ziegel" to 10, "stein" to 10), "S", text = "Das Wahrzeichen der Insel."),
        Building("schule", "Inselschule", "🏫", 4, mapOf("ziegel" to 8, "bretter" to 8), text = "Hier lernen alle Inselkinder."),
        Building("festplatz", "Festplatz", "🎪", 4, mapOf("bretter" to 6, "wolle" to 4, "blumen" to 4), text = "Für große Inselfeste."),
        Building("hafen", "Hafen", "⚓", 4, mapOf("bretter" to 10, "seil" to 6, "stein" to 6), "S", product = "fisch", text = "Große Boote bringen Fisch."),
    )
    val BUILDING = BUILDINGS.associateBy { it.id }

    val RECIPES = listOf(
        Recipe("seil", "Seil drehen", "🪢", 0, mapOf("fasern" to 3), mapOf("seil" to 1), needs = null, text = "3 Fasern → 1 Seil"),
        Recipe("axt", "Axt", "🪓", 0, mapOf("holz" to 2, "stein" to 2), tool = true, text = "+1 Holz beim Sammeln"),
        Recipe("korb", "Korb", "🧺", 0, mapOf("fasern" to 4), tool = true, text = "+1 Beeren und Fasern"),
        Recipe("spitzhacke", "Spitzhacke", "⛏️", 0, mapOf("holz" to 2, "stein" to 3), tool = true, text = "+1 Stein und Lehm"),
        Recipe("angel", "Angel", "🎣", 0, mapOf("holz" to 2, "seil" to 1), tool = true, text = "Im Wasser fischen"),
        Recipe("hacke", "Hacke", "🔨", 1, mapOf("holz" to 2, "stein" to 1), tool = true, text = "Für den Gemüseacker"),
        Recipe("bretter", "Bretter sägen", "🟫", 1, mapOf("holz" to 3), mapOf("bretter" to 2), text = "3 Holz → 2 Bretter"),
        Recipe("ziegel", "Ziegel brennen", "🧱", 2, mapOf("lehm" to 3), mapOf("ziegel" to 2), needs = "ofen", text = "3 Lehm → 2 Ziegel"),
        Recipe("mehl", "Mehl mahlen", "🥣", 3, mapOf("weizen" to 2), mapOf("mehl" to 2), needs = "muehle", text = "2 Weizen → 2 Mehl"),
        Recipe("brot", "Brot backen", "🍞", 3, mapOf("mehl" to 2, "eier" to 1), mapOf("brot" to 2), needs = "ofen", text = "2 Mehl + 1 Ei → 2 Brot"),
    )
    val RECIPE = RECIPES.associateBy { it.id }

    /** Was ein Feld beim Sammeln bringt. */
    val GATHER = mapOf(
        'F' to mapOf("holz" to 2), 'P' to mapOf("holz" to 1, "fasern" to 1), 'G' to mapOf("fasern" to 2),
        'R' to mapOf("stein" to 2), 'B' to mapOf("beeren" to 2), 'C' to mapOf("lehm" to 2),
    )
    val TILE_NAMES = mapOf('W' to "Wasser", 'S' to "Strand", 'P' to "Palme", 'G' to "Wiese", 'F' to "Wald", 'R' to "Fels", 'B' to "Beerenstrauch", 'C' to "Lehmgrube")

    fun actionsPerTurn(level: GameLevel, s: IslandState? = null): Int =
        (if (level == GameLevel.EASY) 4 else 3) + if (s != null && s.buildings.values.contains("huette")) 1 else 0

    fun cost(base: Map<String, Int>, level: GameLevel): Map<String, Int> = base.mapValues { (_, v) ->
        when (level) { GameLevel.EASY -> ceil(v * 0.75).toInt(); GameLevel.MEDIUM -> v; GameLevel.HARD -> ceil(v * 1.4).toInt() }
    }

    fun has(s: IslandState, cost: Map<String, Int>) = cost.all { (k, v) -> (s.res[k] ?: 0) >= v }
    private fun pay(s: IslandState, cost: Map<String, Int>) = s.copy(res = s.res + cost.mapValues { (k, v) -> (s.res[k] ?: 0) - v })
    private fun gain(s: IslandState, add: Map<String, Int>) = s.copy(res = s.res + add.mapValues { (k, v) -> (s.res[k] ?: 0) + v })
    fun fmt(m: Map<String, Int>) = m.entries.joinToString(" ") { "${it.value} ${RES[it.key]?.emoji ?: it.key}" }

    // ---------------------------------------------------------------- Karte

    fun create(seed: Int, level: GameLevel, size: Int = 9): IslandState {
        val r = Random(seed)
        val c = (size - 1) / 2f
        val sb = StringBuilder()
        for (y in 0 until size) for (x in 0 until size) {
            val d = kotlin.math.sqrt((x - c) * (x - c) + (y - c) * (y - c)) / c
            val n = d + (r.nextFloat() - 0.5f) * 0.25f
            sb.append(when {
                n > 1.02f -> 'W'
                n > 0.82f -> if (r.nextFloat() < 0.3f) 'P' else 'S'
                else -> when (r.nextInt(100)) { in 0..33 -> 'G'; in 34..56 -> 'F'; in 57..69 -> 'R'; in 70..81 -> 'B'; in 82..89 -> 'C'; else -> 'G' }
            })
        }
        // Mindestens je ein Feld jeder Sorte, damit niemand feststeckt
        val tiles = sb.toString().toCharArray()
        val land = tiles.indices.filter { tiles[it] == 'G' }.shuffled(r)
        "FRBC".forEachIndexed { i, ch -> if (ch !in tiles && i < land.size) tiles[land[i]] = ch }
        return IslandState(seed = seed, size = size, tiles = String(tiles), res = mapOf("holz" to 2, "beeren" to 2),
            actionsLeft = actionsPerTurn(level), log = listOf("🏝️ Ihr seid auf einer einsamen Insel gestrandet. Sammelt Holz und Stein für ein Lagerfeuer!"))
    }

    fun neighbors(s: IslandState, i: Int): List<Int> {
        val x = i % s.size; val y = i / s.size
        return listOf(x - 1 to y, x + 1 to y, x to y - 1, x to y + 1).filter { (a, b) -> a in 0 until s.size && b in 0 until s.size }.map { (a, b) -> b * s.size + a }
    }

    fun canPlace(s: IslandState, b: Building, i: Int): Boolean {
        if (i !in s.tiles.indices || s.buildings.containsKey(i)) return false
        val t = s.tiles[i]
        if (t !in b.on) return false
        // Steg, Hafen und Leuchtturm am Wasser
        if (b.id in setOf("steg", "hafen", "leuchtturm") && neighbors(s, i).none { s.tiles[it] == 'W' }) return false
        return true
    }

    // ---------------------------------------------------------------- Aktionen

    class Result(val state: IslandState, val points: Int, val text: String)

    private fun act(s: IslandState, points: Int, text: String) = Result(s.copy(actionsLeft = s.actionsLeft - 1, log = (listOf(text) + s.log).take(40)), points, text)

    fun gather(s: IslandState, i: Int, level: GameLevel, who: String): Result? {
        if (s.actionsLeft <= 0 || i in s.used || s.buildings.containsKey(i)) return null
        val t = s.tiles.getOrNull(i) ?: return null
        val base = if (t == 'W') {
            if ("angel" !in s.tools) return null
            mapOf("fisch" to 2)
        } else GATHER[t] ?: return null
        val bonus = if (level == GameLevel.EASY) 1 else 0
        val add = base.mapValues { (k, v) ->
            v + bonus + when {
                k == "holz" && "axt" in s.tools -> 1
                (k == "stein" || k == "lehm") && "spitzhacke" in s.tools -> 1
                (k == "beeren" || k == "fasern") && "korb" in s.tools -> 1
                else -> 0
            }
        }
        val n = add.values.sum()
        return act(gain(s, add).copy(used = s.used + i), n, "$who sammelt ${fmt(add)} (${TILE_NAMES[t]})")
    }

    fun build(s: IslandState, id: String, i: Int, level: GameLevel, who: String): Result? {
        val b = BUILDING[id] ?: return null
        val c = cost(b.cost, level)
        if (s.actionsLeft <= 0 || b.age > s.age || !has(s, c) || !canPlace(s, b, i)) return null
        if (id == "acker" && "hacke" !in s.tools) return null
        var n = pay(s, c).copy(buildings = s.buildings + (i to id))
        if (b.animal != null) n = n.copy(animals = n.animals + (i to 2))
        val pts = 5 + c.values.sum() / 2
        return act(n, pts, "$who baut ${b.emoji} ${b.name}")
    }

    fun craft(s: IslandState, id: String, level: GameLevel, who: String): Result? {
        val r = RECIPE[id] ?: return null
        val c = cost(r.cost, level)
        if (s.actionsLeft <= 0 || r.age > s.age || !has(s, c)) return null
        if (r.needs != null && r.needs !in s.buildings.values) return null
        if (r.tool && id in s.tools) return null
        var n = pay(s, c)
        n = if (r.tool) n.copy(tools = n.tools + id) else gain(n, r.gives)
        return act(n, 3, "$who bastelt ${r.emoji} ${r.name.removeSuffix(" drehen").removeSuffix(" sägen").removeSuffix(" brennen").removeSuffix(" mahlen").removeSuffix(" backen")}")
    }

    fun growRounds(s: IslandState) = if ("brunnen" in s.buildings.values) 1 else 2

    /** Auf Acker oder Weizenfeld säen bzw. ernten. */
    fun field(s: IslandState, i: Int, round: Int, who: String): Result? {
        if (s.actionsLeft <= 0) return null
        val b = s.buildings[i] ?: return null
        if (b != "acker" && b != "feld") return null
        val planted = s.fields[i]
        if (planted == null) return act(s.copy(fields = s.fields + (i to round)), 1, "$who sät ${if (b == "acker") "Gemüse 🥕" else "Weizen 🌾"}")
        if (round - planted < growRounds(s)) return null
        val crop = if (b == "acker") "gemuese" else "weizen"
        return act(gain(s, mapOf(crop to 4)).copy(fields = s.fields - i), 4, "$who erntet ${fmt(mapOf(crop to 4))}")
    }

    /** Tiere pflegen: füttern lässt die Herde wachsen (höchstens 6). */
    fun care(s: IslandState, i: Int, level: GameLevel, who: String): Result? {
        val b = BUILDING[s.buildings[i] ?: return null] ?: return null
        if (s.actionsLeft <= 0 || b.animal == null || (s.animals[i] ?: 0) >= 6) return null
        val feed = cost(mapOf((if ((s.res["gemuese"] ?: 0) >= 2) "gemuese" else "beeren") to 2), level)
        if (!has(s, feed)) return null
        return act(pay(s, feed).copy(animals = s.animals + (i to (s.animals[i] ?: 0) + 1)), 3, "$who füttert die Tiere – ein neues ${b.animal} ist da!")
    }

    fun trade(s: IslandState, give: String, get: String, who: String): Result? {
        if (s.actionsLeft <= 0 || "markt" !in s.buildings.values || give == get || (s.res[give] ?: 0) < 3 || get !in RES) return null
        return act(gain(pay(s, mapOf(give to 3)), mapOf(get to 1)), 1, "$who tauscht 3 ${RES[give]?.emoji} gegen 1 ${RES[get]?.emoji}")
    }

    fun canAgeUp(s: IslandState, level: GameLevel): Boolean {
        val next = AGES.getOrNull(s.age + 1) ?: return false
        return next.needs.all { it in s.buildings.values } && has(s, cost(next.res, level))
    }

    fun ageUp(s: IslandState, level: GameLevel, who: String): Result? {
        if (!canAgeUp(s, level) || s.actionsLeft <= 0) return null
        val next = AGES[s.age + 1]
        return act(pay(s, cost(next.res, level)).copy(age = s.age + 1), 25, "🎉 $who führt die Insel ins neue Zeitalter: ${next.emoji} ${next.name}!")
    }

    /** Ereignis und Erträge am Ende einer Runde (wenn alle einmal dran waren). */
    fun endOfRound(s: IslandState, round: Int, level: GameLevel): IslandState {
        var n = s.copy(used = emptyList())
        // Tiere und Gebäude liefern
        val produce = mutableMapOf<String, Int>()
        n.buildings.forEach { (i, id) ->
            val b = BUILDING[id] ?: return@forEach
            val p = b.product ?: return@forEach
            val amount = when {
                b.animal != null -> n.animals[i] ?: 0
                id == "garten" -> 1
                else -> 2
            }
            produce[p] = (produce[p] ?: 0) + amount
        }
        if (produce.isNotEmpty()) n = gain(n, produce)
        val r = Random(n.seed * 131 + round)
        val event = when (r.nextInt(10)) {
            0 -> { n = gain(n, mapOf("fisch" to 3)); "🐬 Delfine bringen 3 Fisch!" }
            1 -> { n = n.copy(fields = n.fields.mapValues { it.value - 1 }); "🌧️ Warmer Regen – alle Felder wachsen schneller." }
            2 -> { n = gain(n, mapOf("seil" to 2)); "⛵ Ein Händlerboot schenkt euch 2 Seile." }
            3 -> if (level == GameLevel.HARD) { val h = minOf(3, n.res["holz"] ?: 0); n = n.copy(res = n.res + ("holz" to (n.res["holz"] ?: 0) - h)); "🌬️ Ein Sturm weht $h Holz davon (allen geht es gut)." } else { n = gain(n, mapOf("beeren" to 2)); "☀️ Sonnenschein – die Sträucher tragen 2 Extra-Beeren." }
            4 -> { n = gain(n, mapOf("holz" to 2)); "🌊 Treibholz am Strand: +2 Holz." }
            else -> null
        }
        val lines = listOfNotNull(produce.takeIf { it.isNotEmpty() }?.let { "🌅 Neue Runde – die Insel liefert ${fmt(it)}" }, event)
        return n.copy(event = event, log = (lines.reversed() + n.log).take(40))
    }

    /**
     * Wendet ein Aktionsergebnis an: Punkte, Zugzähler; sind die Aktionen aufgebraucht oder [endTurn], ist der Nächste dran.
     */
    fun apply(g: GameData, member: String, result: Result?, endTurn: Boolean = false): GameData? {
        val s = result?.state ?: g.island ?: return null
        if (result == null && !endTurn) return null
        var out = g.copy(island = s, moves = g.moves + 1, lastBy = member, lastMove = result?.text ?: "Zug beendet")
        if (result != null) out = Games.addScore(out, member, result.points * if (g.level == GameLevel.HARD) 2 else 1)
        if (endTurn || s.actionsLeft <= 0) {
            val next = Games.advance(out)
            var st = next.island!!
            if (next.round != out.round) st = endOfRound(st, next.round, g.level)
            out = next.copy(island = st.copy(actionsLeft = actionsPerTurn(g.level, st)))
        }
        return out
    }
}
