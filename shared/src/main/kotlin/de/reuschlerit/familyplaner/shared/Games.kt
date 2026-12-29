package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import kotlin.math.ceil
import kotlin.random.Random

// ============================================================================
// Familienspiele: Quiz, Strichmännchen (Wörter raten) und Brettspiele (Board.kt, Classic.kt).
// Alle Spieler sind reihum am Zug. Der Spielstand ist ein Datensatz (RecordTypes.GAME);
// der Server lässt nur den Spieler schreiben, der am Zug ist.
// ============================================================================

@Serializable
enum class GameKind(val title: String, val emoji: String, val description: String) {
    QUIZ("Familien-Quiz", "🧠", "Reihum Fragen beantworten – jede Runde wählt ein anderer die Kategorie."),
    WORDS("Strichmännchen", "✏️", "Buchstaben raten, bevor das Strichmännchen fertig ist. Wer richtig rät, bleibt dran."),
    /** 0.16.3 entfernt; bleibt nur, damit alte Spielstände lesbar sind (werden nicht mehr angezeigt). */
    ISLAND("Familieninsel", "🏝️", "Nicht mehr verfügbar."),
    TICTACTOE("Tic-Tac-Toe", "❌", "Zu zweit auf 3 × 3 Feldern: Wer zuerst drei in einer Reihe hat, gewinnt die Runde."),
    CONNECT4("Vier in einer Reihe", "🪙", "Steine in Spalten fallen lassen: Wer zuerst vier verbindet, gewinnt die Runde."),
    MILL("Mühle", "♟️", "Steine setzen und ziehen: Wer drei in einer Reihe hat, nimmt dem anderen einen Stein weg."),
    CHECKERS("Dame", "👑", "Schräg ziehen und über gegnerische Steine springen. Wer die letzte Reihe erreicht, wird Dame."),
    /** 0.16.6 (ältere Apps blenden solche Spiele einfach aus). */
    RUMMY("Zahlen-Rommé", "🃏", "Zahlensteine zu Reihen und Gruppen auslegen. Wer zuerst alle Steine los ist, gewinnt die Runde."),
    /** 0.17.0 */
    SUDOKU("Sudoku", "🧩", "Alle lösen gleichzeitig dasselbe Rätsel – schnell und mit wenigen Fehlern gibt die meisten Punkte."),
    TRUTH("Wahrheit oder Pflicht", "🎭", "Reihum: eine Frage ehrlich beantworten oder eine lustige Aufgabe erfüllen."),
    /** 0.19.0 */
    DICE("Würfelglück", "🎲", "Fünf Würfel, drei Würfe, 13 Felder: Pasch, Full House und Straßen sammeln."),
    /** 0.25.0 */
    DRAW("Malen & Raten", "🎨", "Eine Person malt ein geheimes Wort, alle anderen raten – live oder später."),
    SEA("Schatzsuche auf See", "🚢", "Schiffe und Schatztruhen verstecken und die des anderen finden. Zu zweit oder gegen den Computer."),
    PAIRS("Familien-Paare", "🎴", "Karten aufdecken und Paare finden – mit Standardmotiven oder euren eigenen Fotos."),
    /** 0.26.0 */
    CITY("Stadt, Land, Fluss", "🌍", "Ein Buchstabe, viele Kategorien: Wer findet die besten Wörter, bevor die Zeit um ist?"),
    WORDGRID("Wortsuche", "🔤", "Buchstaben im Raster verbinden und in kurzer Zeit möglichst viele Wörter finden."),
    LUDO("Raus mit dir!", "🎯", "Würfeln, einmal ums Feld laufen und andere rauswerfen. Wer zuerst alle Figuren im Ziel hat, gewinnt."),
    MAZE("Labyrinth-Rennen", "🌀", "Alle bekommen denselben Irrgarten. Wer findet am schnellsten hinaus?"),
    ESTIMATE("Schätz-Duell", "📏", "Wie viele Schritte sind es bis zum Mond? Wer am nächsten dran liegt, gewinnt."),
    EITHER("Entweder – Oder", "⚖️", "Pizza oder Pasta? Tippe, wie sich die andere Person entscheidet."),
    /** 0.31.0 */
    SECRET("Geheimwort", "🕵️", "Alle kennen das geheime Wort, nur eine Person nicht. Wer blufft?"),
    CARDS("Kartenstapel", "🌈", "Farbe auf Farbe oder Zahl auf Zahl ablegen. Wer zuerst keine Karten mehr hat, gewinnt die Runde."),
    PHOTO("Foto-Rätsel", "🔍", "Ein Foto aus eurer Galerie zoomt langsam heraus. Wer erkennt es zuerst?"),
    ;

