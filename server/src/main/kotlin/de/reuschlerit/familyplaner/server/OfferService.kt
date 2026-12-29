package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import org.slf4j.LoggerFactory

import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Wochenangebote für die Einkaufsliste 2.0 (0.29.0). Gelesen wird nur die öffentliche Angebotsseite des Marktes, höchstens alle
 * [REFRESH_MS] und mit ehrlicher Kennung. Lehnt eine Seite ab, bleibt der Markt für [RETRY_MS] außen vor.
 */
class OfferService(private val clock: AppClock, private val fetcher: WebFetcher = WebFetcher()) {
    private class State(val offers: List<OfferDto>, val at: Long, val ok: Boolean)

    private val log = LoggerFactory.getLogger(OfferService::class.java)
    private val states = ConcurrentHashMap<String, State>()
    private val locks = ConcurrentHashMap<String, Mutex>()

    suspend fun offers(markets: Collection<String>): OffersResponse {
        val wanted = markets.mapNotNull { Markets.find(it) }.filter { it.readable }.distinct()
        val states = coroutineScope { wanted.map { m -> async { m.key to load(m) } }.map { it.await() } }
        val today = java.time.Instant.ofEpochMilli(clock.now()).atZone(ZoneId.of("Europe/Berlin")).toLocalDate().toString()
        return OffersResponse(
            states.flatMap { (_, s) -> s.offers }.filter { it.until == null || it.until!! >= today },
            states.filter { !it.second.ok }.map { it.first },
        )
    }

    private suspend fun load(m: Market): State = locks.getOrPut(m.key) { Mutex() }.withLock {
        val now = clock.now()
        val old = states[m.key]
        if (old != null && now - old.at < (if (old.ok) REFRESH_MS else RETRY_MS)) return old
        val fresh = try {
            val page = fetcher.fetch(m.url, 6_000_000, "text/html").bytes.toString(Charsets.UTF_8)
            val l = when (m.key) { "aldi-nord" -> aldiNord(page); "penny" -> penny(page); else -> emptyList() }
            if (l.isEmpty()) log.warn("Angebote von {}: keine gefunden, hat sich die Seite geändert?", m.name)
            State(l.ifEmpty { old?.offers.orEmpty() }, now, l.isNotEmpty())
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            log.warn("Angebote von {} nicht lesbar: {}", m.name, e.message)
            State(old?.offers.orEmpty(), now, false)
        }
        states[m.key] = fresh
        fresh
    }

    companion object {
        const val REFRESH_MS = 8 * 3_600_000L
        const val RETRY_MS = 2 * 3_600_000L
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }
        private val nextData = Regex("<script id=\"__NEXT_DATA__\"[^>]*>(.*?)</script>", RegexOption.DOT_MATCHES_ALL)
        private val ldJson = Regex("<script[^>]*application/ld\\+json[^>]*>(.*?)</script>", RegexOption.DOT_MATCHES_ALL)

        private fun JsonElement?.obj() = this as? JsonObject
        private fun JsonElement?.arr() = (this as? JsonArray).orEmpty()
        private fun JsonElement?.text() = (this as? JsonPrimitive)?.contentOrNull?.let { RecipeParser.decodeEntities(it).replace(Regex("\\s+"), " ").trim() }?.ifEmpty { null }
        private fun JsonElement?.price() = (this as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.takeIf { it > 0 && it < 100_000 }
        private fun JsonElement?.date() = text()?.take(10)?.takeIf { runCatching { LocalDate.parse(it) }.isSuccess }
        private fun euro(d: Double) = String.format(Locale.GERMANY, "%.2f €", d)

        /** Aldi Nord: Daten der Seite im Next.js-Block. */
        fun aldiNord(page: String): List<OfferDto> {
            val root = nextData.find(page)?.groupValues?.get(1)?.let { runCatching { json.parseToJsonElement(it) }.getOrNull() }.obj() ?: return emptyList()
            val api = root["props"].obj()?.get("pageProps").obj()?.get("apiData").let { it as? JsonPrimitive }?.contentOrNull ?: return emptyList()
            val calls = runCatching { json.parseToJsonElement(api) }.getOrNull().arr()
            val map = calls.map { it.arr() }.firstOrNull { it.getOrNull(0).text() == "OFFER_GET" }?.getOrNull(1).obj()?.get("res").obj()?.get("algoliaDataMap").obj() ?: return emptyList()
            return map.values.mapNotNull { e ->
                val o = e.obj() ?: return@mapNotNull null
                val p = o["promotionPrices"].arr().firstOrNull().obj() ?: o["currentPrice"].obj() ?: return@mapNotNull null
                val strike = p["strikePrice"].obj()
                val base = p["basePrice"].arr().firstOrNull().obj()
                OfferDto(
                    market = "aldi-nord", name = o["name"].text() ?: return@mapNotNull null, brand = o["brandName"].text(),
                    detail = listOfNotNull(o["salesUnit"].text(), o["shortDescription"].text()?.take(120)).joinToString(" · ").ifEmpty { null },
                    price = p["priceValue"].price() ?: return@mapNotNull null,
                    oldPrice = strike?.get("strikePriceValue").price(), oldLabel = strike?.get("strikePriceLabel").text(),
                    unitPrice = base?.get("basePriceValue").price()?.let { v -> base?.get("basePriceScale").text()?.let { "${euro(v)}/$it" } },
                    from = p["validFromLocalDate"].date(), until = p["validUntilLocalDate"].date(),
                )
            }.distinct()
        }

        /** Penny: Angebote als schema.org-Daten (OfferCatalog → Product → Offer). */
        fun penny(page: String): List<OfferDto> = ldJson.findAll(page).mapNotNull { runCatching { json.parseToJsonElement(it.groupValues[1].trim()) }.getOrNull().obj() }
            .flatMap { it["@graph"].arr().asSequence() }.mapNotNull { it.obj() }.filter { it["@type"].text() == "OfferCatalog" }
            .flatMap { it["itemListElement"].arr().asSequence() }.mapNotNull { e ->
                val o = e.obj()?.get("item").obj() ?: return@mapNotNull null
                val offer = o["offers"].let { it.obj() ?: it.arr().firstOrNull().obj() } ?: return@mapNotNull null
                // „je 150 g (1 kg = 9.93)“ → Packung und Grundpreis
                val text = o["description"].text()
                val base = text?.let { Regex("\\((?:1 )?([\\p{L} ]+?|\\d+ ?\\p{L}+) = (\\d+[.,]\\d+)\\)").find(it) }
                OfferDto(
                    market = "penny", name = o["name"].text() ?: return@mapNotNull null,
                    detail = (if (base != null) text!!.replace(base.value, "") else text)?.trim()?.take(140)?.ifEmpty { null },
                    price = offer["price"].price() ?: return@mapNotNull null,
                    unitPrice = base?.let { b -> b.groupValues[2].replace(',', '.').toDoubleOrNull()?.let { "${euro(it)}/${b.groupValues[1].trim()}" } },
                    from = offer["validFrom"].date(), until = (offer["validThrough"] ?: offer["priceValidUntil"]).date(), condition = offer["description"].text()?.take(60),
                )
            }.distinct().toList()
    }
}
