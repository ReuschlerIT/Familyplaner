package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import kotlin.random.Random

// ============================================================================
// 0.25.0: Malen & Raten. Eine Person malt ein geheimes Wort, alle anderen raten – live oder später.
// Mehrere raten gleichzeitig, deshalb rechnet der Server jede Aktion auf dem aktuellen Stand aus ([Draw.apply]).
// ============================================================================

/** Ein Strich: Farbe, Dicke und Punkte x,y,x,y … (0 bis 1000). */
@Serializable
data class DrawStroke(val c: Int, val w: Int, val p: List<Int>)

@Serializable
data class DrawGuess(val by: String, val text: String, val ok: Boolean = false, val near: Boolean = false)

/** Fertiges Bild der letzten Runde (Auflösung). */
@Serializable
data class DrawPicture(val by: String, val word: String, val strokes: List<DrawStroke>, val solvedBy: List<String> = emptyList())

@Serializable
data class DrawState(
    /** Drei Wörter zur Auswahl. */
    val offer: List<String>,
    val word: String? = null,
    /** Bild ist fertig (vorher sehen es die anderen live entstehen). */
    val done: Boolean = false,
    val strokes: List<DrawStroke> = emptyList(),
    val guesses: List<DrawGuess> = emptyList(),
    /** Wer es erraten hat → Punkte. */
    val solved: Map<String, Int> = emptyMap(),
    val gaveUp: List<String> = emptyList(),
    val last: DrawPicture? = null,
    val used: List<String> = emptyList(),
    /** Erratene Bilder je Person und wie oft das eigene Bild erraten wurde (für die XP). */
    val hits: Map<String, Int> = emptyMap(),
    val painted: Map<String, Int> = emptyMap(),
)

@Serializable
enum class DrawActionKind { CHOOSE, FINISH, GUESS, GIVE_UP, NEXT }

/** Aktion einer Person; [turnKey] verhindert, dass etwas Verspätetes beim nächsten Bild landet. */
@Serializable
data class DrawAction(val kind: DrawActionKind, val turnKey: String, val text: String = "", val seconds: Int = 0, val strokes: List<DrawStroke> = emptyList())

/** Entstehendes Bild, live. Wird nie gespeichert. */
@Serializable
data class DrawLive(val gameId: String, val turnKey: String, val strokes: List<DrawStroke> = emptyList())

object Draw {
    const val COLORS = 10
    const val MAX_POINTS = 5_000
    const val MAX_STROKES = 500
    const val PAINTER_POINTS = 5

    fun turnKey(g: GameData) = "${g.round}-${g.turn}"
    fun create(level: GameLevel, seed: Int) = DrawState(offer(level, emptyList(), seed))
    fun words(level: GameLevel) = when (level) { GameLevel.EASY -> DrawWords.EASY; GameLevel.MEDIUM -> DrawWords.EASY + DrawWords.MEDIUM; GameLevel.HARD -> DrawWords.HARD }

    fun offer(level: GameLevel, used: List<String>, seed: Int): List<String> =
        words(level).let { w -> (w - used.toSet()).ifEmpty { w } }.shuffled(Random(seed)).take(3)

    fun guessers(g: GameData) = g.players.filter { it != g.current }

    /** Kann [member] gerade etwas tun (malen oder raten)? */
    fun canAct(g: GameData, member: String?): Boolean {
        val s = g.draw ?: return false
        if (g.finished || member == null || member !in g.players) return false
        return if (member == g.current) !s.done else s.word != null && member !in s.solved && member !in s.gaveUp
    }

    /** Punkte fürs Erraten: 10, dazu bis zu 5 für Schnelligkeit. */
    fun points(seconds: Int) = 10 + (5 - seconds.coerceAtLeast(0) / 10).coerceAtLeast(0)

    private fun plain(s: String) = s.trim().lowercase().replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
        .replace(Regex("^(der|die|das|ein|eine|einen)\\s+"), "").filter { it.isLetterOrDigit() }

    fun matches(word: String, guess: String) = plain(word) == plain(guess)

