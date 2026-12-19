package de.reuschlerit.familyplaner.shared

/** Fragen für das Familien-Quiz. Stufe 1 = für Kinder, 2 = mittel, 3 = schwer. Die erste Antwort ist richtig. */
object QuizBank {
    private var next = 1
    private fun q(cat: String, level: Int, text: String, right: String, vararg wrong: String) = QuizQuestion(next++, cat, level, text, listOf(right) + wrong)

    private const val TIERE = "Tiere"
    private const val NATUR = "Natur & Weltall"
    private const val ERDE = "Erde & Länder"
    private const val ESSEN = "Essen & Trinken"
    private const val SPORT = "Sport & Spiel"
    private const val WISSEN = "Wissen & Technik"
    private const val SPRACHE = "Sprache & Märchen"

    /**
     * 0.16.3: Weitere Fragen als Textdateien unter resources/quiz (eine Zeile je Frage:
     * Stufe, Frage, richtige Antwort, drei falsche – durch Tabulator getrennt). Neue Dateien immer hinten anhängen,
     * damit die Nummern bereits gestellter Fragen gleich bleiben.
     */
    private val FILES = listOf(
        "01" to TIERE, "02" to TIERE, "03" to NATUR, "04" to NATUR, "05" to ERDE, "06" to ERDE,
        "07" to ESSEN, "08" to ESSEN, "09" to SPORT, "10" to SPORT, "11" to WISSEN, "12" to WISSEN,
        "13" to SPRACHE, "14" to SPRACHE, "15" to "Geschichte", "16" to "Geschichte",
        "17" to "Musik & Kunst", "18" to "Musik & Kunst", "19" to "Körper & Gesundheit", "20" to "Berufe & Alltag",
    )

    private fun load(file: String, cat: String): List<QuizQuestion> {
        val text = QuizBank::class.java.getResourceAsStream("/quiz/$file.tsv")?.use { it.readBytes().toString(Charsets.UTF_8) } ?: return emptyList()
        return text.lineSequence().mapNotNull { line ->
            val f = line.split('\t').map { it.trim() }
            val level = f.getOrNull(0)?.toIntOrNull()
            if (f.size != 6 || level !in 1..3) null else q(cat, level!!, f[1], f[2], f[3], f[4], f[5])
        }.toList()
    }

    val questions: List<QuizQuestion> by lazy { builtIn + FILES.flatMap { (f, c) -> load(f, c) } }

