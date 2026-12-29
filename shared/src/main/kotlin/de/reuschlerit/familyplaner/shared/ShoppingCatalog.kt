package de.reuschlerit.familyplaner.shared

import java.util.Locale

/** Menge eines Einkaufsartikels: Zahl und Einheit, gespeichert als Text in [ShoppingItemData.quantity] (0.29.0). */
data class ShoppingAmount(val number: Double, val unit: String = PIECE) {
    /** So steht die Menge im Eintrag: „2“, „500 g“, „1,5 l“, „2 Packungen“ (Stück ohne Einheit, wie bisher üblich). */
    fun stored(): String = if (unit == PIECE) numberText else "$numberText ${if (number == 1.0) unit else plurals[unit] ?: unit}"

    fun shown(): String = if (unit == PIECE) "$numberText $PIECE" else stored()

    val numberText: String get() = text(number)

    /** Eine Stufe mehr oder weniger, nie unter eine Stufe. */
    fun step(up: Boolean): ShoppingAmount {
        val s = when (unit) { "g", "ml" -> if (number > 500 || (up && number == 500.0)) 100.0 else 50.0; "kg", "l" -> 0.5; else -> 1.0 }
        return copy(number = (number + if (up) s else -s).coerceIn(minOf(s, number), MAX))
    }

    companion object {
        const val PIECE = "Stück"
        const val MAX = 99_999.0
        private val plurals = mapOf(
            "Packung" to "Packungen", "Flasche" to "Flaschen", "Dose" to "Dosen", "Glas" to "Gläser", "Netz" to "Netze",
            "Kasten" to "Kästen", "Karton" to "Kartons", "Tüte" to "Tüten", "Tafel" to "Tafeln", "Rolle" to "Rollen",
        )
        val mainUnits = listOf(PIECE, "g", "kg")
        val moreUnits = listOf("l", "ml", "Packung", "Flasche", "Dose", "Glas", "Becher", "Bund", "Netz", "Beutel", "Tüte", "Tafel", "Rolle", "Kasten", "Karton")
        private val aliases: Map<String, String> = buildMap {
            (mainUnits + moreUnits).forEach { put(it.lowercase(Locale.GERMAN), it) }
            plurals.forEach { (one, many) -> put(many.lowercase(Locale.GERMAN), one) }
            listOf("x", "×", "stk", "stk.").forEach { put(it, PIECE) }
            listOf("pck", "pck.", "pack", "päckchen").forEach { put(it, "Packung") }
            put("liter", "l"); put("kästen", "Kasten"); put("gramm", "g"); put("kilo", "kg")
        }
        private val pattern = Regex("^(\\d{1,5}(?:[.,]\\d{1,3})?)\\s*(\\D{0,20})$")

        fun default(unit: String) = ShoppingAmount(if (unit == "g" || unit == "ml") 500.0 else 1.0, unit)

        fun number(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it <= MAX }

        fun text(n: Double): String = if (n % 1.0 == 0.0) n.toLong().toString() else java.math.BigDecimal(n).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString().replace('.', ',')

        /** null, wenn der Text keine Zahl mit Einheit ist (z. B. „etwas“ oder „1/2 Bund“). */
        fun parse(s: String?): ShoppingAmount? {
            val m = pattern.find(s?.trim().orEmpty()) ?: return null
            val unit = m.groupValues[2].trim()
            return number(m.groupValues[1])?.let { ShoppingAmount(it, if (unit.isEmpty()) PIECE else aliases[unit.lowercase(Locale.GERMAN)] ?: unit) }
        }

        /** Name und Menge eines Eintrags; die Menge darf auch vorn im Namen stehen („500 g Tomaten“). */
        fun split(name: String, quantity: String? = null): Pair<String, String?> {
            quantity?.trim()?.takeIf { it.isNotEmpty() }?.let { return name.trim() to it }
            val n = name.trim().replace(Regex("\\s+"), " ")
            val clean = ShoppingTerms.clean(n)
            return if (n.endsWith(clean) && n.length > clean.length) clean to n.removeSuffix(clean).trim() else n to null
        }

        /** Anzeige: „2“ → „2 Stück“; unbekannte Angaben bleiben, wie sie sind. */
        fun show(quantity: String?): String? = quantity?.trim()?.takeIf { it.isNotEmpty() }?.let { parse(it)?.shown() ?: it }
    }
}

/** Ein Artikel aus dem eingebauten Sortiment der Einkaufsliste 2.0; [amount] = übliche Menge. */
data class CatalogItem(val name: String, val emoji: String, val category: String, val amount: String)

