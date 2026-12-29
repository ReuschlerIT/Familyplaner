package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable

private fun shoppingId(key: String): String = java.util.UUID.nameUUIDFromBytes(key.toByteArray()).toString()

/** Eine benannte Einkaufsliste (0.28.0). Die Einträge verweisen mit [ShoppingItemData.listId] auf sie. */
@Serializable
data class ShoppingListData(val name: String) {
    companion object {
        const val DEFAULT_NAME = "Einkaufsliste"
        const val MAX_NAME = 40

        /**
         * Hauptliste der Familie: gibt es immer, auch ohne Datensatz (der entsteht erst beim Umbenennen). Hier landet alles
         * ohne Liste: Einträge aus Vorrat, Infoscreen und Chat, von älteren Apps und von inzwischen gelöschten Listen.
         */
        fun defaultId(familyId: String) = shoppingId("shopping_list:$familyId")
    }
}

/** Ein Artikel für die Vorschläge einer Liste, je Liste und Name genau einmal (0.28.1). Gezählt wird nur auf dem Server. */
@Serializable
data class ShoppingTermData(
    val name: String,
    /** So oft wurde der Artikel auf dieser Liste eingegeben; bleibt beim Leeren der Liste erhalten. */
    val count: Int = 0,
    /** Selbst hinzugefügt: wird immer vorgeschlagen. */
    val own: Boolean = false,
    /** Entfernt: wird nicht mehr vorgeschlagen, bis jemand ihn wieder hinzufügt. */
    val hidden: Boolean = false,
    /** Liste, für die der Vorschlag gilt (leer nur bei Datensätzen aus 0.28.0). */
    val listId: String = "",
) {
    companion object {
        fun idFor(familyId: String, listId: String, name: String) = shoppingId("shopping_suggestion:$familyId:$listId:" + ShoppingTerms.key(name))
    }
}

/** Vorschläge einer Einkaufsliste aus den dort am häufigsten eingegebenen Artikeln. */
object ShoppingTerms {
    const val MAX_NAME = 60

    private val amount = Regex(
        "^\\d+([.,/]\\d+)?\\s*(x|×|kg|kilo|g|gramm|l|ml|liter|stück|stk\\.?|pck\\.?|pack|packung(en)?|päckchen|dosen?|flaschen?|gläser|glas|becher|tüten?|tafeln?|rollen?|netze?|kartons?|kisten?|kästen|kasten|bund|beutel)?\\s+(?=\\p{L})",
        RegexOption.IGNORE_CASE,
    )

    /** Artikel ohne Menge davor: „2x Milch“ und „1 l Milch“ zählen beide als „Milch“. */
    fun clean(name: String): String {
        val n = name.trim().replace(Regex("\\s+"), " ")
        return n.replaceFirst(amount, "").ifEmpty { n }.take(MAX_NAME).trim()
    }

    /** Vergleichsschlüssel (Groß- und Kleinschreibung egal). */
    fun key(name: String): String = clean(name).lowercase(java.util.Locale.GERMAN)

    fun suggested(t: ShoppingTermData): Boolean = !t.hidden && (t.own || t.count > 0)

    /** Reihenfolge: am häufigsten eingegeben zuerst, bei Gleichstand die eigenen, dann nach Alphabet. */
    val order: Comparator<ShoppingTermData> = compareBy({ -it.count }, { !it.own }, { it.name.lowercase(java.util.Locale.GERMAN) })

    /** Vorschläge zu [query] (leer = alle); [onList] = Artikel, die schon offen auf der Liste stehen. */
    fun suggest(terms: List<ShoppingTermData>, query: String, onList: Collection<String> = emptyList(), limit: Int = 30): List<ShoppingTermData> {
        val taken = onList.mapTo(HashSet()) { key(it) }
        val q = key(query)
        return terms.filter { suggested(it) && key(it.name) !in taken && (q.isEmpty() || q in key(it.name)) }
            .sortedWith(compareBy<ShoppingTermData> { q.isNotEmpty() && !key(it.name).startsWith(q) }.then(order))
            .take(limit)
    }
}

