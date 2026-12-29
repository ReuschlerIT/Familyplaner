package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.random.Random

// ============================================================================
// 0.26.0: Rundenspiele, bei denen alle dieselbe Aufgabe bekommen: Stadt, Land, Fluss · Wortsuche · Labyrinth-Rennen ·
// Schätz-Duell · Entweder – Oder. Jede Person spielt, wann sie Zeit hat; sind alle fertig, wird aufgelöst.
// 0.31.0: Geheimwort (Hinweise reihum, dann Abstimmung) · Foto-Rätsel.
// Der Server rechnet jede Aktion auf dem aktuellen Stand aus ([Party.apply]), denn mehrere spielen gleichzeitig.
// ============================================================================

@Serializable
data class PartyQuestion(val id: Int, val q: String = "", val a: String = "", val b: String = "", val value: Double = 0.0, val unit: String = "", val info: String = "")

/** Eine Runde. [entries]: Abgaben je Person (Antworten, Wörter, Weg, Schätzung oder Auswahl). */
@Serializable
data class PartyRound(
    val seed: Int = 0,
    /** Buchstabe (Stadt, Land, Fluss), Buchstabenfeld (Wortsuche), geheimes Wort oder Bild-ID (Foto-Rätsel). */
    val text: String = "",
    val questions: List<PartyQuestion> = emptyList(),
    /** Entweder – Oder: um wen es geht. Geheimwort: wer das Wort nicht kennt. */
    val focus: String? = null,
    val started: Map<String, Long> = emptyMap(),
    val entries: Map<String, List<String>> = emptyMap(),
    /** Gebrauchte Zeit in Millisekunden. */
    val ms: Map<String, Long> = emptyMap(),
    /** Einsprüche: „Person|Nummer der Antwort“ → wer sie nicht gelten lässt. */
    val objections: Map<String, List<String>> = emptyMap(),
    val confirmed: List<String> = emptyList(),
    val points: Map<String, Int> = emptyMap(),
    /** Foto-Rätsel: Fotos zur Auswahl (leer = selbst eintippen). */
    val choices: List<String> = emptyList(),
    /** Geheimwort: Stimme je Person; bei [focus] das vermutete Wort. */
    val votes: Map<String, String> = emptyMap(),
)

@Serializable
data class PartyState(
    val now: PartyRound,
    /** Alle haben abgegeben und schauen sich die Antworten an. */
    val review: Boolean = false,
    val last: PartyRound? = null,
    val cats: List<String> = emptyList(),
    val used: List<String> = emptyList(),
    /** Zusatz-XP je Person. */
    val bonus: Map<String, Int> = emptyMap(),
    /** Alle Runden gespielt (nicht vorzeitig beendet). */
    val over: Boolean = false,
    /** Foto-Rätsel: Bild-IDs, aus denen gezogen wird. */
    val photos: List<String> = emptyList(),
)

@Serializable
enum class PartyActionKind { START, SUBMIT, OBJECT, CONFIRM, NEXT }

/** [key] verhindert, dass etwas Verspätetes in der nächsten Runde landet. */
@Serializable
data class PartyAction(val kind: PartyActionKind, val key: String, val items: List<String> = emptyList(), val ms: Long = 0)

object Party {
    val KINDS = setOf(GameKind.CITY, GameKind.WORDGRID, GameKind.MAZE, GameKind.ESTIMATE, GameKind.EITHER, GameKind.SECRET, GameKind.PHOTO)
    fun isParty(k: GameKind) = k in KINDS
    /** Schätzen, Erraten und Stadt, Land, Fluss brauchen ein Gegenüber. */
    fun minPlayers(k: GameKind) = if (k == GameKind.WORDGRID || k == GameKind.MAZE) 1 else if (k == GameKind.SECRET) 3 else 2

    fun key(g: GameData) = "${g.round}-${g.turn}"

    /** Schritte insgesamt: bei „Entweder – Oder“ ist jede Person in jeder Runde einmal dran. */
    fun create(kind: GameKind, level: GameLevel, players: List<String>, cats: List<String>?, seed: Int, photos: List<String>? = null): PartyState {
        val c = if (kind == GameKind.CITY) cats.orEmpty().filter { it in City.CATEGORIES }.distinct().take(City.MAX_CATS).ifEmpty { City.DEFAULT } else emptyList()
        val p = if (kind == GameKind.PHOTO) photos.orEmpty().distinct().take(PhotoRiddle.MAX) else emptyList()
        return PartyState(round(kind, level, players, 0, emptyList(), seed, p), cats = c, photos = p)
    }

