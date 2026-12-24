package de.reuschlerit.familyplaner.shared

/** 0.20.0: Vollbild-Uhr des Infoscreens – Stile und die Uhrzeit in Worten. */
object InfoClocks {
    val STYLES = listOf(
        "DIGITAL" to "Digital", "BOLD" to "Riesig", "THIN" to "Fein", "SEGMENT" to "Leuchtziffern", "FLIP" to "Klappzahlen",
        "DOTS" to "Punktmatrix", "NEON" to "Neon", "BINARY" to "Binär", "WORDS" to "Buchstabenfeld", "TEXT" to "In Worten",
        "SPLIT" to "Zweigeteilt", "CLASSIC" to "Klassisch", "MINIMAL" to "Nur Zeiger", "STATION" to "Bahnhof", "ROMAN" to "Römisch",
        "LUME" to "Leuchtzeiger", "COLOR" to "Kinderuhr", "RINGS" to "Ringe", "BARS" to "Balken", "ORBIT" to "Planeten",
    )
    val MODES = listOf("OFF" to "Aus", "ALWAYS" to "Immer", "TIMES" to "Zu festen Zeiten")

    /** Buchstabenfeld: jede Zeile hat 10 Zeichen. */
    val GRID = listOf(
        "ESLISTFÜNF", "VIERTELKAP", "OMZWANZIGT", "ZEHNRNACHE", "VORSUHALBN", "EINSKZWEIP",
        "DREIOVIERL", "FÜNFTSECHS", "SIEBENACHT", "NEUNBZEHNR", "ELFMZWÖLFA", "KIRUHRSOND",
    )
    private val HOURS = listOf("ZWÖLF", "EINS", "ZWEI", "DREI", "VIER", "FÜNF", "SECHS", "SIEBEN", "ACHT", "NEUN", "ZEHN", "ELF")
    private val HOUR_ROW = listOf(10, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10)

    /** Ein hervorgehobenes Wort im Buchstabenfeld. */
    data class Word(val row: Int, val start: Int, val length: Int)

    /** Leuchtende Wörter für diese Uhrzeit, auf fünf Minuten abgerundet. */
    fun words(hour: Int, minute: Int): List<Word> {
        fun w(row: Int, text: String) = Word(row, GRID[row].indexOf(text), text.length)
        val five = minute / 5
        val front = when (five) {
            0 -> emptyList()
            1 -> listOf(w(0, "FÜNF"), w(3, "NACH"))
            2 -> listOf(w(3, "ZEHN"), w(3, "NACH"))
            3 -> listOf(w(1, "VIERTEL"), w(3, "NACH"))
            4 -> listOf(w(2, "ZWANZIG"), w(3, "NACH"))
            5 -> listOf(w(0, "FÜNF"), w(4, "VOR"), w(4, "HALB"))
            6 -> listOf(w(4, "HALB"))
            7 -> listOf(w(0, "FÜNF"), w(3, "NACH"), w(4, "HALB"))
            8 -> listOf(w(2, "ZWANZIG"), w(4, "VOR"))
            9 -> listOf(w(1, "VIERTEL"), w(4, "VOR"))
            10 -> listOf(w(3, "ZEHN"), w(4, "VOR"))
            else -> listOf(w(0, "FÜNF"), w(4, "VOR"))
        }
        val h = (hour + if (five >= 5) 1 else 0) % 12
        val hourWord = w(HOUR_ROW[h], HOURS[h]).let { if (h == 1 && five == 0) it.copy(length = 3) else it } // „ein Uhr“
        return listOf(w(0, "ES"), w(0, "IST")) + front + hourWord + if (five == 0) listOf(w(11, "UHR")) else emptyList()
    }

    /** „Es ist Viertel nach sieben“ – dieselben Wörter als Satz. */
    fun phrase(hour: Int, minute: Int): String {
        val all = words(hour, minute).map { GRID[it.row].substring(it.start, it.start + it.length) }
        return all.joinToString(" ") { t ->
            when (t) { "ES", "VIERTEL", "UHR" -> t.first() + t.drop(1).lowercase(); else -> t.lowercase() }
        }
    }
}