    private val builtIn: List<QuizQuestion> = listOf(
        // ---------------- Tiere
        q(TIERE, 1, "Welches Tier macht „Muh“?", "Kuh", "Schaf", "Ziege", "Pferd"),
        q(TIERE, 1, "Wie viele Beine hat eine Spinne?", "8", "6", "10", "4"),
        q(TIERE, 1, "Welches Tier hat einen langen Rüssel?", "Elefant", "Giraffe", "Nashorn", "Nilpferd"),
        q(TIERE, 1, "Was frisst ein Panda am liebsten?", "Bambus", "Fisch", "Bananen", "Nüsse"),
        q(TIERE, 1, "Welches dieser Tiere legt Eier?", "Huhn", "Kuh", "Katze", "Hund"),
        q(TIERE, 1, "Wo leben viele Pinguine?", "In der Antarktis", "In der Arktis", "In der Wüste", "Im Regenwald"),
        q(TIERE, 1, "Wie nennt man ein junges Pferd?", "Fohlen", "Kalb", "Lamm", "Ferkel"),
        q(TIERE, 2, "Welches ist das größte Tier der Welt?", "Blauwal", "Elefant", "Giraffe", "Weißer Hai"),
        q(TIERE, 2, "Wie viele Herzen hat ein Krake?", "3", "1", "2", "4"),
        q(TIERE, 2, "Welches Säugetier kann richtig fliegen?", "Fledermaus", "Flughörnchen", "Pinguin", "Strauß"),
        q(TIERE, 2, "Welches ist das schnellste Landtier?", "Gepard", "Löwe", "Pferd", "Hase"),
        q(TIERE, 2, "Was ist ein Wal?", "Ein Säugetier", "Ein Fisch", "Ein Reptil", "Ein Amphib"),
        q(TIERE, 2, "Aus wie vielen Abschnitten besteht der Magen einer Kuh?", "4", "1", "2", "6"),
        q(TIERE, 3, "Welches Tier hat blaues Blut?", "Krake", "Hai", "Frosch", "Adler"),
        q(TIERE, 3, "Wie lange ist eine Elefantenkuh ungefähr trächtig?", "Etwa 22 Monate", "Etwa 9 Monate", "Etwa 12 Monate", "Etwa 36 Monate"),
        q(TIERE, 3, "Welcher Vogel kann rückwärts fliegen?", "Kolibri", "Specht", "Schwalbe", "Adler"),
        q(TIERE, 3, "Zu welcher Tiergruppe gehören Frösche und Molche?", "Amphibien", "Reptilien", "Insekten", "Weichtiere"),

        // ---------------- Natur & Weltall
        q(NATUR, 1, "Auf welchem Planeten leben wir?", "Erde", "Mars", "Venus", "Jupiter"),
        q(NATUR, 1, "Welche Jahreszeit kommt nach dem Winter?", "Frühling", "Sommer", "Herbst", "Noch mal Winter"),
        q(NATUR, 1, "Was braucht eine Pflanze zum Wachsen?", "Wasser und Licht", "Nur Dunkelheit", "Salz", "Zucker"),
        q(NATUR, 1, "Was leuchtet nachts am Himmel und ist manchmal rund, manchmal eine Sichel?", "Der Mond", "Die Sonne", "Eine Wolke", "Ein Regenbogen"),
        q(NATUR, 1, "Welche Farbe hat der Himmel an einem sonnigen Tag?", "Blau", "Grün", "Rot", "Lila"),
        q(NATUR, 2, "Welcher Planet ist der größte in unserem Sonnensystem?", "Jupiter", "Saturn", "Erde", "Neptun"),
        q(NATUR, 2, "Welcher Planet wird „der rote Planet“ genannt?", "Mars", "Venus", "Merkur", "Uranus"),
        q(NATUR, 2, "Was ist die Sonne?", "Ein Stern", "Ein Planet", "Ein Mond", "Ein Komet"),
        q(NATUR, 2, "Wie viele Planeten hat unser Sonnensystem?", "8", "9", "7", "10"),
        q(NATUR, 2, "Bei wie viel Grad Celsius gefriert Wasser?", "0 °C", "10 °C", "−10 °C", "4 °C"),
        q(NATUR, 3, "Wie lange braucht das Sonnenlicht ungefähr bis zur Erde?", "Etwa 8 Minuten", "Etwa 8 Sekunden", "Etwa 8 Stunden", "Etwa einen Tag"),
        q(NATUR, 3, "Welches Gas nehmen Pflanzen für die Photosynthese auf?", "Kohlendioxid", "Sauerstoff", "Stickstoff", "Helium"),
        q(NATUR, 3, "Was misst man mit einem Barometer?", "Luftdruck", "Temperatur", "Windstärke", "Regenmenge"),
        q(NATUR, 3, "Wie heißt unsere Galaxie?", "Milchstraße", "Andromeda", "Sombrero-Galaxie", "Orion"),
        q(NATUR, 3, "Welcher Planet ist der Sonne am nächsten?", "Merkur", "Venus", "Mars", "Erde"),

        // ---------------- Erde & Länder
        q(ERDE, 1, "Wie heißt die Hauptstadt von Deutschland?", "Berlin", "München", "Hamburg", "Köln"),
        q(ERDE, 1, "Welche Farben hat die deutsche Flagge?", "Schwarz, Rot, Gold", "Rot und Weiß", "Blau, Weiß, Rot", "Grün, Weiß, Rot"),
        q(ERDE, 1, "Auf welchem Kontinent liegt Deutschland?", "Europa", "Asien", "Afrika", "Amerika"),
        q(ERDE, 1, "In welchem Land steht der Eiffelturm?", "Frankreich", "Italien", "Spanien", "England"),
        q(ERDE, 1, "In welchem Land stehen die Pyramiden von Gizeh?", "Ägypten", "Italien", "Mexiko", "China"),
        q(ERDE, 2, "Wie viele Bundesländer hat Deutschland?", "16", "12", "14", "18"),
        q(ERDE, 2, "Wie heißt der höchste Berg Deutschlands?", "Zugspitze", "Feldberg", "Brocken", "Watzmann"),
        q(ERDE, 2, "Welcher Fluss ist auf deutschem Gebiet der längste?", "Rhein", "Elbe", "Donau", "Main"),
        q(ERDE, 2, "Welches ist der größte Ozean?", "Pazifik", "Atlantik", "Indischer Ozean", "Nordpolarmeer"),
        q(ERDE, 2, "Wie heißt die Hauptstadt von Italien?", "Rom", "Mailand", "Venedig", "Neapel"),
        q(ERDE, 2, "Auf welchem Kontinent liegt Kenia?", "Afrika", "Asien", "Südamerika", "Australien"),
        q(ERDE, 3, "Wie heißt der höchste Berg der Erde?", "Mount Everest", "K2", "Kilimandscharo", "Mont Blanc"),
        q(ERDE, 3, "Wie heißt die Hauptstadt von Australien?", "Canberra", "Sydney", "Melbourne", "Perth"),
        q(ERDE, 3, "Welches ist das flächenmäßig größte Land der Erde?", "Russland", "Kanada", "China", "USA"),
        q(ERDE, 3, "Durch welche Stadt fließt die Moldau?", "Prag", "Wien", "Budapest", "Warschau"),
        q(ERDE, 3, "Welches Meer liegt zwischen Europa und Afrika?", "Mittelmeer", "Nordsee", "Rotes Meer", "Schwarzes Meer"),

        // ---------------- Essen & Trinken
        q(ESSEN, 1, "Welche Farbe hat eine reife Banane?", "Gelb", "Blau", "Lila", "Schwarz"),
        q(ESSEN, 1, "Was macht man aus Kartoffeln?", "Pommes", "Käse", "Joghurt", "Honig"),
        q(ESSEN, 1, "Bei welcher Frucht sitzen die kleinen Kerne außen?", "Erdbeere", "Kirsche", "Apfel", "Birne"),
        q(ESSEN, 1, "Woraus wird Brot gebacken?", "Mehl", "Zucker", "Butter", "Salz"),
        q(ESSEN, 1, "Welches Tier macht Honig?", "Biene", "Ameise", "Schmetterling", "Marienkäfer"),
        q(ESSEN, 2, "Aus welchem Land kommt die Pizza ursprünglich?", "Italien", "USA", "Frankreich", "Griechenland"),
        q(ESSEN, 2, "Welches Gemüse ist orange und wächst unter der Erde?", "Karotte", "Kürbis", "Paprika", "Tomate"),
        q(ESSEN, 2, "Woraus wird Schokolade hergestellt?", "Kakaobohnen", "Kaffeebohnen", "Erdnüssen", "Haselnüssen"),
        q(ESSEN, 2, "Welches Vitamin steckt viel in Orangen?", "Vitamin C", "Vitamin D", "Vitamin B12", "Vitamin K"),
        q(ESSEN, 2, "Woraus wird Tofu gemacht?", "Sojabohnen", "Milch", "Fisch", "Weizen"),
        q(ESSEN, 3, "Aus welcher Pflanze wird in Europa der meiste Zucker gewonnen?", "Zuckerrübe", "Zuckerrohr", "Mais", "Weizen"),
        q(ESSEN, 3, "Was ist Safran?", "Ein Gewürz aus Krokusblüten", "Ein Pilz", "Eine Nussart", "Ein Käse"),
        q(ESSEN, 3, "Aus welchem Land kommt Sushi?", "Japan", "China", "Thailand", "Korea"),
        q(ESSEN, 3, "Was ist ein Kürbis aus Sicht der Botanik?", "Eine Beere", "Eine Nuss", "Eine Wurzel", "Ein Gemüsestängel"),
        q(ESSEN, 3, "Aus welchem Getreide wird Popcorn gemacht?", "Mais", "Reis", "Hafer", "Gerste"),

        // ---------------- Sport & Spiel
        q(SPORT, 1, "Wie viele Spieler einer Fußballmannschaft stehen auf dem Feld?", "11", "9", "7", "12"),
        q(SPORT, 1, "Bei welchem Sport fährt man auf Eis?", "Schlittschuhlaufen", "Schwimmen", "Tennis", "Reiten"),
        q(SPORT, 1, "Womit spielt man Tennis?", "Schläger und Ball", "Stock und Puck", "Nur mit den Händen", "Mit einem Netz zum Fangen"),
        q(SPORT, 1, "Wie viele Seiten hat ein Spielwürfel?", "6", "4", "8", "12"),
        q(SPORT, 1, "Wo schwimmt man?", "Im Wasser", "Auf dem Eis", "Im Sand", "Auf der Wiese"),
        q(SPORT, 2, "Wie oft finden die Olympischen Sommerspiele statt?", "Alle 4 Jahre", "Jedes Jahr", "Alle 2 Jahre", "Alle 10 Jahre"),
        q(SPORT, 2, "Wie viele Felder hat ein Schachbrett?", "64", "32", "48", "100"),
        q(SPORT, 2, "Wie viele Ringe hat das olympische Symbol?", "5", "4", "6", "7"),
        q(SPORT, 2, "Wie lang ist ein Marathon ungefähr?", "42 km", "21 km", "10 km", "100 km"),
        q(SPORT, 2, "Wie viele Punkte hat ein Würfel zusammengezählt?", "21", "18", "24", "36"),
        q(SPORT, 3, "Wie hoch hängt ein Basketballkorb?", "3,05 m", "2,50 m", "3,50 m", "4,00 m"),
        q(SPORT, 3, "Wie viele Spieler einer Volleyballmannschaft stehen auf dem Feld?", "6", "5", "7", "9"),
        q(SPORT, 3, "Welche Schachfigur zieht nur schräg?", "Läufer", "Turm", "Springer", "König"),
        q(SPORT, 3, "Aus wie vielen Steinen besteht ein Domino bis Doppel-Sechs?", "28", "36", "24", "32"),
        q(SPORT, 3, "In welcher Sportart gibt es einen „Touchdown“?", "American Football", "Basketball", "Eishockey", "Golf"),

        // ---------------- Wissen & Technik
        q(WISSEN, 1, "Wie viele Tage hat eine Woche?", "7", "5", "6", "10"),
        q(WISSEN, 1, "Wie viele Stunden hat ein Tag?", "24", "12", "20", "36"),
        q(WISSEN, 1, "Was braucht ein Handy, damit es funktioniert?", "Strom", "Wasser", "Benzin", "Sand"),
        q(WISSEN, 1, "Welche Farbe entsteht aus Blau und Gelb?", "Grün", "Lila", "Orange", "Braun"),
        q(WISSEN, 1, "Wie viele Monate hat ein Jahr?", "12", "10", "11", "13"),
        q(WISSEN, 2, "Wer machte den Buchdruck mit beweglichen Buchstaben in Europa bekannt?", "Johannes Gutenberg", "Albert Einstein", "Martin Luther", "Isaac Newton"),
        q(WISSEN, 2, "Wie viele Sekunden hat eine Stunde?", "3600", "600", "360", "6000"),
        q(WISSEN, 2, "Welches Organ pumpt das Blut durch den Körper?", "Herz", "Lunge", "Leber", "Magen"),
        q(WISSEN, 2, "Wie viele Kontinente lernt man in Deutschland meistens?", "7", "5", "6", "9"),
        q(WISSEN, 2, "Was zeigt ein Kompass an?", "Die Himmelsrichtung", "Die Uhrzeit", "Die Temperatur", "Die Höhe"),
        q(WISSEN, 3, "Wofür steht H₂O?", "Wasser", "Sauerstoff", "Salz", "Wasserstoff"),
        q(WISSEN, 3, "Wie viele Knochen hat ein erwachsener Mensch ungefähr?", "206", "106", "306", "150"),
        q(WISSEN, 3, "Welches Metall ist bei Zimmertemperatur flüssig?", "Quecksilber", "Eisen", "Gold", "Kupfer"),
        q(WISSEN, 3, "Wer stellte die Relativitätstheorie auf?", "Albert Einstein", "Isaac Newton", "Marie Curie", "Galileo Galilei"),
        q(WISSEN, 3, "Welche Zahl ist eine Primzahl?", "13", "15", "21", "27"),

        // ---------------- Sprache & Märchen
        q(SPRACHE, 1, "Wer wohnt bei den sieben Zwergen?", "Schneewittchen", "Rotkäppchen", "Aschenputtel", "Dornröschen"),
        q(SPRACHE, 1, "Wen trifft Rotkäppchen im Wald?", "Den Wolf", "Den Bären", "Den Fuchs", "Den Hasen"),
        q(SPRACHE, 1, "Was ist das Gegenteil von „heiß“?", "Kalt", "Warm", "Nass", "Laut"),
        q(SPRACHE, 1, "Mit welchem Buchstaben fängt „Apfel“ an?", "A", "P", "F", "E"),
        q(SPRACHE, 1, "Was verliert Aschenputtel auf der Treppe?", "Einen Schuh", "Ihre Krone", "Einen Handschuh", "Ihre Kette"),
        q(SPRACHE, 2, "Wie heißt die Mehrzahl von „Baum“?", "Bäume", "Baumen", "Baums", "Bäumer"),
        q(SPRACHE, 2, "Wer lockt Hänsel und Gretel ins Knusperhaus?", "Eine Hexe", "Ein Riese", "Ein Zwerg", "Ein Drache"),
        q(SPRACHE, 2, "Wie lange schläft Dornröschen?", "100 Jahre", "10 Jahre", "7 Jahre", "1000 Jahre"),
        q(SPRACHE, 2, "Welches Wort ist ein Verb (Tunwort)?", "laufen", "schön", "Tisch", "schnell"),
        q(SPRACHE, 2, "Wie viele Buchstaben hat das Alphabet ohne Umlaute und ß?", "26", "24", "28", "30"),
        q(SPRACHE, 3, "Wer schrieb „Faust“?", "Johann Wolfgang von Goethe", "Friedrich Schiller", "Heinrich Heine", "Thomas Mann"),
        q(SPRACHE, 3, "Wie heißt ein Wort, das man vorwärts und rückwärts gleich liest (z. B. „Anna“)?", "Palindrom", "Synonym", "Anagramm", "Homonym"),
        q(SPRACHE, 3, "Wie viele Fälle hat die deutsche Sprache?", "4", "3", "5", "6"),
        q(SPRACHE, 3, "Wer sammelte viele deutsche Märchen?", "Die Brüder Grimm", "Hans Christian Andersen", "Wilhelm Busch", "Erich Kästner"),
        q(SPRACHE, 3, "Welches Wort bedeutet dasselbe wie „schnell“?", "rasch", "langsam", "leise", "hoch"),
    )
}