    private fun round(kind: GameKind, level: GameLevel, players: List<String>, turn: Int, used: List<String>, seed: Int, photos: List<String>): PartyRound {
        val r = Random(seed)
        return when (kind) {
            GameKind.CITY -> City.letters(level).let { l -> (l - used.toSet()).ifEmpty { l } }.random(r).let { PartyRound(seed, it) }
            GameKind.WORDGRID -> PartyRound(seed, WordGrid.create(level, seed))
            GameKind.ESTIMATE -> PartyRound(seed, questions = pick(EstimateBank.of(level), used, 1, r))
            GameKind.EITHER -> PartyRound(seed, questions = pick(EitherBank.of(level), used, Either.PER_TURN, r), focus = players.getOrNull(turn))
            GameKind.SECRET -> pick(Secret.words(level), used, 1, r).let { q -> PartyRound(seed, q.first().q, q, focus = players.random(r)) }
            GameKind.PHOTO -> {
                val target = (photos - used.toSet()).ifEmpty { photos }.randomOrNull(r) ?: return PartyRound(seed)
                PartyRound(seed, target, choices = if (level == GameLevel.HARD) emptyList() else ((photos - target).shuffled(r).take(PhotoRiddle.choices(level) - 1) + target).shuffled(r))
            }
            else -> PartyRound(seed)
        }
    }

    private fun pick(all: List<PartyQuestion>, used: List<String>, n: Int, r: Random): List<PartyQuestion> {
        val fresh = all.filter { it.id.toString() !in used }
        return (if (fresh.size >= n) fresh else all).shuffled(r).take(n)
    }

    /** Muss [member] gerade etwas tun? */
    fun canAct(g: GameData, member: String?): Boolean {
        val s = g.party ?: return false
        if (g.finished || member == null || member !in g.players) return false
        if (!s.review && g.kind == GameKind.SECRET) return Secret.next(g) == member
        return if (s.review) member !in s.now.confirmed else member !in s.now.entries
    }

    fun waitingFor(g: GameData) = g.players.filter { canAct(g, it) }

    /** Zeit für eine Runde in Sekunden (0 = ohne Grenze). */
    fun seconds(g: GameData): Int = when (g.kind) {
        GameKind.CITY -> (g.party?.cats?.size ?: 5) * when (g.level) { GameLevel.EASY -> 30; GameLevel.MEDIUM -> 20; GameLevel.HARD -> 12 }
        GameKind.WORDGRID -> WordGrid.seconds(g.level)
        // 0.26.1: Schätzen auf Zeit
        GameKind.ESTIMATE -> estimateSeconds(g.level)
        GameKind.PHOTO -> PhotoRiddle.zoomSeconds(g.level) + PhotoRiddle.EXTRA
        else -> 0
    }

    fun estimateSeconds(l: GameLevel) = when (l) { GameLevel.EASY -> 40; GameLevel.MEDIUM -> 30; GameLevel.HARD -> 20 }

