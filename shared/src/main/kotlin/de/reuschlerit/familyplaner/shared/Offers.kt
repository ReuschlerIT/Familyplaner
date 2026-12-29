package de.reuschlerit.familyplaner.shared

import java.util.Locale
import kotlinx.serialization.Serializable

/**
 * Markt für die Angebote der Einkaufsliste 2.0 (0.29.0). [readable] = der Server kann die Angebote lesen, weil der Markt sie
 * auf seiner Seite maschinenlesbar bereitstellt; sonst öffnet die App nur [url] (Sperren umgehen wir nicht).
 */
data class Market(val key: String, val name: String, val short: String, val color: Long, val url: String, val readable: Boolean = false)

object Markets {
    val all = listOf(
        Market("aldi-nord", "Aldi Nord", "Aldi N", 0xFF1E3A8A, "https://www.aldi-nord.de/angebote.html", readable = true),
        Market("aldi-sued", "Aldi Süd", "Aldi S", 0xFF0E7490, "https://www.aldi-sued.de/angebote"),
        Market("lidl", "Lidl", "Lidl", 0xFF1D4ED8, "https://www.lidl.de/c/online-prospekte/s10005610"),
        Market("rewe", "Rewe", "Rewe", 0xFFB91C1C, "https://www.rewe.de/angebote/"),
        Market("penny", "Penny", "Penny", 0xFFC2410C, "https://www.penny.de/angebote", readable = true),
        Market("edeka", "Edeka", "Edeka", 0xFF1E40AF, "https://www.edeka.de/angebote.jsp"),
        Market("kaufland", "Kaufland", "Kaufl.", 0xFF991B1B, "https://filiale.kaufland.de/angebote.html"),
        Market("netto", "Netto", "Netto", 0xFFA16207, "https://www.netto-online.de/filialangebote"),
    )

    fun find(key: String) = all.firstOrNull { it.key == key }
}

@Serializable
data class OfferDto(
    val market: String,
    val name: String,
    val brand: String? = null,
    /** Packung und nähere Angaben, z. B. „250-g-Packung“. */
    val detail: String? = null,
    val price: Double,
    /** Vergleichspreis, nur wenn der Markt selbst einen nennt; [oldLabel] = was er bedeutet, z. B. „UVP“. */
    val oldPrice: Double? = null,
    val oldLabel: String? = null,
    /** Grundpreis, z. B. „5,96 €/kg“. */
    val unitPrice: String? = null,
    /** Gültig von/bis (ISO-Datum). */
    val from: String? = null,
    val until: String? = null,
    /** z. B. „Nur mit App“ */
    val condition: String? = null,
) {
    val saving: Double get() = oldPrice?.let { it - price }?.takeIf { it > 0.004 } ?: 0.0
}

/** Angebote je Markt; [failed] = Märkte, deren Seite gerade nicht lesbar war. */
@Serializable
data class OffersResponse(val offers: List<OfferDto> = emptyList(), val failed: List<String> = emptyList())

/** Ordnet Angebote den Artikeln der Einkaufsliste zu. */
object OfferMatcher {
    private fun fold(s: String) = s.lowercase(Locale.GERMAN).replace('ä', 'a').replace('ö', 'o').replace('ü', 'u').replace("ß", "ss").replace('é', 'e')

    /** Wörter; bei „Coca-Cola“ oder „Joghurt-Butter“ zählt nur der letzte Teil, denn er sagt, was es ist. */
    private fun words(name: String) = fold(name).split(Regex("[^a-z\\-]+")).map { it.trim('-').substringAfterLast('-') }.filter { it.length >= 2 }