/** Kategorien der Einkaufsliste mit einfacher automatischer Zuordnung nach Stichworten. */
object ShoppingCategories {
    val all = listOf(
        "Obst & Gemüse", "Brot & Backwaren", "Milch & Käse", "Fleisch & Fisch", "Vorrat",
        "Tiefkühl", "Getränke", "Süßes & Snacks", "Drogerie", "Haushalt", "Sonstiges",
    )

    private val keywords: Map<String, List<String>> = mapOf(
        "Obst & Gemüse" to listOf("apfel", "äpfel", "banane", "birne", "tomate", "gurke", "salat", "kartoffel", "zwiebel", "möhre", "karotte", "paprika", "zitrone", "orange", "traube", "beere", "obst", "gemüse", "brokkoli", "zucchini", "knoblauch", "pilz", "avocado", "kiwi", "mango"),
        "Brot & Backwaren" to listOf("brot", "brötchen", "toast", "semmel", "croissant", "brezel", "kuchen"),
        "Milch & Käse" to listOf("milch", "käse", "joghurt", "quark", "butter", "sahne", "ei", "eier", "schmand", "frischkäse", "mozzarella"),
        "Fleisch & Fisch" to listOf("fleisch", "hack", "wurst", "schinken", "salami", "hähnchen", "huhn", "pute", "fisch", "lachs", "thunfisch", "würstchen", "schnitzel", "steak"),
        "Vorrat" to listOf("nudel", "spaghetti", "reis", "mehl", "zucker", "salz", "öl", "essig", "konserve", "dose", "müsli", "haferflocken", "honig", "marmelade", "ketchup", "senf", "gewürz", "kaffee", "tee"),
        "Tiefkühl" to listOf("tk", "tiefkühl", "pizza", "eis", "pommes", "fischstäbchen"),
        "Getränke" to listOf("wasser", "saft", "cola", "limo", "bier", "wein", "sprudel", "schorle"),
        "Süßes & Snacks" to listOf("schokolade", "keks", "chips", "gummibärchen", "bonbon", "süß", "snack", "nüsse"),
        "Drogerie" to listOf("shampoo", "zahnpasta", "zahnbürste", "seife", "duschgel", "deo", "windel", "creme", "pflaster", "taschentuch"),
        "Haushalt" to listOf("spülmittel", "waschmittel", "klopapier", "toilettenpapier", "küchenrolle", "müllbeutel", "schwamm", "reiniger", "batterie", "alufolie"),
    )

    fun guess(name: String): String? {
        val n = name.lowercase()
        val words = n.split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
        return keywords.entries.firstOrNull { (_, keys) ->
            keys.any { k -> if (k.length <= 3) k in words else n.contains(k) }
        }?.key
    }
}