    private fun clean(g: GameData, items: List<String>): List<String>? = when (g.kind) {
        GameKind.CITY -> List(g.party!!.cats.size) { items.getOrNull(it).orEmpty().trim().take(40) }
        GameKind.WORDGRID -> items.asSequence().take(200).map { WordGrid.normalize(it.take(30)) }.distinct()
            .filter { it.length >= WordGrid.minLength(g.level) && WordGrid.contains(g.party!!.now.text, it) }.toList()
        GameKind.MAZE -> Maze.of(g).let { m -> val p = items.firstOrNull().orEmpty(); if (p.isEmpty() || (p.length <= m.w * m.h && m.solves(p))) listOf(p) else null }
        // Leer = Zeit abgelaufen, ohne Schätzung
        GameKind.ESTIMATE -> if (items.firstOrNull().orEmpty().isBlank()) listOf("") else items.first().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 && it < 1e15 }?.let { listOf(it.toString()) }
        GameKind.EITHER -> List(g.party!!.now.questions.size) { i -> items.getOrNull(i)?.takeIf { it == "0" || it == "1" }.orEmpty() }
        // Leer = Hinweis laut gesagt
        GameKind.SECRET -> listOf(items.firstOrNull().orEmpty().trim().replace(Regex("\\s+"), " ").take(40))
        GameKind.PHOTO -> if (g.level == GameLevel.HARD) listOf(items.firstOrNull().orEmpty().trim().take(60)) else listOf(items.firstOrNull()?.takeIf { it in g.party!!.now.choices }.orEmpty())
        else -> null
    }

    /** Aktion auf dem aktuellen Stand ausführen. null = nicht (mehr) möglich. [admin] darf eine Runde abschließen. */
    fun apply(g: GameData, member: String, a: PartyAction, admin: Boolean, now: Long, names: (String) -> String, seed: Int = Random.nextInt()): GameData? {
        val s = g.party ?: return null
        if (g.finished || a.key != key(g)) return null
        val base = g.copy(moves = g.moves + 1, lastBy = member)
        if (a.kind == PartyActionKind.NEXT) return if (admin) settle(base, names, seed) else null
        if (member !in g.players) return null
        val n = s.now
        return when (a.kind) {
            PartyActionKind.START -> if (s.review || member in n.entries || member in n.started) null else base.copy(party = s.copy(now = n.copy(started = n.started + (member to now))))
            PartyActionKind.SUBMIT -> {
                if (s.review || member in n.entries || (g.kind == GameKind.SECRET && Secret.next(g) != member)) return null
                val items = clean(g, a.items) ?: return null
                val r = n.copy(entries = n.entries + (member to items), ms = n.ms + (member to a.ms.coerceIn(0, 86_400_000)))
                val next = base.copy(party = s.copy(now = r), lastMove = if (g.kind == GameKind.SECRET) "${names(member)} hat einen Hinweis gegeben" else "${names(member)} ist fertig")
                if (g.players.any { it !in r.entries }) next
                else if (needsReview(next)) next.copy(party = next.party!!.copy(review = true), lastMove = if (g.kind == GameKind.SECRET) "Alle Hinweise sind da – wer blufft?" else "Alle sind fertig – schaut euch die Antworten an") else settle(next, names, seed)
            }
            PartyActionKind.OBJECT -> {
                val id = a.items.firstOrNull() ?: return null
                if (!s.review || member in n.confirmed || !objectable(g, member, id)) return null
                val l = n.objections[id].orEmpty().let { if (member in it) it - member else it + member }
                base.copy(party = s.copy(now = n.copy(objections = if (l.isEmpty()) n.objections - id else n.objections + (id to l))))
            }
            PartyActionKind.CONFIRM -> {
                if (!s.review || member in n.confirmed) return null
                val vote = a.items.firstOrNull().orEmpty().trim().take(40)
                if (g.kind == GameKind.SECRET && member != n.focus && (vote == member || vote !in g.players)) return null
                val votes = if (g.kind == GameKind.SECRET) n.votes + (member to vote) else n.votes
                val next = base.copy(party = s.copy(now = n.copy(confirmed = n.confirmed + member, votes = votes)))
                if (g.players.all { it in next.party!!.now.confirmed }) settle(next, names, seed) else next
            }
            PartyActionKind.NEXT -> null
        }
    }

    fun answerId(member: String, index: Int) = "$member|$index"

    private fun objectable(g: GameData, member: String, id: String): Boolean {
        val who = id.substringBeforeLast('|'); val i = id.substringAfterLast('|').toIntOrNull() ?: return false
        val e = g.party!!.now.entries[who]?.getOrNull(i) ?: return false
        return who != member && e.isNotBlank() && (g.kind == GameKind.CITY || g.kind == GameKind.PHOTO || (g.kind == GameKind.WORDGRID && !WordGrid.known(e)))
    }

    /** Mehr als die Hälfte der anderen ist dagegen. */
    fun rejected(g: GameData, r: PartyRound, member: String, index: Int) = (r.objections[answerId(member, index)]?.size ?: 0) * 2 > g.players.size - 1

    private fun needsReview(g: GameData): Boolean = when (g.kind) {
        GameKind.CITY -> g.party!!.now.entries.values.any { l -> l.any { it.isNotBlank() } }
        GameKind.SECRET -> true
        GameKind.PHOTO -> g.level == GameLevel.HARD && g.party!!.now.entries.values.any { it.first().isNotBlank() }
        GameKind.WORDGRID -> g.players.size > 1 && g.party!!.now.entries.values.any { l -> l.any { !WordGrid.known(it) } }
        else -> false
    }

    /** Punkte je Antwort (Stadt, Land, Fluss und Wortsuche), sonst ein Wert je Person bzw. je Frage. */
    fun answerPoints(g: GameData, r: PartyRound): Map<String, List<Int>> = when (g.kind) {
        GameKind.CITY -> City.points(r, g.party!!.cats.size) { m, i -> rejected(g, r, m, i) }
        GameKind.WORDGRID -> r.entries.mapValues { (m, l) -> l.mapIndexed { i, w ->
            if (WordGrid.known(w) || (g.players.size > 1 && !rejected(g, r, m, i))) WordGrid.points(w) * if (g.players.size > 1 && r.entries.count { w in it.value } == 1) 2 else 1 else 0
        } }
        GameKind.MAZE -> byTime(r, r.entries.filterValues { it.firstOrNull().orEmpty().isNotEmpty() }.keys)
        GameKind.PHOTO -> byTime(r, r.entries.filter { (m, l) -> l.firstOrNull().orEmpty().let { if (g.level == GameLevel.HARD) it.isNotBlank() && !rejected(g, r, m, 0) else it == r.text } }.keys)
        GameKind.SECRET -> Secret.points(r)
        GameKind.ESTIMATE -> {
            val v = r.questions.first().value
            val d = r.entries.mapNotNull { (m, l) -> l.firstOrNull()?.toDoubleOrNull()?.let { m to abs(it - v) } }.toMap()
            val order = d.values.distinct().sorted()
            d.mapValues { (_, x) -> listOf(when (order.indexOf(x)) { 0 -> 10; 1 -> 5; 2 -> 3; else -> 1 } + if (x == 0.0) 5 else 0) }
        }
        GameKind.EITHER -> {
            val mine = r.focus?.let { r.entries[it] }
            if (mine == null) emptyMap() else r.entries.filterKeys { it != r.focus }.mapValues { (_, l) -> l.mapIndexed { i, x -> if (x.isNotEmpty() && x == mine.getOrNull(i)) Either.HIT else 0 } }
        }
        else -> emptyMap()
    }

    /** Die Schnellsten bekommen am meisten. */
    private fun byTime(r: PartyRound, who: Set<String>): Map<String, List<Int>> = who.sortedBy { r.ms[it] ?: Long.MAX_VALUE }
        .let { l -> l.associateWith { m -> listOf(Maze.PLACES.getOrElse(l.indexOfFirst { r.ms[it] == r.ms[m] }) { 2 }) } }

    private fun bonus(g: GameData, p: Map<String, List<Int>>): Map<String, Int> = p.mapValues { (_, l) -> when (g.kind) {
        GameKind.CITY -> l.count { it >= 10 } / 2
        GameKind.WORDGRID -> l.count { it > 0 } / 3
        GameKind.MAZE -> 2
        GameKind.ESTIMATE -> if (l.sum() >= 10) 2 else 0
        GameKind.EITHER -> l.count { it > 0 } / 2
        GameKind.SECRET, GameKind.PHOTO -> if (l.sum() > 0) 2 else 0
        else -> 0
    } }

    /** Runde auswerten und die nächste beginnen (oder das Spiel beenden). */
    private fun settle(g: GameData, names: (String) -> String, seed: Int): GameData {
        val s = g.party!!; val n = s.now
        val each = answerPoints(g, n)
        val pts = g.players.associateWith { each[it]?.sum() ?: 0 }
        val done = n.copy(points = pts)
        val best = pts.values.max()
        val top = pts.filterValues { it == best }.keys
        val text = when {
            g.kind == GameKind.SECRET && n.votes.isNotEmpty() -> "${names(n.focus ?: "")} hat geblufft und wurde ${if (Secret.caught(n)) "erwischt" else "nicht erwischt"}"
            best <= 0 -> "Runde vorbei – diesmal ohne Punkte"
            g.players.size == 1 -> "+$best Punkte"
            top.size == 1 -> "${names(top.first())} holt die meisten Punkte (+$best)"
            else -> "Gleichstand mit je $best Punkten"
        }
        val used = (s.used + if (n.questions.isNotEmpty()) n.questions.map { it.id.toString() } else if (g.kind == GameKind.CITY || g.kind == GameKind.PHOTO) listOf(n.text) else emptyList()).takeLast(400)
        val extra = bonus(g, each)
        val turn = if (g.kind == GameKind.EITHER) (g.turn + 1) % g.players.size else 0
        val round = g.round + if (turn == 0) 1 else 0
        val over = round > g.rounds
        val state = s.copy(review = false, last = done, used = used, bonus = g.players.associateWith { (s.bonus[it] ?: 0) + (extra[it] ?: 0) }, over = over,
            now = if (over) PartyRound() else round(g.kind, g.level, g.players, turn, used, seed, s.photos))
        val scored = g.copy(party = state, scores = g.players.associateWith { g.score(it) + pts.getValue(it) }, lastMove = text)
        return if (over) scored.copy(finished = true) else scored.copy(turn = turn, round = round)
    }

    /** Ohne den Umweg über den Server darf nur das Spiel beendet werden. */
    fun check(old: GameData, new: GameData, admin: Boolean): String? {
        if (new.players != old.players) return "bad_players"
        if (new.party != old.party || new.scores != old.scores || new.turn != old.turn || new.round != old.round) return "bad_party"
        return if (admin) null else "not_admin"
    }

    fun validStart(g: GameData): Boolean {
        val s = g.party ?: return false; val n = s.now
        if (g.players.size < minPlayers(g.kind) || g.turn != 0 || g.round != 1) return false
        if (s != PartyState(PartyRound(n.seed, n.text, n.questions, n.focus, choices = n.choices), cats = s.cats, photos = s.photos)) return false
        if (g.kind != GameKind.PHOTO && (s.photos.isNotEmpty() || n.choices.isNotEmpty())) return false
        return when (g.kind) {
            GameKind.CITY -> n.text in City.letters(g.level) && s.cats.size in 1..City.MAX_CATS && s.cats.all { it in City.CATEGORIES } && n.questions.isEmpty()
            GameKind.WORDGRID -> n.text.length == WordGrid.size(g.level).let { it * it } && n.text.all { it in WordGrid.ALPHABET } && n.questions.isEmpty()
            GameKind.MAZE -> n.text.isEmpty() && n.questions.isEmpty()
            GameKind.ESTIMATE -> n.questions.size == 1 && EstimateBank.of(g.level).containsAll(n.questions)
            GameKind.EITHER -> n.focus == g.players[0] && n.questions.size == Either.PER_TURN && EitherBank.of(g.level).containsAll(n.questions)
            GameKind.SECRET -> n.focus in g.players && n.questions.size == 1 && n.text == n.questions[0].q && n.questions[0] in Secret.words(g.level)
            GameKind.PHOTO -> s.photos.size in PhotoRiddle.min(g.level)..PhotoRiddle.MAX && s.photos.distinct().size == s.photos.size && s.photos.all { it.matches(Regex("[0-9a-f-]{36}")) } && n.text in s.photos &&
                n.questions.isEmpty() && s.photos.containsAll(n.choices) && n.choices.distinct().size == n.choices.size &&
                if (g.level == GameLevel.HARD) n.choices.isEmpty() else n.choices.size == PhotoRiddle.choices(g.level) && n.text in n.choices
            else -> false
        }
    }
}