    /** Nur ein Buchstabe falsch, zu viel oder zu wenig. */
    fun near(word: String, guess: String): Boolean {
        val a = plain(word); val b = plain(guess)
        if (a.length < 4 || kotlin.math.abs(a.length - b.length) > 1 || a == b) return false
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1); cur[0] = i
            for (j in 1..b.length) cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            prev = cur
        }
        return prev[b.length] <= 1
    }

    /** Platzhalter „_ _ _ _“, damit die Länge bekannt ist. */
    fun blanks(word: String) = word.map { if (it.isLetter()) "_" else it.toString() }.joinToString(" ")

    fun validStrokes(l: List<DrawStroke>): Boolean = l.size <= MAX_STROKES && l.sumOf { it.p.size } <= MAX_POINTS * 2 &&
        l.all { s -> s.c in 0 until COLORS && s.w in 1..200 && s.p.size >= 2 && s.p.size % 2 == 0 && s.p.all { it in 0..1000 } }

    /** Aktion auf dem aktuellen Stand ausführen. null = nicht (mehr) möglich. [admin] darf weiterschalten. */
    fun apply(g: GameData, member: String, a: DrawAction, admin: Boolean, names: (String) -> String, seed: Int = Random.nextInt()): GameData? {
        val s = g.draw ?: return null
        if (g.finished || a.turnKey != turnKey(g)) return null
        val painter = g.current ?: return null
        val base = g.copy(moves = g.moves + 1, lastBy = member)
        if (a.kind == DrawActionKind.NEXT) return if (admin || (member == painter && s.done)) next(base, names, seed) else null
        if (member !in g.players) return null
        return when (a.kind) {
            DrawActionKind.CHOOSE -> if (member != painter || s.word != null || a.text !in s.offer) null
                else base.copy(draw = s.copy(word = a.text), lastMove = "${names(painter)} malt …")
            DrawActionKind.FINISH -> if (member != painter || s.word == null || s.done || a.strokes.isEmpty() || !validStrokes(a.strokes)) null
                else settle(base.copy(draw = s.copy(done = true, strokes = a.strokes), lastMove = "${names(painter)} hat ein Bild gemalt"), names, seed)
            DrawActionKind.GIVE_UP -> if (member == painter || !canAct(g, member)) null
                else settle(base.copy(draw = s.copy(gaveUp = s.gaveUp + member), lastMove = "${names(member)} gibt auf"), names, seed)
            DrawActionKind.GUESS -> {
                val text = a.text.trim().take(40)
                if (member == painter || !canAct(g, member) || text.isEmpty()) return null
                if (!matches(s.word!!, text)) return base.copy(draw = s.copy(guesses = (s.guesses + DrawGuess(member, text, near = near(s.word, text))).takeLast(30)))
                val pts = points(a.seconds)
                val scored = Games.addScore(Games.addScore(base, member, pts), painter, PAINTER_POINTS)
                settle(scored.copy(
                    draw = s.copy(solved = s.solved + (member to pts), guesses = (s.guesses + DrawGuess(member, "", ok = true)).takeLast(30),
                        hits = s.hits + (member to (s.hits[member] ?: 0) + 1), painted = s.painted + (painter to (s.painted[painter] ?: 0) + 1)),
                    lastMove = "${names(member)} hat das Bild erraten (+$pts)"), names, seed)
            }
            DrawActionKind.NEXT -> null
        }
    }

    /** Bild fertig und alle haben geraten oder aufgegeben? Dann auflösen und weiter. */
    private fun settle(g: GameData, names: (String) -> String, seed: Int): GameData {
        val s = g.draw!!
        return if (s.done && guessers(g).all { it in s.solved || it in s.gaveUp }) next(g, names, seed) else g
    }

    private fun next(g: GameData, names: (String) -> String, seed: Int): GameData {
        val s = g.draw!!; val painter = g.current!!
        val used = s.used + listOfNotNull(s.word)
        val last = if (s.word != null && s.strokes.isNotEmpty()) DrawPicture(painter, s.word, s.strokes, s.solved.keys.toList()) else s.last
        val text = if (s.word == null) "${names(painter)} wurde übersprungen" else "${names(painter)} hat „${s.word}“ gemalt – " +
            when (s.solved.size) { 0 -> "niemand hat es erraten"; guessers(g).size -> "alle haben es erraten"; else -> "${s.solved.size} von ${guessers(g).size} haben es erraten" }
        val turn = (g.turn + 1) % g.players.size
        val round = g.round + if (turn == 0) 1 else 0
        val clean = DrawState(offer(g.level, used, seed), last = last, used = used, hits = s.hits, painted = s.painted)
        return if (round > g.rounds) g.copy(draw = clean.copy(offer = emptyList()), finished = true, lastMove = text)
            else g.copy(draw = clean, turn = turn, round = round, lastMove = text)
    }

    /** Ohne den Umweg über den Server darf nur das Spiel beendet werden. */
    fun check(old: GameData, new: GameData, admin: Boolean): String? {
        if (new.players != old.players) return "bad_players"
        if (new.draw != old.draw || new.scores != old.scores || new.turn != old.turn || new.round != old.round) return "bad_draw"
        return if (admin) null else "not_admin"
    }

    fun validStart(g: GameData): Boolean {
        val s = g.draw ?: return false
        return g.players.size >= 2 && s == DrawState(s.offer) && s.offer.size == 3 && words(g.level).containsAll(s.offer)
    }
}