/** Eingebautes Sortiment zum Antippen (0.29.0), geordnet nach [ShoppingCategories.all]. */
object ShoppingCatalog {
    private const val ITEMS = """
#Obst & Gemüse
🍌 Banane;🍎 Apfel;🥒 Gurke;🍅 Tomate|500 g;🥔 Kartoffeln|2 kg;🧅 Zwiebeln|1 Netz;🥕 Möhren|1 kg;🫑 Paprika;🥬 Salat;🍋 Zitrone
🍐 Birne;🍇 Trauben|500 g;🍓 Erdbeeren|500 g;🫐 Heidelbeeren|1 Packung;🍒 Kirschen|500 g;🍑 Pfirsich;🍊 Orange;🍊 Mandarinen|1 Netz;🥝 Kiwi;🥭 Mango;🍍 Ananas;🍉 Wassermelone
🥑 Avocado;🥦 Brokkoli;🥬 Blumenkohl;🥒 Zucchini;🍆 Aubergine;🍄 Champignons|1 Packung;🌽 Mais;🧄 Knoblauch;🫚 Ingwer;🌱 Frühlingszwiebeln|1 Bund;🥬 Spinat|1 Packung;🌿 Petersilie|1 Bund;🌿 Basilikum
#Brot & Backwaren
🍞 Brot;🍞 Vollkornbrot;🥯 Brötchen|4;🍞 Toast|1 Packung;🥖 Baguette;🥨 Brezel;🥐 Croissant;🫓 Wraps|1 Packung;🍔 Burgerbrötchen|1 Packung;🍰 Kuchen
#Milch & Käse
🥛 Milch|1 l;🥛 Hafermilch|1 l;🧈 Butter|250 g;🥚 Eier|10;🧀 Käse|1 Packung;🧀 Gouda|1 Packung;🧀 Mozzarella;🧀 Frischkäse|1 Becher;🧀 Feta|1 Packung;🧀 Parmesan|1 Packung;🥣 Joghurt|1 Becher;🥣 Quark|1 Becher;🥛 Sahne|1 Becher;🥛 Schmand|1 Becher;🍮 Pudding|1 Becher;🧈 Margarine|1 Becher
#Fleisch & Fisch
🥩 Hackfleisch|500 g;🍗 Hähnchen|500 g;🥩 Steak;🥩 Schnitzel;🍗 Putenbrust|1 Packung;🌭 Würstchen|1 Packung;🍕 Salami|1 Packung;🥓 Schinken|1 Packung;🥓 Speck|1 Packung;🐟 Lachs|1 Packung;🐟 Thunfisch|1 Dose;🦐 Garnelen|1 Packung
#Vorrat
🍝 Nudeln|500 g;🍝 Spaghetti|500 g;🍚 Reis|1 kg;🌾 Mehl|1 kg;🍬 Zucker|1 kg;🧂 Salz|1 Packung;🧂 Pfeffer|1 Packung;🫒 Olivenöl|1 Flasche;🌻 Sonnenblumenöl|1 Flasche;🫙 Essig|1 Flasche
🥣 Haferflocken|500 g;🥣 Müsli|1 Packung;🥣 Cornflakes|1 Packung;🍯 Honig|1 Glas;🍓 Marmelade|1 Glas;🍫 Schokocreme|1 Glas;🥜 Erdnussbutter|1 Glas;🍅 Ketchup|1 Flasche;🌭 Senf|1 Glas;🥚 Mayonnaise|1 Glas
🥫 Passierte Tomaten|1 Packung;🍅 Tomatenmark|1 Dose;🫘 Kidneybohnen|1 Dose;🫘 Linsen|1 Dose;🫛 Erbsen|1 Dose;🥥 Kokosmilch|1 Dose;🥒 Saure Gurken|1 Glas;☕ Kaffee|1 Packung;🍵 Tee|1 Packung;🍫 Kakao|1 Packung;🧁 Backpulver|1 Packung;🌾 Hefe
#Tiefkühl
🍕 Pizza;🍟 Pommes|1 Packung;🐟 Fischstäbchen|1 Packung;🍦 Eis|1 Packung;🥦 Tiefkühlgemüse|1 Packung;🫐 Tiefkühlbeeren|1 Packung
#Getränke
💧 Mineralwasser|1 Kasten;🧃 Apfelsaft|1 l;🧃 Orangensaft|1 l;🥤 Cola|1 Flasche;🥤 Limonade|1 Flasche;🧃 Apfelschorle|1 Flasche;🧊 Eistee|1 Flasche;🍺 Bier|1 Kasten;🍷 Wein|1 Flasche;🥂 Sekt|1 Flasche
#Süßes & Snacks
🍫 Schokolade|1 Tafel;🍪 Kekse|1 Packung;🍬 Gummibärchen|1 Tüte;🥔 Chips|1 Tüte;🥜 Nüsse|1 Packung;🍿 Popcorn|1 Tüte;🥨 Salzstangen|1 Packung;🍫 Müsliriegel|1 Packung
#Drogerie
🪥 Zahnpasta;🪥 Zahnbürste;🧴 Shampoo|1 Flasche;🧴 Duschgel|1 Flasche;🧼 Seife;🧴 Deo;🧴 Sonnencreme;🤧 Taschentücher|1 Packung;🩹 Pflaster|1 Packung;👶 Windeln|1 Packung;🧻 Feuchttücher|1 Packung;🪒 Rasierklingen|1 Packung
#Haushalt
🧻 Toilettenpapier|1 Packung;🧻 Küchenrolle|1 Packung;🧴 Spülmittel|1 Flasche;🧼 Waschmittel|1 Packung;🫧 Spülmaschinentabs|1 Packung;🗑️ Müllbeutel|1 Rolle;🧽 Schwämme|1 Packung;🧹 Allzweckreiniger|1 Flasche;🥡 Alufolie|1 Rolle;🥡 Backpapier|1 Rolle;🔋 Batterien|1 Packung;🕯️ Kerzen|1 Packung
#Sonstiges
🐱 Katzenfutter|1 Packung;🐶 Hundefutter|1 Packung;💐 Blumen|1 Bund;🎁 Geschenkpapier|1 Rolle
"""