// ============================================================================ Stadt, Land, Fluss

object City {
    const val MAX_CATS = 8
    val CATEGORIES = listOf("Stadt", "Land", "Fluss oder See", "Name", "Tier", "Pflanze", "Beruf", "Essen & Trinken", "Gegenstand", "Hobby oder Sport", "Film, Serie oder Buch", "Märchen- oder Comicfigur", "Etwas im Kinderzimmer", "Etwas Ekliges", "Grund fürs Zuspätkommen", "Etwas Rundes")
    val DEFAULT = listOf("Stadt", "Land", "Fluss oder See", "Name", "Tier", "Beruf")

    fun letters(level: GameLevel): List<String> = (when (level) {
        GameLevel.EASY -> "ABEFGHKLMNPRST"
        GameLevel.MEDIUM -> "ABDEFGHIKLMNOPRSTUW"
        GameLevel.HARD -> "ABCDEFGHIJKLMNOPRSTUVWZ"
    }).map { it.toString() }

    internal fun plain(s: String) = s.trim().lowercase().replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss").filter { it.isLetterOrDigit() }

    /** Beginnt die Antwort mit dem Buchstaben? Ä zählt als A, Ö als O, Ü als U. */
    fun fits(letter: String, answer: String): Boolean {
        val a = answer.trim()
        if (a.count { it.isLetter() } < 2) return false
        return when (val c = a.first().uppercaseChar()) { 'Ä' -> 'A'; 'Ö' -> 'O'; 'Ü' -> 'U'; else -> c }.toString() == letter
    }

