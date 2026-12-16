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
    private data class CachedDetails(val at: Long, val value: WeatherDetails)
    private val detailCache = ConcurrentHashMap<String, CachedDetails>()

    /** Ausführliches Wetter (Wetter-Seite): Stunden, 16 Tage, Wind, Luftdruck, UV, Luftqualität, Pollen. 15 Minuten zwischengespeichert. */
    suspend fun details(lat: Double, lon: Double, placeName: String, timezone: String): WeatherDetails {
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) throw badRequest("bad_point", "Ungültige Koordinaten.")
        val key = "%.3f,%.3f".format(java.util.Locale.ROOT, lat, lon)
        detailCache[key]?.takeIf { clock.now() - it.at < 15 * 60_000 }?.let { return it.value.copy(placeName = placeName) }
        val forecast = try {
            fetch(
                "https://api.open-meteo.com/v1/forecast",
                mapOf(
                    "latitude" to lat.toString(), "longitude" to lon.toString(),
                    "current" to "temperature_2m,apparent_temperature,weather_code,is_day,relative_humidity_2m,dew_point_2m,pressure_msl,wind_speed_10m,wind_direction_10m,wind_gusts_10m,visibility,uv_index,cloud_cover",
                    "hourly" to "temperature_2m,weather_code,precipitation_probability,is_day,pressure_msl",
                    "daily" to "weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,precipitation_sum,sunrise,sunset,uv_index_max",
                    "timezone" to timezone, "timeformat" to "unixtime", "past_days" to "1", "forecast_days" to "16",
                    "wind_speed_unit" to "kmh",
                ),
            )
        } catch (e: ApiException) {
            throw e
        } catch (e: Exception) {
            detailCache[key]?.let { return it.value.copy(placeName = placeName) }
            throw ApiException(HttpStatusCode.BadGateway, "weather_unavailable", "Wetterdienst gerade nicht erreichbar.")
        }
        // Luftqualität und Pollen sind ein Zusatz: fehlen sie, zeigt die Seite den Rest.
        val air = runCatching {
            fetch(
                "https://air-quality-api.open-meteo.com/v1/air-quality",
                mapOf(
                    "latitude" to lat.toString(), "longitude" to lon.toString(),
                    "current" to "european_aqi,pm10,pm2_5,alder_pollen,birch_pollen,grass_pollen,mugwort_pollen,olive_pollen,ragweed_pollen",
                    "timezone" to timezone,
                ),
            )
        }.getOrNull()
        val result = parseDetails(forecast, air, placeName, lat, lon, timezone, clock.now())
        detailCache[key] = CachedDetails(clock.now(), result)
        return result
    }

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

        fun parseDetails(text: String, airText: String?, placeName: String, lat: Double, lon: Double, timezone: String, now: Long): WeatherDetails {
            val root = FamilyJson.parseToJsonElement(text).jsonObject
            val cur = root["current"]?.jsonObject ?: JsonObject(emptyMap())
            fun JsonObject.d(k: String) = this[k]?.jsonPrimitive?.doubleOrNull
            fun JsonObject.i(k: String) = this[k]?.jsonPrimitive?.doubleOrNull?.toInt()
            val zone = runCatching { java.time.ZoneId.of(timezone) }.getOrDefault(java.time.ZoneId.of("Europe/Berlin"))

            val hourly = root["hourly"]?.jsonObject
            fun hArr(k: String) = hourly?.get(k)?.jsonArray.orEmpty()
            val hTimes = hArr("time").map { it.jsonPrimitive.long * 1000 }
            val hTemp = hArr("temperature_2m").map { it.jsonPrimitive.doubleOrNull }
            val hCode = hArr("weather_code").map { it.jsonPrimitive.intOrNull ?: 0 }
            val hRain = hArr("precipitation_probability").map { it.jsonPrimitive.intOrNull ?: 0 }
            val hDay = hArr("is_day").map { (it.jsonPrimitive.intOrNull ?: 1) == 1 }
            val hPress = hArr("pressure_msl").map { it.jsonPrimitive.doubleOrNull }
            val startIdx = hTimes.indexOfFirst { it > now - 3_600_000 }.coerceAtLeast(0)
            val hours = (startIdx until minOf(hTimes.size, startIdx + 48)).mapNotNull { i ->
                val t = hTemp.getOrNull(i) ?: return@mapNotNull null
                WeatherHour(hTimes[i], t, hCode.getOrElse(i) { 0 }, hRain.getOrElse(i) { 0 }, hDay.getOrElse(i) { true })
            }
            val pressureTrend = run {
                val nowP = hPress.getOrNull(startIdx); val before = hPress.getOrNull(startIdx - 3)
                if (nowP != null && before != null) nowP - before else null
            }

            val daily = root["daily"]?.jsonObject
            fun dArr(k: String) = daily?.get(k)?.jsonArray.orEmpty()
            val days = dArr("time").mapIndexed { i, t ->
                WeatherDayDetail(
                    date = java.time.Instant.ofEpochSecond(t.jsonPrimitive.long).atZone(zone).toLocalDate().toString(),
                    code = dArr("weather_code").getOrNull(i)?.jsonPrimitive?.intOrNull ?: 0,
                    minTemp = dArr("temperature_2m_min").getOrNull(i)?.jsonPrimitive?.doubleOrNull ?: 0.0,
                    maxTemp = dArr("temperature_2m_max").getOrNull(i)?.jsonPrimitive?.doubleOrNull ?: 0.0,
                    rainProbability = dArr("precipitation_probability_max").getOrNull(i)?.jsonPrimitive?.intOrNull ?: 0,
                    rainSum = dArr("precipitation_sum").getOrNull(i)?.jsonPrimitive?.doubleOrNull ?: 0.0,
                    sunrise = dArr("sunrise").getOrNull(i)?.jsonPrimitive?.longOrNull?.times(1000),
                    sunset = dArr("sunset").getOrNull(i)?.jsonPrimitive?.longOrNull?.times(1000),
                    uvMax = dArr("uv_index_max").getOrNull(i)?.jsonPrimitive?.doubleOrNull,
                )
            }
            val todayStr = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toString()
            val today = days.firstOrNull { it.date == todayStr } ?: days.getOrNull(1) ?: days.firstOrNull()
            val code = cur.i("weather_code") ?: today?.code ?: 0

            val air = airText?.let { runCatching { FamilyJson.parseToJsonElement(it).jsonObject["current"]?.jsonObject }.getOrNull() }
            val pollen = buildMap {
                listOf("alder", "birch", "grass", "mugwort", "olive", "ragweed").forEach { k -> air?.d("${k}_pollen")?.let { put(k, it) } }
            }
            return WeatherDetails(
                placeName = placeName, lat = lat, lon = lon, fetchedAt = now,
                temp = cur.d("temperature_2m") ?: today?.maxTemp ?: 0.0,
                feelsLike = cur.d("apparent_temperature"),
                code = code,
                isDay = (cur.i("is_day") ?: 1) == 1,
                description = WeatherTips.describe(code),
                tip = today?.let { WeatherTips.tip(it.minTemp, it.maxTemp, it.rainProbability, it.code) } ?: "",
                humidity = cur.i("relative_humidity_2m"),
                dewPoint = cur.d("dew_point_2m"),
                pressure = cur.d("pressure_msl"),
                pressureTrend = pressureTrend,
                windSpeed = cur.d("wind_speed_10m"),
                windDirection = cur.i("wind_direction_10m"),
                windGust = cur.d("wind_gusts_10m"),
                visibility = cur.d("visibility"),
                uvIndex = cur.d("uv_index"),
                cloudCover = cur.i("cloud_cover"),
                hours = hours,
                days = days,
                airQuality = air?.i("european_aqi"),
                pm10 = air?.d("pm10"),
                pm25 = air?.d("pm2_5"),
                pollen = pollen,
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