/** Wörter zum Malen. */
object DrawWords {
    private fun w(s: String) = s.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    val EASY = w("Hund, Katze, Haus, Baum, Sonne, Mond, Stern, Auto, Ball, Fisch, Blume, Apfel, Banane, Vogel, Maus, Boot, Schiff, Eis, Hut, Schuh, Bett, Tisch, Stuhl, Lampe, " +
        "Ei, Kuh, Schwein, Pferd, Hase, Igel, Schnecke, Schlange, Spinne, Ente, Elefant, Giraffe, Löwe, Biene, Käse, Pizza, Torte, Herz, Regen, Wolke, Schneemann, Zug, Bus, " +
        "Flugzeug, Rakete, Fahrrad, Tür, Fenster, Schlüssel, Uhr, Buch, Brille, Hose, Socke, Hand, Fuß, Nase, Auge, Mund, Ohr, Luftballon, Drachen, Trommel, Gabel, Löffel, " +
        "Tasse, Flasche, Kerze, Leiter, Zahnbürste, Pilz, Karotte, Kirsche, Birne, Brot, Krone")
    val MEDIUM = w("Regenbogen, Vulkan, Insel, Palme, Pirat, Schatzkarte, Zauberer, Hexe, Prinzessin, Ritter, Burg, Dinosaurier, Pinguin, Krokodil, Känguru, Schmetterling, Marienkäfer, " +
        "Regenschirm, Rucksack, Sonnenbrille, Zelt, Lagerfeuer, Angel, Leuchtturm, Windmühle, Traktor, Bagger, Feuerwehr, Krankenwagen, Hubschrauber, U-Boot, Heißluftballon, Skateboard, " +
        "Schlittschuh, Rutsche, Schaukel, Karussell, Zirkus, Clown, Gitarre, Klavier, Mikrofon, Kopfhörer, Fernseher, Kühlschrank, Waschmaschine, Staubsauger, Badewanne, Dusche, " +
        "Geschenk, Weihnachtsbaum, Osterhase, Kürbis, Gespenst, Roboter, Astronaut, Mikroskop, Lupe, Kompass, Anker, Brücke, Tunnel, Ampel, Briefkasten, Schere, Hammer, Säge, " +
        "Popcorn, Spaghetti, Hamburger, Ananas, Wassermelone, Kaktus, Vogelhaus, Spinnennetz, Bauernhof, Schwimmbad, Fußballtor, Pokal, Wecker, Taschenlampe")
    val HARD = w("Heimweh, Stau, Urlaub, Geburtstag, Langeweile, Freundschaft, Geheimnis, Gewitter, Erdbeben, Überraschung, Hausaufgaben, Klassenfahrt, Verkehrsstau, Stromausfall, " +
        "Muskelkater, Schluckauf, Gänsehaut, Albtraum, Sonnenbrand, Schwerkraft, Zeitreise, Unsichtbar, Wackelkontakt, Handyempfang, Passwort, Hochzeit, Umzug, Flohmarkt, " +
        "Wasserschaden, Nachbar, Babysitter, Schiedsrichter, Dirigent, Detektiv, Erfinder, Zahnarzt, Friseur, Gärtner, Koch, Lehrer, Märchen, Olympia, Marathon, Eigentor, " +
        "Kindergarten, Bibliothek, Museum, Baustelle, Flughafen, Tankstelle, Wochenende, Mitternacht, Frühling, Herbst, Echo, Schatten, Spiegelbild, Fingerabdruck, Regenwald, Nordpol, " +
        "Milchstraße, Kettenreaktion, Teamwork, Applaus, Wettervorhersage, Eifersucht, Ohrwurm, Pechvogel, Angsthase, Leseratte, Schlafmütze, Wasserwaage, Löwenzahn, Fledermaus, " +
        "Handschuh, Ohrfeige, Seifenblase, Purzelbaum, Schnäppchen, Diät, Fitnessstudio")
}