    /** 20 = als Einzige eine Antwort, 10 = eigene Antwort, 5 = mehrere hatten dasselbe. */
    fun points(r: PartyRound, cats: Int, rejected: (String, Int) -> Boolean): Map<String, List<Int>> {
        val ok = r.entries.mapValues { (m, l) -> List(cats) { i -> l.getOrNull(i).orEmpty().takeIf { fits(r.text, it) && !rejected(m, i) }?.let(::plain) } }
        return ok.mapValues { (m, l) -> l.mapIndexed { i, x ->
            val others = ok.filterKeys { it != m }.values.mapNotNull { it[i] }
            when { x == null -> 0; others.isEmpty() -> 20; x in others -> 5; else -> 10 }
        } }
    }
}

// ============================================================================ Wortsuche

object WordGrid {
    const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÜ"
    private const val FILL = "EEEEEEEENNNNNIIIISSSSRRRRAAAATTTTDDHHUULLLGGMMOOBBFKKWZPÜÄ"

    fun size(level: GameLevel) = if (level == GameLevel.EASY) 4 else 5
    fun seconds(level: GameLevel) = when (level) { GameLevel.EASY -> 180; GameLevel.MEDIUM -> 150; GameLevel.HARD -> 90 }
    fun minLength(level: GameLevel) = if (level == GameLevel.HARD) 4 else 3
    fun points(word: String) = when (word.length) { in 0..2 -> 0; 3 -> 1; 4 -> 2; 5 -> 4; 6 -> 6; 7 -> 9; else -> 12 }
    fun normalize(s: String) = s.trim().uppercase().replace("ß", "SS").replace("ẞ", "SS")

