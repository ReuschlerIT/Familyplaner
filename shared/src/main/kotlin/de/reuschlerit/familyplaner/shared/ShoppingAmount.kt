package de.reuschlerit.familyplaner.shared

import java.util.Locale

/** Menge eines Einkaufsartikels, gespeichert als Text in [ShoppingItemData.quantity]: „2 Stk.“, „4x“, „500 g“ (0.30.0). */
data class ShoppingAmount(val number: Double, val unit: String = PIECE) {
    /** So steht die Menge vor dem Artikel. */
    override fun toString(): String =
        if (unit == TIMES) "$numberText$TIMES" else "$numberText ${if (number <= 1.0) unit else plurals[unit] ?: unit}"

    val numberText: String get() = text(number)

    /** Eine Stufe mehr oder weniger, nie unter eine Stufe. */
    fun step(up: Boolean): ShoppingAmount {
        val s = when (unit) { "g", "ml" -> if (number > 500 || (up && number == 500.0)) 100.0 else 50.0; "kg", "l" -> 0.5; else -> 1.0 }
        return copy(number = (number + if (up) s else -s).coerceIn(minOf(s, number), MAX))
    }

    companion object {
        const val PIECE = "Stk."
        const val TIMES = "x"
        const val MAX = 99_999.0
        private val plurals = mapOf(
            "Packung" to "Packungen", "Flasche" to "Flaschen", "Dose" to "Dosen", "Glas" to "Gläser", "Netz" to "Netze",
            "Kasten" to "Kästen", "Karton" to "Kartons", "Tüte" to "Tüten", "Tafel" to "Tafeln", "Rolle" to "Rollen",
        )
        val units = listOf(PIECE, TIMES, "g", "kg", "ml", "l", "Packung", "Flasche", "Dose", "Glas", "Becher", "Bund", "Netz", "Beutel", "Tüte", "Tafel", "Rolle", "Kasten", "Karton")
        private val aliases: Map<String, String> = buildMap {
            units.forEach { put(it.lowercase(Locale.GERMAN), it) }
            plurals.forEach { (one, many) -> put(many.lowercase(Locale.GERMAN), one) }
            listOf("stk", "stück").forEach { put(it, PIECE) }
            listOf("", "×").forEach { put(it, TIMES) }
            listOf("pck", "pck.", "pack", "päckchen").forEach { put(it, "Packung") }
            put("liter", "l"); put("gramm", "g"); put("kilo", "kg")
        }
        private val pattern = Regex("^(\\d{1,5}(?:[.,]\\d{1,3})?)\\s*(\\D{0,20})$")

        fun default(unit: String) = ShoppingAmount(if (unit == "g" || unit == "ml") 500.0 else 1.0, unit)

        fun number(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it <= MAX }

        fun text(n: Double): String = if (n % 1.0 == 0.0) n.toLong().toString() else java.math.BigDecimal(n).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString().replace('.', ',')

        /** null, wenn der Text keine Zahl mit Einheit ist (z. B. „etwas“ oder „1/2 Bund“). */
        fun parse(s: String?): ShoppingAmount? {
            val m = pattern.find(s?.trim().orEmpty()) ?: return null
            val unit = m.groupValues[2].trim()
            return number(m.groupValues[1])?.let { ShoppingAmount(it, aliases[unit.lowercase(Locale.GERMAN)] ?: unit) }
        }

        /** Name und Menge eines Eintrags; ohne [quantity] darf die Menge vorn im Namen stehen: „2 Stk. Zitronen“, „4x Schnitzel“. */
        fun split(name: String, quantity: String? = null): Pair<String, String?> {
            quantity?.trim()?.takeIf { it.isNotEmpty() }?.let { return name.trim() to it }
            val n = name.trim().replace(Regex("\\s+"), " ")
            val clean = ShoppingTerms.clean(n)
            return if (n.endsWith(clean) && n.length > clean.length) clean to n.removeSuffix(clean).trim() else n to null
        }
    }
}
