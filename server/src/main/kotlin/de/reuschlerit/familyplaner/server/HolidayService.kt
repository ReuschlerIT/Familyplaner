package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.LocalDate

/**
 * Schulferien und gesetzliche Feiertage je Bundesland über die OpenHolidays-API (kostenlos, ohne Schlüssel).
 * Ergebnisse werden pro Jahr 7 Tage im Datenordner zwischengespeichert. Ist die API nicht erreichbar,
 * gilt der letzte Stand; ohne jeden Stand werden die Feiertage offline berechnet (dann ohne Schulferien).
 */
open class HolidayService(private val baseUrl: String, dataDir: File, private val clock: AppClock) {
    private val dir = File(dataDir, "holidays").apply { mkdirs() }
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build()

    @Serializable
    private data class Cached(val fetchedAt: Long, val holidays: List<HolidayDto>)

    /** Für Tests überschreibbar. */
    protected open fun fetch(url: String): String? = runCatching {
        val req = HttpRequest.newBuilder(URI(url)).timeout(Duration.ofSeconds(15)).header("Accept", "application/json")
            .header("User-Agent", "Familyplaner-Server").GET().build()
        val res = client.send(req, HttpResponse.BodyHandlers.ofString())
        if (res.statusCode() == 200 && res.body().length < 2_000_000) res.body() else null
    }.getOrNull()

    fun holidays(bundesland: String?, from: LocalDate, to: LocalDate): HolidayList {
        val sub = Holidays.subdivision(bundesland)
        var offline = false
        val all = (from.year..to.year).take(5).flatMap { y -> year(sub, y).also { if (it.second) offline = true }.first }
        val list = all.filter { it.end >= from.toString() && it.start <= to.toString() }.distinctBy { Triple(it.name, it.start, it.type) }.sortedBy { it.start }
        return HolidayList(sub, list, if (offline) "offline" else "OpenHolidays API")
    }

    /** Liefert die Einträge eines Jahres und ob es nur die Offline-Berechnung ist. */
    @Synchronized
    private fun year(sub: String, year: Int): Pair<List<HolidayDto>, Boolean> {
        val file = File(dir, "$sub-$year.json")
        val cached = file.takeIf { it.exists() }?.let { runCatching { FamilyJson.decodeFromString(Cached.serializer(), it.readText()) }.getOrNull() }
        if (cached != null && clock.now() - cached.fetchedAt < 7 * 86_400_000L) return cached.holidays to false
        val q = "countryIsoCode=DE&subdivisionCode=$sub&languageIsoCode=DE&validFrom=$year-01-01&validTo=$year-12-31"
        val school = fetch("$baseUrl/SchoolHolidays?$q")?.let { parse(it, HolidayType.SCHOOL) }
        val public = fetch("$baseUrl/PublicHolidays?$q")?.let { parse(it, HolidayType.PUBLIC) }
        if (school != null && public != null) {
            val list = school + public
            runCatching { file.writeText(FamilyJson.encodeToString(Cached.serializer(), Cached(clock.now(), list))) }
            return list to false
        }
        if (cached != null) return cached.holidays to false
        return Holidays.publicHolidays(sub, year) to true
    }

    companion object {
        fun parse(json: String, type: HolidayType): List<HolidayDto>? = runCatching {
            Json.parseToJsonElement(json).jsonArray.mapNotNull { el ->
                val o = el.jsonObject
                val start = o["startDate"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val end = o["endDate"]?.jsonPrimitive?.contentOrNull ?: start
                val names = o["name"]?.jsonArray?.map { it.jsonObject }
                val name = names?.firstOrNull { it["language"]?.jsonPrimitive?.contentOrNull == "DE" }?.get("text")?.jsonPrimitive?.contentOrNull
                    ?: names?.firstOrNull()?.get("text")?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                LocalDate.parse(start); LocalDate.parse(end)
                HolidayDto(name.take(80), start, end, type)
            }
        }.getOrNull()
    }
}