    /** Wörterbuch: Großbuchstaben, ß als SS. */
    val dictionary: Set<String> by lazy {
        WordGrid::class.java.getResourceAsStream("/words/de.txt")?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty().lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toHashSet()
    }
    fun known(word: String) = word in dictionary

    fun neighbours(n: Int, i: Int): List<Int> = buildList {
        for (dy in -1..1) for (dx in -1..1) { val x = i % n + dx; val y = i / n + dy; if ((dx != 0 || dy != 0) && x in 0 until n && y in 0 until n) add(y * n + x) }
    }

    /** Lässt sich [word] über Nachbarfelder legen, ohne ein Feld doppelt zu benutzen? */
    fun contains(grid: String, word: String): Boolean {
        val n = kotlin.math.sqrt(grid.length.toDouble()).toInt()
        if (word.isEmpty() || word.length > grid.length) return false
        val used = BooleanArray(grid.length)
        fun go(i: Int, k: Int): Boolean {
            if (grid[i] != word[k]) return false
            if (k == word.lastIndex) return true
            used[i] = true
            val ok = neighbours(n, i).any { !used[it] && go(it, k + 1) }
            used[i] = false
            return ok
        }
        return grid.indices.any { go(it, 0) }
    }

    /** Alle bekannten Wörter im Feld, lange zuerst. */
    fun solve(grid: String, min: Int): List<String> {
        val have = IntArray(128 + 256); grid.forEach { have[it.code and 0x17f]++ }
        val need = IntArray(have.size)
        return dictionary.filter { w ->
            if (w.length < min || w.length > grid.length) return@filter false
            need.fill(0)
            w.all { c -> val k = c.code and 0x17f; ++need[k] <= have[k] } && contains(grid, w)
        }.sortedWith(compareByDescending<String> { it.length }.thenBy { it })
    }

    /** Buchstabenfeld mit einigen versteckten Wörtern; von mehreren Versuchen das ergiebigste. */
    fun create(level: GameLevel, seed: Int): String {
        val r = Random(seed)
        val pool = (DrawWords.EASY + DrawWords.MEDIUM + WordBank.words.map { it.word }).map(::normalize).distinct().filter { w -> w.length in 4..7 && w.all { it in ALPHABET } }
        return List(4) { board(size(level), pool, r) }.maxBy { solve(it, minLength(level)).size }
    }

    private fun board(n: Int, pool: List<String>, r: Random): String {
        val b = CharArray(n * n) { ' ' }
        var placed = 0
        for (w in pool.shuffled(r).take(40)) {
            if (placed >= if (n == 4) 2 else 4) break
            // Wort als Zufallsweg legen; passende Buchstaben dürfen gemeinsam benutzt werden
            fun lay(i: Int, k: Int, path: List<Int>): List<Int>? {
                if (i in path || (b[i] != ' ' && b[i] != w[k])) return null
                val p = path + i
                if (k == w.lastIndex) return p
                for (j in neighbours(n, i).shuffled(r)) lay(j, k + 1, p)?.let { return it }
                return null
            }
            b.indices.shuffled(r).firstNotNullOfOrNull { lay(it, 0, emptyList()) }?.let { p -> p.forEachIndexed { k, i -> b[i] = w[k] }; placed++ }
        }
        for (i in b.indices) if (b[i] == ' ') b[i] = FILL.random(r)
        return String(b)
    }
}