    val all: List<CatalogItem> = buildList {
        var category = ""
        for (line in ITEMS.lines().map { it.trim() }.filter { it.isNotEmpty() }) {
            if (line.startsWith("#")) { category = line.drop(1); continue }
            line.split(';').forEach { e ->
                val (what, amount) = e.trim().split('|').let { it[0] to (it.getOrNull(1) ?: "1") }
                add(CatalogItem(what.substringAfter(' '), what.substringBefore(' '), category, amount))
            }
        }
    }

    private val byKey = all.associateBy { key(it.name) }

    /** Gleicher Artikel trotz Mehrzahl und Menge: „Bananen“ = „Banane“, „2 Äpfel“ = „Apfel“. */
    fun key(name: String): String {
        val n = ShoppingTerms.key(name).replace('ä', 'a').replace('ö', 'o').replace('ü', 'u').replace("ß", "ss")
        return if (n.length > 4) n.replaceFirst(Regex("(en|n|e|s)$"), "") else n
    }

    fun find(name: String): CatalogItem? = byKey[key(name)]

    fun emoji(name: String, category: String? = null): String = find(name)?.emoji ?: ShoppingEmoji.forItem(name, category)

    fun category(name: String): String? = find(name)?.category ?: ShoppingCategories.guess(name)

    /** Eine Kachel der Auswahl; [favorite] = Herz (als eigener Vorschlag der Liste gespeichert). */
    data class Pick(val name: String, val emoji: String, val category: String, val amount: String, val favorite: Boolean)

    /** Auswahl für eine Liste: Favoriten, dann oft Gekauftes ([terms] dieser Liste), dann das Sortiment; jeder Artikel nur einmal. */
    fun picks(terms: List<ShoppingTermData>): List<Pick> {
        val seen = HashSet<String>()
        val used = terms.filter { ShoppingTerms.suggested(it) }.sortedWith(compareBy<ShoppingTermData> { !it.own }.then(ShoppingTerms.order))
        return used.mapNotNull { t ->
            if (!seen.add(key(t.name))) return@mapNotNull null
            val c = find(t.name)
            Pick(t.name, emoji(t.name), category(t.name) ?: "Sonstiges", c?.amount ?: "1", t.own)
        } + all.filter { key(it.name) !in seen }.map { Pick(it.name, it.emoji, it.category, it.amount, false) }
    }

    /** Suche in [picks]; Treffer am Wortanfang zuerst. */
    fun search(picks: List<Pick>, query: String): List<Pick> {
        val q = ShoppingTerms.key(query)
        if (q.isEmpty()) return picks
        val k = key(query)
        return picks.filter { q in it.name.lowercase(Locale.GERMAN) || key(it.name) == k }
            .sortedBy { p -> p.name.lowercase(Locale.GERMAN).let { if (key(it) == k) 0 else if (it.startsWith(q)) 1 else 2 } }
    }
}
