package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.AddressResult
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Adresssuche und Adresse zu einem Punkt über Nominatim (OpenStreetMap).
 * Der Server fragt stellvertretend an (keine Handy-Daten an Dritte), speichert Ergebnisse 7 Tage
 * und hält die Nutzungsregeln ein: höchstens eine Anfrage pro Sekunde, eigener User-Agent.
 */
class PlaceService(
    private val clock: AppClock,
    private val baseUrl: String = "https://nominatim.openstreetmap.org",
    private val fetch: suspend (url: String, params: Map<String, String>) -> String = defaultFetcher(),
) {
    private data class Cached<T>(val at: Long, val value: T)
    private val searchCache = ConcurrentHashMap<String, Cached<List<AddressResult>>>()
    private val reverseCache = ConcurrentHashMap<String, Cached<AddressResult?>>()
    private val gate = Mutex()
    private var lastCall = 0L

    private suspend fun throttled(url: String, params: Map<String, String>): String = gate.withLock {
        val wait = 1100 - (System.currentTimeMillis() - lastCall)
        if (wait > 0) delay(wait)
        lastCall = System.currentTimeMillis()
        try {
            fetch(url, params)
        } catch (e: Exception) {
            throw ApiException(HttpStatusCode.BadGateway, "places_unavailable", "Adresssuche gerade nicht erreichbar.")
        }
    }

    suspend fun search(query: String, nearLat: Double?, nearLon: Double?): List<AddressResult> {
        val q = query.trim().take(200)
        if (q.length < 3) return emptyList()
        val key = q.lowercase() + "|" + (nearLat?.let { "%.1f,%.1f".format(Locale.ROOT, it, nearLon ?: 0.0) } ?: "")
        searchCache[key]?.takeIf { fresh(it.at) }?.let { return it.value }
        val params = mutableMapOf("q" to q, "format" to "jsonv2", "limit" to "8", "accept-language" to "de", "addressdetails" to "0")
        if (nearLat != null && nearLon != null) {
            // Ergebnisse in der Nähe bevorzugen (nicht ausschließen)
            params["viewbox"] = "%.4f,%.4f,%.4f,%.4f".format(Locale.ROOT, nearLon - 0.5, nearLat + 0.3, nearLon + 0.5, nearLat - 0.3)
        }
        val result = parseSearch(throttled("$baseUrl/search", params))
        searchCache[key] = Cached(clock.now(), result)
        return result
    }

    suspend fun reverse(lat: Double, lon: Double): AddressResult? {
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) throw badRequest("bad_point", "Ungültige Koordinaten.")
        // Auf ca. 10 m runden: bessere Trefferquote im Zwischenspeicher
        val key = "%.4f,%.4f".format(Locale.ROOT, lat, lon)
        reverseCache[key]?.takeIf { fresh(it.at) }?.let { return it.value }
        val text = throttled("$baseUrl/reverse", mapOf("lat" to lat.toString(), "lon" to lon.toString(), "format" to "jsonv2", "accept-language" to "de", "zoom" to "18"))
        val result = parseReverse(text, lat, lon)
        reverseCache[key] = Cached(clock.now(), result)
        return result
    }

    private fun fresh(at: Long) = clock.now() - at < 7 * 86_400_000L

    companion object {
        fun parseSearch(text: String): List<AddressResult> = Json.parseToJsonElement(text).jsonArray.mapNotNull { e ->
            val o = e.jsonObject
            val lat = o["lat"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: return@mapNotNull null
            val lon = o["lon"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: return@mapNotNull null
            AddressResult(shorten(o["display_name"]?.jsonPrimitive?.content ?: return@mapNotNull null), lat, lon)
        }

        fun parseReverse(text: String, lat: Double, lon: Double): AddressResult? {
            val o = Json.parseToJsonElement(text).jsonObject
            if (o["error"] != null) return null
            val a = o["address"]?.jsonObject
            val street = a?.get("road")?.jsonPrimitive?.content
            val number = a?.get("house_number")?.jsonPrimitive?.content
            val place = listOf("city", "town", "village", "suburb").firstNotNullOfOrNull { a?.get(it)?.jsonPrimitive?.content }
            val name = o["name"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() && it != street }
            val label = listOfNotNull(name, listOfNotNull(street, number).joinToString(" ").ifBlank { null }, place).joinToString(", ")
                .ifBlank { o["display_name"]?.jsonPrimitive?.content?.let(::shorten) ?: return null }
            return AddressResult(label, lat, lon)
        }

        /** „Musterstraße 1, Musterstadt, Landkreis, Bundesland, 12345, Deutschland“ → die ersten drei Teile. */
        private fun shorten(display: String) = display.split(", ").take(3).joinToString(", ")

        private fun defaultFetcher(): suspend (String, Map<String, String>) -> String {
            val client = HttpClient(CIO) { install(HttpTimeout) { requestTimeoutMillis = 10_000 } }
            return { url, params ->
                val res = client.get(url) {
                    // Nominatim verlangt einen aussagekräftigen User-Agent (ohne persönliche Daten).
                    header("User-Agent", "Familyplaner-Server/${de.reuschlerit.familyplaner.shared.ApiInfo.VERSION_NAME} (self-hosted family organizer)")
                    params.forEach { (k, v) -> parameter(k, v) }
                }
                if (!res.status.isSuccess()) throw IllegalStateException("HTTP ${res.status.value}")
                res.bodyAsText()
            }
        }
    }
}