/** Bildchen (Emoji) für die Kinder-Einkaufsliste – nach Stichwort, sonst nach Kategorie. */
object ShoppingEmoji {
    private val words: List<Pair<List<String>, String>> = listOf(
        listOf("apfel", "äpfel") to "🍎", listOf("banane") to "🍌", listOf("birne") to "🍐", listOf("traube") to "🍇",
        listOf("erdbeer") to "🍓", listOf("himbeer", "heidelbeer", "blaubeer", "beere") to "🫐", listOf("orange", "mandarine", "clementine") to "🍊",
        listOf("zitrone", "limette") to "🍋", listOf("kiwi") to "🥝", listOf("mango") to "🥭", listOf("ananas") to "🍍", listOf("melone") to "🍉",
        listOf("kirsch") to "🍒", listOf("pfirsich", "nektarine") to "🍑", listOf("tomate") to "🍅", listOf("gurke") to "🥒",
        listOf("salat") to "🥬", listOf("brokkoli") to "🥦", listOf("möhre", "karotte", "möhren") to "🥕", listOf("kartoffel") to "🥔",
        listOf("zwiebel") to "🧅", listOf("knoblauch") to "🧄", listOf("paprika") to "🫑", listOf("mais") to "🌽", listOf("pilz", "champignon") to "🍄",
        listOf("avocado") to "🥑", listOf("aubergine") to "🍆", listOf("brötchen", "semmel") to "🥯", listOf("brezel") to "🥨",
        listOf("croissant") to "🥐", listOf("toast", "brot") to "🍞", listOf("milch") to "🥛", listOf("käse", "mozzarella", "gouda") to "🧀",
        listOf("butter") to "🧈", listOf("ei", "eier") to "🥚", listOf("joghurt", "quark", "pudding") to "🍶", listOf("sahne") to "🥛",
        listOf("hähnchen", "huhn", "chicken", "pute") to "🍗", listOf("wurst", "würstchen", "salami") to "🌭", listOf("schinken", "speck") to "🥓",
        listOf("hack", "fleisch", "steak", "schnitzel") to "🥩", listOf("fischstäbchen", "fisch", "lachs", "thunfisch") to "🐟",
        listOf("garnele", "shrimp") to "🦐", listOf("nudel", "spaghetti", "pasta") to "🍝", listOf("reis") to "🍚", listOf("mehl") to "🌾",
        listOf("zucker") to "🧂", listOf("salz", "pfeffer", "gewürz") to "🧂", listOf("öl") to "🫒", listOf("honig") to "🍯",
        listOf("marmelade", "nutella", "aufstrich") to "🍯", listOf("müsli", "haferflocken", "cornflakes") to "🥣", listOf("ketchup") to "🍅",
        listOf("kaffee") to "☕", listOf("tee") to "🍵", listOf("pizza") to "🍕", listOf("pommes") to "🍟", listOf("eis") to "🍦",
        listOf("wasser", "sprudel") to "💧", listOf("saft", "schorle") to "🧃", listOf("cola", "limo") to "🥤", listOf("bier") to "🍺",
        listOf("wein") to "🍷", listOf("schokolade") to "🍫", listOf("keks", "kekse") to "🍪", listOf("kuchen", "torte") to "🍰",
        listOf("chips") to "🥔", listOf("gummibärchen", "bonbon") to "🍬", listOf("nüsse", "erdnuss") to "🥜", listOf("popcorn") to "🍿",
        listOf("zahnpasta", "zahnbürste") to "🪥", listOf("shampoo", "duschgel", "seife") to "🧴", listOf("windel") to "👶",
        listOf("pflaster") to "🩹", listOf("taschentuch", "taschentücher") to "🤧", listOf("klopapier", "toilettenpapier") to "🧻",
        listOf("küchenrolle") to "🧻", listOf("müllbeutel") to "🗑️", listOf("schwamm") to "🧽", listOf("waschmittel", "spülmittel", "reiniger") to "🧼",
        listOf("batterie") to "🔋", listOf("katzenfutter", "hundefutter", "futter") to "🐾", listOf("blume") to "💐",
    )

    private val byCategory = mapOf(
        "Obst & Gemüse" to "🥗", "Brot & Backwaren" to "🍞", "Milch & Käse" to "🥛", "Fleisch & Fisch" to "🍖", "Vorrat" to "🥫",
        "Tiefkühl" to "🧊", "Getränke" to "🥤", "Süßes & Snacks" to "🍬", "Drogerie" to "🧴", "Haushalt" to "🧽",
    )

    fun forItem(name: String, category: String? = null): String {
        val n = name.lowercase()
        val tokens = n.split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
        // Bei zusammengesetzten Wörtern bestimmt der letzte Teil, was es ist („Apfelsaft“ → Saft, „Zahnpasta“ → Zahnpasta):
        // gewählt wird der Treffer, der am weitesten hinten endet, bei Gleichstand der längere.
        var best: Triple<Int, Int, String>? = null
        for ((keys, emoji) in words) for (k in keys) {
            val end = if (k.length <= 3) {
                if (k in tokens) n.lastIndexOf(k) + k.length else -1
            } else n.lastIndexOf(k).let { if (it < 0) -1 else it + k.length }
            if (end < 0) continue
            val b = best
            if (b == null || end > b.first || (end == b.first && k.length > b.second)) best = Triple(end, k.length, emoji)
        }
        best?.let { return it.third }
        return byCategory[category ?: ShoppingCategories.guess(name)] ?: "🛒"
    }
}