    /** Lässt sich neu starten (die Familieninsel nicht mehr). */
    val available: Boolean get() = this != ISLAND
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
    /** Brettspiele: Tic-Tac-Toe, Vier in einer Reihe, Mühle, Dame. */
    val board: BoardState? = null,
    /** 0.16.6: Zahlen-Rommé. */
    val rummy: RummyState? = null,
    /** 0.17.0: Sudoku und Wahrheit oder Pflicht. */
    val sudoku: SudokuState? = null,
    val truth: TruthState? = null,
    /** 0.19.0: Würfelglück. */
    val dice: DiceState? = null,
    /** 0.25.0: Malen & Raten, Schatzsuche auf See, Familien-Paare. */
    val draw: DrawState? = null,
    val sea: SeaState? = null,
    val pairs: PairsState? = null,
    /** 0.26.0: Rundenspiele für alle gleichzeitig (Party.kt) und „Raus mit dir!“. */
    val party: PartyState? = null,
    val ludo: LudoState? = null,
    /** 0.31.0: Kartenstapel. */
    val cards: CardsState? = null,
) {
    val current: String? get() = players.getOrNull(turn)
    fun score(member: String) = scores[member] ?: 0
}

object Games {
    const val MAX_PLAYERS = 8

    fun new(kind: GameKind, players: List<String>, level: GameLevel, rounds: Int, createdBy: String, seed: Int = Random.nextInt(), pairs: PairsSetup? = null, cats: List<String>? = null, colors: List<Int>? = null, oneRow: Boolean = false, photos: List<String>? = null): GameData {
        val p = players.distinct().take(if (Board.isBoard(kind) || kind == GameKind.SEA) 2 else if (kind == GameKind.PAIRS) Pairs.MAX_PLAYERS else if (kind == GameKind.RUMMY) Rummy.MAX_PLAYERS else if (kind == GameKind.LUDO) Ludo.MAX_PLAYERS else if (kind == GameKind.CARDS) Cards.MAX_PLAYERS else MAX_PLAYERS)
            .let { l -> if (kind == GameKind.RUMMY || kind == GameKind.LUDO || kind == GameKind.CARDS) l.filter { it != Board.CPU } + l.filter { it == Board.CPU }.take(1) else l }
        return GameData(
            kind = kind, title = kind.title, level = level, players = p,
            rounds = if (kind == GameKind.ISLAND) 0 else if (kind == GameKind.SUDOKU || kind == GameKind.SEA || kind == GameKind.PAIRS || kind == GameKind.LUDO) 1 else if (kind == GameKind.DICE) Dice.FIELDS else rounds.coerceIn(1, 20),
            board = if (Board.isBoard(kind)) Board.create(kind) else null,
            scores = p.associateWith { 0 }, createdBy = createdBy,
            quiz = if (kind == GameKind.QUIZ) QuizState() else null,
            words = if (kind == GameKind.WORDS) WordsState() else null,
            rummy = if (kind == GameKind.RUMMY) Rummy.deal(p.size, 0, seed, oneRow) else null,
            sudoku = if (kind == GameKind.SUDOKU) Sudoku.create(level, p, seed) else null,
            truth = if (kind == GameKind.TRUTH) TruthState() else null,
            dice = if (kind == GameKind.DICE) Dice.create(p) else null,
            draw = if (kind == GameKind.DRAW) Draw.create(level, seed) else null,
            sea = if (kind == GameKind.SEA) Sea.create(level, p, seed) else null,
            pairs = if (kind == GameKind.PAIRS) Pairs.create(level, p, pairs, seed) else null,
            party = if (Party.isParty(kind)) Party.create(kind, level, p, cats, seed, photos) else null,
            ludo = if (kind == GameKind.LUDO) Ludo.create(level, p.size, colors) else null,
            cards = if (kind == GameKind.CARDS) Cards.deal(p.size, level, seed) else null,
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
        } else if (new.kind == GameKind.RUMMY) {
            if (new.players.size !in Rummy.MIN_PLAYERS..Rummy.MAX_PLAYERS || new.rummy == null) return "bad_players"
        } else if (new.kind == GameKind.SEA) {
            if (new.players.size != 2) return "bad_players"
        } else if (new.kind == GameKind.LUDO) {
            if (new.players.size !in 2..Ludo.MAX_PLAYERS) return "bad_players"
        } else if (new.kind == GameKind.CARDS) {
            if (new.players.size !in Cards.MIN_PLAYERS..Cards.MAX_PLAYERS) return "bad_players"
        } else if (Board.CPU in new.players) return "bad_players"
        if (new.kind == GameKind.PAIRS && new.players.size > Pairs.MAX_PLAYERS) return "bad_players"
        if (old == null) {
            if (caller !in new.players && !admin) return "not_player"
            if (new.moves != 0 || new.finished) return "bad_start"
            if (new.scores.values.any { it != 0 }) return "bad_start"
            if (Board.isBoard(new.kind) && (new.board != Board.create(new.kind) || new.players[0] == Board.CPU)) return "bad_start"
            if (new.kind == GameKind.RUMMY && !Rummy.validStart(new)) return "bad_start"
            if (new.kind == GameKind.SUDOKU && !Sudoku.validStart(new)) return "bad_start"
            if (new.kind == GameKind.DICE && (new.dice != Dice.create(new.players) || new.rounds != Dice.FIELDS)) return "bad_start"
            if (new.kind == GameKind.DRAW && !Draw.validStart(new)) return "bad_start"
            if (new.kind == GameKind.SEA && !Sea.validStart(new)) return "bad_start"
            if (new.kind == GameKind.PAIRS && !Pairs.validStart(new)) return "bad_start"
            if (new.kind == GameKind.LUDO && !Ludo.validStart(new)) return "bad_start"
            if (new.kind == GameKind.CARDS && !Cards.validStart(new)) return "bad_start"
            if (Party.isParty(new.kind) && !Party.validStart(new)) return "bad_start"
            return null
        }
        if (old.kind != new.kind) return "bad_kind"
        if (new.moves != old.moves + 1) return "stale"
        if (old.finished && !admin) return "finished"
        if (old.players != new.players && !admin) return "not_admin"
        // 0.17.0: Sudoku spielen alle gleichzeitig – jede Person ändert nur den eigenen Stand
        if (new.kind == GameKind.SUDOKU) return Sudoku.check(old, new, caller, admin)
        if (new.kind == GameKind.DRAW) return Draw.check(old, new, admin)
        if (Party.isParty(new.kind)) return Party.check(old, new, admin)
        if (new.kind == GameKind.LUDO && Ludo.isRecolor(old, new, caller)) return null
        if (caller != old.current && !admin) return "not_your_turn"
        if (Board.isBoard(new.kind)) return Board.check(old, new, caller, admin)
        if (new.kind == GameKind.RUMMY) return Rummy.check(old, new, caller, admin)
        if (new.kind == GameKind.DICE) return Dice.check(old, new, caller, admin)
        if (new.kind == GameKind.SEA) return Sea.check(old, new, caller, admin)
        if (new.kind == GameKind.PAIRS) return Pairs.check(old, new, caller, admin)
        if (new.kind == GameKind.LUDO) return Ludo.check(old, new, caller, admin)
        if (new.kind == GameKind.CARDS) return Cards.check(old, new, caller, admin)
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
    /** 0.16.4: gewählte Antwort je Frage (Index in QuizQuestion.a, -1 = Zeit um), je Spieler – zeigt Profilbilder an den Antworten. */
    val picks: Map<String, List<Int>> = emptyMap(),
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
    fun submit(g: GameData, member: String, category: String?, questions: List<QuizQuestion>?, pointsPerQuestion: List<Int>, memberName: String,
               picks: List<Int> = emptyList()): GameData {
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
            picks = (if (g.turn == starter(g.round, g.players.size)) emptyMap() else st.picks) + (member to picks.take(qs.size)),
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
