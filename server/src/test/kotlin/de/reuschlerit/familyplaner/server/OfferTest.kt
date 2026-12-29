package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import kotlinx.coroutines.runBlocking
import java.io.File
import java.time.LocalDate
import kotlin.test.*

/** Angebote der Märkte für die Einkaufsliste 2.0 (0.29.0); nachgebaute Seiten, keine echten Abrufe. */
class OfferTest {
    private val until = LocalDate.now().plusDays(4).toString()

    private fun aldi(end: String = until): String {
        val api = """[["OFFER_GET",{"req":{},"res":{"algoliaDataMap":{"1":{"name":"Rispentomaten","brandName":"HOF ","salesUnit":"500-g-Schale","shortDescription":"Klasse I",
            "promotionPrices":[{"priceValue":1.49,"strikePrice":{"strikePriceValue":1.99,"strikePriceLabel":"UVP"},"basePrice":[{"basePriceValue":2.98,"basePriceScale":"kg"}],"validFromLocalDate":"2026-12-28","validUntilLocalDate":"$end"}]},
            "2":{"name":"Ohne Preis","promotionPrices":[]}}}}]]"""
        val quoted = kotlinx.serialization.json.JsonPrimitive(api).toString()
        return """<html><script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"apiData":$quoted}}}</script></html>"""
    }

    private val penny = """<script type="application/ld+json">{"@graph":[{"@type":"Organization","name":"X"},{"@type":"OfferCatalog","name":"Kühlregal","itemListElement":[
        {"@type":"ListItem","item":{"@type":"Product","name":"Butter &amp; mehr","description":"je 250 g (1 kg = 5.96)","offers":{"@type":"Offer","price":"1.49","validFrom":"2026-12-28","validThrough":"$until","description":"Nur mit App"}}},
        {"@type":"ListItem","item":{"@type":"Product","name":"Kaputt"}}]}]}</script><script type="application/ld+json">{kaputt</script>"""

    @Test
    fun pagesAreRead() {
        val a = OfferService.aldiNord(aldi()).single()
        assertEquals(OfferDto("aldi-nord", "Rispentomaten", "HOF", "500-g-Schale · Klasse I", 1.49, 1.99, "UVP", "2,98 €/kg", "2026-12-28", until), a)
        assertEquals(0.5, a.saving, 0.001)
        assertEquals(OfferDto("penny", "Butter & mehr", null, "je 250 g", 1.49, unitPrice = "5,96 €/kg", from = "2026-12-28", until = until, condition = "Nur mit App"), OfferService.penny(penny).single())
        assertTrue(OfferService.aldiNord("<html>Access Denied</html>").isEmpty())
        assertTrue(OfferService.penny("").isEmpty())
    }

    @Test
    fun onlyReadableMarketsAreFetchedAndCached() = runBlocking {
        val asked = mutableListOf<String>()
        var blocked = false
        val fake = object : WebFetcher() {
            override suspend fun fetch(url: String, maxBytes: Int, accept: String): Fetched {
                asked += url
                if (blocked || "penny" in url) throw ApiException(io.ktor.http.HttpStatusCode.BadGateway, "fetch_failed", "403")
                return Fetched(aldi().toByteArray(), "text/html", url)
            }
        }
        val clock = AppClock()
        val service = OfferService(clock, fake)
        val all = Markets.all.map { it.key } + "gibtsnicht"
        val first = service.offers(all)
        assertEquals(1, first.offers.size); assertEquals(listOf("penny"), first.failed)
        // Rewe, Lidl usw. werden nie abgerufen; auch der abgelehnte Markt wird nicht gleich wieder gefragt
        assertEquals(setOf("https://www.aldi-nord.de/angebote.html", "https://www.penny.de/angebote"), asked.toSet())
        service.offers(all); assertEquals(2, asked.size)
        // Später nicht mehr erreichbar: der letzte Stand bleibt
        clock.offsetMillis = OfferService.REFRESH_MS + 1; blocked = true
        assertEquals(1, service.offers(listOf("aldi-nord")).offers.size)
        assertEquals(listOf("aldi-nord"), service.offers(listOf("aldi-nord")).failed)
    }

    /** Nur von Hand: Zuordnung an echten, lokal gespeicherten Seiten ansehen (FP_OFFER_PAGES=Ordner). */
    @Test
    fun showRealPages() {
        val dir = System.getenv("FP_OFFER_PAGES")?.let(::File) ?: return
        val l = OfferService.aldiNord(File(dir, "aldinord.html").readText()) + OfferService.penny(File(dir, "penny.html").readText())
        val out = StringBuilder("${l.size} Angebote\n")
        l.groupBy { OfferMatcher.product(it.name)?.name ?: "~" }.toSortedMap().forEach { (k, v) -> out.append("$k: ${v.joinToString(" | ") { it.name }}\n") }
        File(dir, "match.txt").writeText(out.toString())
    }
}