    // Klingt ähnlich, ist aber etwas anderes
    private val other = Regex("(kartoffel|nudel|fleisch|krabben|eier|geflugel|farmer|kraut|gurken|feinkost|wurst|obst|thunfisch)salat|buttermilch|kokosmilch|sonnenmilch|korpermilch|milchreis|" +
        "granatapfel|gluhbirne|leberkase|kokosnuss|muskatnuss|badesalz|schwein|backfisch|puderzucker|uberraschungseier|knallerbse|trinkgenuss|pfannkuchen|actimel|schokoladeneier|preis")
    // Kommt das irgendwo im Namen vor, ist es keiner der bekannten Artikel
    private val never = Regex("whiske?y|likor|zubehor|burste|piccolini|weissbier-|zero zucker|sahne-rolle")
    private val synonyms = mapOf(
        "rama" to "Margarine",
        "vollmilch" to "Milch", "toastbrot" to "Toast", "buttertoast" to "Toast", "emmentaler" to "Käse", "edamer" to "Käse", "kasescheiben" to "Käse", "kaseaufschnitt" to "Käse", "reibekase" to "Käse",
        "pils" to "Bier", "pilsener" to "Bier", "pilsner" to "Bier", "helles" to "Bier", "weizen" to "Bier", "wasser" to "Mineralwasser", "hahnchenbrust" to "Hähnchen", "hahnchenbrustfilet" to "Hähnchen",
        "hahnchenschenkel" to "Hähnchen", "pasta" to "Nudeln", "penne" to "Nudeln", "fusilli" to "Nudeln", "rotwein" to "Wein", "weisswein" to "Wein", "prosecco" to "Sekt", "klopapier" to "Toilettenpapier",
        "kaffeebohnen" to "Kaffee", "caffe" to "Kaffee", "speiseeis" to "Eis", "eiscreme" to "Eis", "freilandeier" to "Eier", "fruchtetee" to "Tee", "krautertee" to "Tee", "karotten" to "Möhren",
        "speisekartoffeln" to "Kartoffeln", "rinderhackfleisch" to "Hackfleisch", "tafeltrauben" to "Trauben", "clementinen" to "Mandarinen", "eisbergsalat" to "Salat", "waschpulver" to "Waschmittel",
        "colorwaschmittel" to "Waschmittel", "vollwaschmittel" to "Waschmittel", "zahncreme" to "Zahnpasta", "wiener" to "Würstchen", "bratwurst" to "Würstchen", "rucola" to "Salat",
    )
    private val catalog = ShoppingCatalog.all.map { it to words(it.name).map { w -> ShoppingCatalog.key(w) } }
    private val single = catalog.filter { it.second.size == 1 }.associate { it.second[0] to it.first }
    private val phrases = catalog.filter { it.second.size > 1 }

    /** Was ist das? Das erste Wort im Namen, das ein bekannter Artikel ist („Pizza Tomate Mozzarella“ → Pizza). */
    fun product(offerName: String): CatalogItem? {
        if (never.containsMatchIn(fold(offerName))) return null
        val w = words(offerName)
        val keys = w.map { ShoppingCatalog.key(it) }
        phrases.firstOrNull { keys.containsAll(it.second) }?.let { return it.first }
        for ((i, word) in w.withIndex()) {
            if (other.containsMatchIn(word)) return null
            single[keys[i]]?.let { return it }
            synonyms[word]?.let { return ShoppingCatalog.find(it) }
            // Zusammengesetzt: „Rispentomaten“ → Tomate, „Speisequark“ → Quark
            single.entries.filter { (k, _) -> k.length >= 4 && (keys[i].endsWith(k) || word.endsWith(k)) }.maxByOrNull { it.key.length }?.let { return it.value }
        }
        return null
    }

    /** Einmal je Angebotsstand anlegen, danach für jeden Artikel fragen. */
    class Index(private val offers: List<OfferDto>) {
        private val byProduct = offers.groupBy { product(it.name)?.name }
        private val keys by lazy { offers.associateWith { o -> words(o.name).map { ShoppingCatalog.key(it) } } }

        /** Passende Angebote, größte Ersparnis zuerst, dann der günstigste Preis. */
        fun forItem(name: String): List<OfferDto> {
            val item = ShoppingAmount.split(name).first
            val known = ShoppingCatalog.find(item)
            val found = if (known != null) byProduct[known.name].orEmpty() else {
                val want = words(item).filter { it.length >= 3 }.map { ShoppingCatalog.key(it) }
                if (want.isEmpty()) emptyList() else offers.filter { o -> want.all { w -> keys.getValue(o).any { it == w || (w.length >= 4 && it.endsWith(w)) } } }
            }
            return found.sortedWith(compareBy({ -it.saving }, { it.price }))
        }
    }
}