// ============================================================================ Labyrinth

/** Irrgarten mit genau einem Weg vom Start (oben links) zum Ziel (unten rechts). Aus [seed] entsteht überall derselbe. */
class Maze(val w: Int, val h: Int, seed: Int) {
    /** Offene Seiten je Feld: 1 oben, 2 rechts, 4 unten, 8 links. */
    val open = IntArray(w * h)
    val goal get() = w * h - 1

    init {
        val r = Random(seed); val seen = BooleanArray(w * h); val stack = ArrayDeque<Int>()
        stack.addLast(0); seen[0] = true
        while (stack.isNotEmpty()) {
            // Meist am Ende weiterbauen (lange Gänge), manchmal irgendwo (Abzweigungen)
            val i = if (r.nextInt(100) < 88) stack.last() else stack[r.nextInt(stack.size)]
            val d = (0..3).filter { step(i, it).let { j -> j >= 0 && !seen[j] } }
            if (d.isEmpty()) { stack.remove(i); continue }
            val k = d.random(r); val j = step(i, k)
            open[i] = open[i] or (1 shl k); open[j] = open[j] or (1 shl ((k + 2) % 4))
            seen[j] = true; stack.addLast(j)
        }
    }

    /** Nachbarfeld in Richtung [d] (0 oben, 1 rechts, 2 unten, 3 links) oder -1. */
    fun step(i: Int, d: Int): Int = when (d) {
        0 -> if (i >= w) i - w else -1
        1 -> if (i % w < w - 1) i + 1 else -1
        2 -> if (i + w < w * h) i + w else -1
        else -> if (i % w > 0) i - 1 else -1
    }
    fun canGo(i: Int, d: Int) = open[i] and (1 shl d) != 0

    /** Führt der Weg (Ziffern 0–3) durch offene Gänge ins Ziel? */
    fun solves(path: String): Boolean {
        var i = 0
        for (c in path) { val d = c - '0'; if (d !in 0..3 || !canGo(i, d)) return false; i = step(i, d) }
        return i == goal
    }

    /** Der richtige Weg als Feldnummern. */
    fun solution(): List<Int> {
        val from = IntArray(w * h) { -2 }; from[0] = -1
        val q = ArrayDeque(listOf(0))
        while (q.isNotEmpty()) { val i = q.removeFirst(); for (d in 0..3) if (canGo(i, d)) { val j = step(i, d); if (from[j] == -2) { from[j] = i; q.addLast(j) } } }
        return generateSequence(goal) { from[it].takeIf { p -> p >= 0 } }.toList().reversed()
    }

    companion object {
        val PLACES = listOf(10, 7, 5, 4, 3)
        fun size(level: GameLevel) = when (level) { GameLevel.EASY -> 8 to 10; GameLevel.MEDIUM -> 12 to 15; GameLevel.HARD -> 17 to 22 }
        fun of(level: GameLevel, seed: Int) = size(level).let { (w, h) -> Maze(w, h, seed) }
        fun of(g: GameData) = of(g.level, g.party!!.now.seed)
    }
}

// ============================================================================ Entweder – Oder

object Either {
    /** Fragen je Person und Runde. */
    const val PER_TURN = 5
    const val HIT = 5
    const val SECONDS = 10
}

// ============================================================================ Geheimwort

/** Alle sehen dasselbe Wort, nur [PartyRound.focus] nicht. Reihum ein Hinweis, danach wird abgestimmt. */
object Secret {
    const val VOTE = 10
    const val ESCAPE = 15
    const val GUESS = 10