/** Wörter für Strichmännchen: Stufe 1 kurz und bekannt, 3 lang oder mit seltenen Buchstaben. */
object WordBank {
    data class Entry(val word: String, val hint: String, val level: Int)

    private fun l(level: Int, hint: String, vararg words: String) = words.map { Entry(it, hint, level) }

    val words: List<Entry> =
        l(1, "Tier", "Hund", "Katze", "Maus", "Fisch", "Vogel", "Pferd", "Hase", "Kuh", "Ente", "Igel") +
        l(1, "Essen", "Apfel", "Banane", "Pizza", "Brot", "Kuchen", "Nudel", "Eis", "Birne") +
        l(1, "Draußen", "Sonne", "Mond", "Stern", "Baum", "Blume", "Wolke", "Regen", "Schnee") +
        l(1, "Zuhause", "Haus", "Tisch", "Bett", "Lampe", "Tasse", "Buch", "Ball", "Auto", "Puppe") +
        l(2, "Tier", "Giraffe", "Elefant", "Pinguin", "Krokodil", "Eichhörnchen", "Schildkröte", "Delfin", "Papagei") +
        l(2, "Essen", "Erdbeere", "Kartoffel", "Schokolade", "Karotte", "Pfannkuchen", "Spaghetti", "Gurke") +
        l(2, "Draußen", "Regenbogen", "Spielplatz", "Schneemann", "Wasserfall", "Leuchtturm", "Sandburg", "Tannenbaum") +
        l(2, "Dinge", "Fahrrad", "Flugzeug", "Trompete", "Zahnbürste", "Geburtstag", "Rucksack", "Taschenlampe", "Hubschrauber") +
        l(3, "Tier", "Schmetterling", "Chamäleon", "Känguru", "Qualle", "Nashorn", "Flamingo", "Dinosaurier") +
        l(3, "Wissen", "Pyramide", "Labyrinth", "Astronaut", "Vulkan", "Rhythmus", "Physik", "Bibliothek") +
        l(3, "Musik & Spiel", "Xylophon", "Saxophon", "Jazz", "Quiz", "Schach", "Karussell") +
        l(3, "Essen", "Rhabarber", "Zwiebel", "Joghurt", "Brokkoli", "Zucchini", "Mozzarella")
}
