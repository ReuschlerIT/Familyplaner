package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.serialization.json.*
import java.util.concurrent.ConcurrentHashMap

/**
 * Wetter über Open-Meteo (ohne API-Schlüssel). Der Server fragt stellvertretend an und speichert das Ergebnis
 * 30 Minuten zwischen – die Handys verraten ihren Standort so keinem Dritten.
 */
class WeatherService(
    private val clock: AppClock,
    /** Austauschbar für Tests: lädt eine URL mit Parametern und liefert den Text. */
    private val fetch: suspend (url: String, params: Map<String, String>) -> String = defaultFetcher(),
) {
    private data class Cached(val at: Long, val value: WeatherResponse)
    private val cache = ConcurrentHashMap<String, Cached>()

    suspend fun weather(family: FamilyDto): WeatherResponse {
        val lat = family.latitude
        val lon = family.longitude
        if (lat == null || lon == null) throw ApiException(HttpStatusCode.Conflict, "no_location", "Bitte zuerst den Wohnort unter „Mehr → Familie“ festlegen.")
        return weatherAt(lat, lon, family.placeName ?: "Zuhause", family.timezone)
    }

    /** Wetter für einen beliebigen Ort (z. B. Urlaubsziel). */
    suspend fun weatherAt(lat: Double, lon: Double, placeName: String, timezone: String): WeatherResponse {
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) throw badRequest("bad_point", "Ungültige Koordinaten.")
        val key = "%.3f,%.3f".format(java.util.Locale.ROOT, lat, lon)
        cache[key]?.takeIf { clock.now() - it.at < 30 * 60_000 }?.let { return it.value.copy(placeName = placeName) }

        val text = try {
            fetch(
                "https://api.open-meteo.com/v1/forecast",
                mapOf(
                    "latitude" to lat.toString(),
                    "longitude" to lon.toString(),
                    "current" to "temperature_2m,weather_code",
                    "daily" to "weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max",
                    "timezone" to timezone,
                    "forecast_days" to "7",
                ),
            )
        } catch (e: ApiException) {
            throw e
        } catch (e: Exception) {
            cache[key]?.let { return it.value } // lieber alte Daten als gar keine
            throw ApiException(HttpStatusCode.BadGateway, "weather_unavailable", "Wetterdienst gerade nicht erreichbar.")
        }
        val result = parseForecast(text, placeName, clock.now())
        cache[key] = Cached(clock.now(), result)
        return result
    }

    suspend fun geocode(query: String): List<GeoPlace> {
        if (query.trim().length < 2) return emptyList()
        val text = try {
            fetch("https://geocoding-api.open-meteo.com/v1/search", mapOf("name" to query.trim(), "count" to "8", "language" to "de", "format" to "json"))
        } catch (e: Exception) {
            throw ApiException(HttpStatusCode.BadGateway, "geocode_unavailable", "Ortssuche gerade nicht erreichbar.")
        }
        return parseGeocode(text)
    }

    companion object {
        fun parseForecast(text: String, placeName: String, now: Long): WeatherResponse {
            val root = FamilyJson.parseToJsonElement(text).jsonObject
            val current = root["current"]!!.jsonObject
            val daily = root["daily"]!!.jsonObject
            fun arr(name: String) = daily[name]!!.jsonArray
            val dates = arr("time").map { it.jsonPrimitive.content }
            val codes = arr("weather_code").map { it.jsonPrimitive.intOrNull ?: 0 }
            val max = arr("temperature_2m_max").map { it.jsonPrimitive.doubleOrNull ?: 0.0 }
            val min = arr("temperature_2m_min").map { it.jsonPrimitive.doubleOrNull ?: 0.0 }
            val rain = arr("precipitation_probability_max").map { it.jsonPrimitive.intOrNull ?: 0 }
            val days = dates.indices.map { i -> WeatherDay(dates[i], codes[i], min[i], max[i], rain[i]) }
            val currentCode = current["weather_code"]?.jsonPrimitive?.intOrNull ?: codes.firstOrNull() ?: 0
            val today = days.first()
            return WeatherResponse(
                placeName = placeName,
                currentTemp = current["temperature_2m"]?.jsonPrimitive?.doubleOrNull ?: today.maxTemp,
                currentCode = currentCode,
                description = WeatherTips.describe(currentCode),
                tip = WeatherTips.tip(today.minTemp, today.maxTemp, today.rainProbability, today.code),
                days = days,
                fetchedAt = now,
            )
        }

        fun parseGeocode(text: String): List<GeoPlace> {
            val results = FamilyJson.parseToJsonElement(text).jsonObject["results"]?.jsonArray ?: return emptyList()
            return results.map { it.jsonObject }.map { o ->
                GeoPlace(
                    name = o["name"]!!.jsonPrimitive.content,
                    region = o["admin1"]?.jsonPrimitive?.contentOrNull,
                    country = o["country"]?.jsonPrimitive?.contentOrNull,
                    latitude = o["latitude"]!!.jsonPrimitive.double,
                    longitude = o["longitude"]!!.jsonPrimitive.double,
                )
            }
        }

        private fun defaultFetcher(): suspend (String, Map<String, String>) -> String {
            val client = HttpClient(CIO) { install(HttpTimeout) { requestTimeoutMillis = 10_000 } }
            return { url, params ->
                val res = client.get(url) { params.forEach { (k, v) -> parameter(k, v) } }
                if (!res.status.isSuccess()) throw IllegalStateException("HTTP ${res.status.value}")
                res.bodyAsText()
            }
        }
    }
}