    /** Zusätzlich zu den Wörtern vom Strichmännchen: Stufe, Thema, Wörter. */
    private val more = listOf(
        Triple(1, "Ort", "Zoo Schwimmbad Bauernhof Schule Strand Kino Rathaus Zirkus"),
        Triple(1, "Essen", "Pommes Suppe Käse Honig Popcorn Wassermelone Ketchup"),
        Triple(1, "Zuhause", "Badewanne Kühlschrank Sofa Treppe Schlüssel Fernseher Kissen"),
        Triple(1, "Fahrzeug", "Feuerwehr Traktor Zug Bagger Schiff Rakete Roller"),
        Triple(2, "Ort", "Flughafen Krankenhaus Campingplatz Freizeitpark Tankstelle Supermarkt Friseursalon"),
        Triple(2, "Anlass", "Hochzeit Weihnachten Ostern Fasching Einschulung Silvester Klassenfahrt"),
        Triple(2, "Hobby", "Angeln Klettern Zelten Backen Skifahren Reiten Gärtnern"),
        Triple(2, "Arbeit", "Zahnarztpraxis Polizei Feuerwache Post Bäckerei Raumfahrt Zauberei"),
        Triple(3, "Gefühl", "Heimweh Langeweile Eifersucht Vorfreude Lampenfieber Schadenfreude"),
        Triple(3, "Alltag", "Stau Steuererklärung Elternabend Umzug Wecker Hausordnung Warteschlange"),
        Triple(3, "Natur", "Nordlicht Ebbe Gletscher Oase Vollmond Erdbeben Echo"),
    )
    private val all: List<PartyQuestion> by lazy {
        (WordBank.words + more.flatMap { (l, topic, w) -> w.split(' ').map { WordBank.Entry(it, topic, l) } })
            .mapIndexed { i, w -> PartyQuestion(i, w.word, w.hint, value = w.level.toDouble()) }.distinctBy { it.q }
    }
    fun words(level: GameLevel) = all.filter { it.value.toInt() in when (level) { GameLevel.EASY -> 1..1; GameLevel.MEDIUM -> 1..2; GameLevel.HARD -> 2..3 } }

    /** Reihenfolge der Hinweise; jede Runde beginnt eine andere Person. */
    fun order(g: GameData) = g.players.indices.map { g.players[(it + g.round - 1) % g.players.size] }
    /** Wer den nächsten Hinweis gibt. */
    fun next(g: GameData): String? = g.party?.now?.entries?.let { e -> order(g).firstOrNull { it !in e } }
    /** Sieht die Person ohne Wort wenigstens das Thema? */
    fun showsTopic(level: GameLevel) = level != GameLevel.HARD

    private fun tally(r: PartyRound) = r.votes.filterKeys { it != r.focus }.values.groupingBy { it }.eachCount()
    /** Erwischt = mehr Stimmen als jede andere Person. */
    fun caught(r: PartyRound): Boolean { val t = tally(r); val mine = t[r.focus] ?: 0; return mine > 0 && t.all { (m, c) -> m == r.focus || c < mine } }
    fun guessed(r: PartyRound) = City.plain(r.votes[r.focus].orEmpty()).let { it.isNotEmpty() && it == City.plain(r.text) }

    /** 10 für die richtige Stimme. Wer blufft: 15, wenn es nicht auffliegt, und 10 fürs erratene Wort. */
    fun points(r: PartyRound): Map<String, List<Int>> = if (r.votes.keys.none { it != r.focus }) emptyMap() else
        r.votes.mapValues { (m, v) -> if (m == r.focus) listOf(if (caught(r)) 0 else ESCAPE, if (guessed(r)) GUESS else 0) else listOf(if (v == r.focus) VOTE else 0) }
}

// ============================================================================ Foto-Rätsel

object PhotoRiddle {
    /** Höchstens so viele Fotos je Spiel. */
    const val MAX = 40
    /** Sekunden, die das ganze Foto am Ende noch zu sehen ist. */
    const val EXTRA = 10
    fun choices(level: GameLevel) = if (level == GameLevel.EASY) 4 else 6
    fun min(level: GameLevel) = if (level == GameLevel.HARD) 4 else choices(level)
    fun zoomSeconds(level: GameLevel) = when (level) { GameLevel.EASY -> 25; GameLevel.MEDIUM -> 35; GameLevel.HARD -> 40 }
    /** Anfangsvergrößerung. */
    fun zoom(level: GameLevel) = when (level) { GameLevel.EASY -> 9f; GameLevel.MEDIUM -> 13f; GameLevel.HARD -> 16f }
    /** Punkt im Bild (0–1), aus dem herausgezoomt wird – für alle derselbe. */
    fun center(seed: Int): Pair<Float, Float> = Random(seed).let { r -> .25f + r.nextFloat() * .5f to .25f + r.nextFloat() * .5f }
}
