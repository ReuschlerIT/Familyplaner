package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.async
import kotlinx.serialization.json.*
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap

/** Ergebnis eines Abrufs: Inhalt, Inhaltstyp und die endgültige Adresse (nach Weiterleitungen). */
class Fetched(val bytes: ByteArray, val contentType: String, val finalUrl: String)

/**
 * Lädt Webseiten und Bilder für den Rezept-Import und die Bildsuche.
 * Schutz gegen Missbrauch (SSRF): nur http/https, keine Adressen im eigenen Netz (192.168.x, 10.x, localhost …),
 * Weiterleitungen werden einzeln geprüft, Größe und Zeit sind begrenzt.
 */
open class WebFetcher {
    private val client = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NEVER)
        .connectTimeout(Duration.ofSeconds(8))
        .build()

    open suspend fun fetch(url: String, maxBytes: Int, accept: String = "*/*"): Fetched {
        var current = url
        repeat(4) {
            val uri = checkUrl(current)
            val req = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(35))
                .header("User-Agent", "Familyplaner-Server/${ApiInfo.VERSION_NAME} (self-hosted family organizer)")
                .header("Accept", accept)
                .header("Accept-Language", "de,en;q=0.7")
                .GET().build()
            val res = try {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { client.send(req, HttpResponse.BodyHandlers.ofInputStream()) }
            } catch (e: java.net.http.HttpTimeoutException) {
                throw ApiException(HttpStatusCode.GatewayTimeout, "fetch_timeout", "${uri.host} antwortet gerade zu langsam. Bitte gleich nochmal versuchen.")
            } catch (e: java.io.IOException) {
                throw badGateway("${uri.host} ist gerade nicht erreichbar.")
            }
            if (res.statusCode() in 300..399) {
                res.body().close()
                val loc = res.headers().firstValue("location").orElse(null) ?: throw badGateway("Weiterleitung ohne Ziel.")
                current = uri.resolve(loc).toString()
                return@repeat
            }
            if (res.statusCode() !in 200..299) {
                res.body().close()
                throw badGateway("Die Seite antwortet mit Fehler ${res.statusCode()}.")
            }
            val bytes = res.body().use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > maxBytes) throw ApiException(HttpStatusCode.PayloadTooLarge, "too_large", "Die Seite oder das Bild ist zu groß.")
                }
                out.toByteArray()
            }
            return Fetched(bytes, res.headers().firstValue("content-type").orElse("application/octet-stream"), current)
        }
        throw badGateway("Zu viele Weiterleitungen.")
    }

    private fun badGateway(msg: String) = ApiException(HttpStatusCode.BadGateway, "fetch_failed", msg)

    companion object {
        fun checkUrl(url: String): URI {
            val uri = runCatching { URI(url.trim()) }.getOrNull() ?: throw badRequest("bad_url", "Ungültiger Link.")
            if (uri.scheme?.lowercase() !in setOf("http", "https") || uri.host.isNullOrBlank()) throw badRequest("bad_url", "Nur http- und https-Links sind erlaubt.")
            if (uri.port != -1 && uri.port !in setOf(80, 443, 8080, 8443)) throw badRequest("bad_url", "Dieser Port ist nicht erlaubt.")
            val addresses = runCatching { InetAddress.getAllByName(uri.host).toList() }.getOrNull()
                ?: throw ApiException(HttpStatusCode.BadGateway, "fetch_failed", "Die Adresse ${uri.host} ist nicht erreichbar.")
            if (addresses.any { isInternal(it) }) throw badRequest("bad_url", "Adressen im eigenen Netz sind nicht erlaubt.")
            return uri
        }

        fun isInternal(a: InetAddress): Boolean {
            if (a.isLoopbackAddress || a.isSiteLocalAddress || a.isLinkLocalAddress || a.isAnyLocalAddress || a.isMulticastAddress) return true
            val b = a.address
            if (a is Inet6Address) {
                if ((b[0].toInt() and 0xFE) == 0xFC) return true // fc00::/7 (ULA)
                // IPv4-gemappte Adressen prüfen (::ffff:192.168.0.1)
                if (b.take(10).all { it == 0.toByte() } && b[10] == 0xFF.toByte() && b[11] == 0xFF.toByte()) {
                    return isInternal(InetAddress.getByAddress(b.copyOfRange(12, 16)))
                }
                return false
            }
            val first = b[0].toInt() and 0xFF
            val second = b[1].toInt() and 0xFF
            return first == 0 || (first == 100 && second in 64..127) || (first == 169 && second == 254) || first >= 224
        }
    }
}

/** Aus einer Rezeptseite gelesene Daten (schema.org/Recipe als JSON-LD, sonst Open-Graph-Angaben). */
data class ParsedRecipe(
    val title: String,
    val imageUrl: String?,
    val ingredients: List<String>,
    val steps: List<String>,
    val servings: Int?,
    val totalMinutes: Int?,
    val structured: Boolean,
)

object RecipeParser {
    private val ldJson = Regex("<script[^>]*type\\s*=\\s*[\"']application/ld\\+json[\"'][^>]*>(.*?)</script>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))

    fun parse(html: String, baseUrl: String): ParsedRecipe? {
        val recipe = ldJson.findAll(html).mapNotNull { m ->
            runCatching { Json.parseToJsonElement(m.groupValues[1].trim()) }.getOrNull()?.let { findRecipe(it) }
        }.firstOrNull()
        if (recipe != null) {
            val title = recipe.str("name")?.let(::decodeEntities) ?: meta(html, "og:title") ?: return null
            return ParsedRecipe(
                title = title.trim(),
                imageUrl = image(recipe["image"])?.let { resolve(baseUrl, it) } ?: meta(html, "og:image")?.let { resolve(baseUrl, it) },
                ingredients = (recipe["recipeIngredient"] ?: recipe["ingredients"]).strings().map { decodeEntities(stripTags(it)).trim() }.filter { it.isNotBlank() },
                steps = instructions(recipe["recipeInstructions"]).map { decodeEntities(stripTags(it)).trim() }.filter { it.isNotBlank() },
                servings = servings(recipe["recipeYield"]),
                totalMinutes = (recipe.str("totalTime") ?: recipe.str("cookTime"))?.let(::isoMinutes),
                structured = true,
            )
        }
        val title = meta(html, "og:title") ?: Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)).find(html)?.groupValues?.get(1)
            ?: return null
        return ParsedRecipe(decodeEntities(title).trim(), meta(html, "og:image")?.let { resolve(baseUrl, it) }, emptyList(), emptyList(), null, null, false)
    }

    private fun isRecipe(o: JsonObject): Boolean = when (val t = o["@type"]) {
        is JsonPrimitive -> t.content.equals("Recipe", true)
        is JsonArray -> t.any { (it as? JsonPrimitive)?.content.equals("Recipe", true) }
        else -> false
    }

    private fun findRecipe(e: JsonElement): JsonObject? = when (e) {
        is JsonObject -> if (isRecipe(e)) e else (e["@graph"]?.let { findRecipe(it) } ?: e["mainEntity"]?.let { findRecipe(it) })
        is JsonArray -> e.firstNotNullOfOrNull { findRecipe(it) }
        else -> null
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonElement?.strings(): List<String> = when (this) {
        is JsonPrimitive -> if (isString) listOf(content) else emptyList()
        is JsonArray -> flatMap { it.strings() }
        else -> emptyList()
    }

    private fun image(e: JsonElement?): String? = when (e) {
        is JsonPrimitive -> e.content
        is JsonArray -> e.firstNotNullOfOrNull { image(it) }
        is JsonObject -> (e["url"] as? JsonPrimitive)?.content ?: (e["contentUrl"] as? JsonPrimitive)?.content
        else -> null
    }

    private fun instructions(e: JsonElement?): List<String> = when (e) {
        is JsonPrimitive -> e.content.split(Regex("\\r?\\n+|(?<=\\.)\\s{2,}")).map { it.trim() }.filter { it.isNotEmpty() }
        is JsonArray -> e.flatMap { instructions(it) }
        is JsonObject -> when {
            e["itemListElement"] != null -> instructions(e["itemListElement"])
            e["text"] != null -> listOfNotNull((e["text"] as? JsonPrimitive)?.content)
            else -> listOfNotNull((e["name"] as? JsonPrimitive)?.content)
        }
        else -> emptyList()
    }

    private fun servings(e: JsonElement?): Int? = when (e) {
        is JsonPrimitive -> Regex("\\d+").find(e.content)?.value?.toIntOrNull()
        is JsonArray -> e.firstNotNullOfOrNull { servings(it) }
        else -> null
    }?.takeIf { it in 1..100 }

    /** ISO-8601-Dauer wie PT1H30M → 90. */
    fun isoMinutes(s: String): Int? {
        val m = Regex("P(?:(\\d+)D)?T?(?:(\\d+)H)?(?:(\\d+)M)?").find(s) ?: return null
        val d = m.groupValues[1].toIntOrNull() ?: 0
        val h = m.groupValues[2].toIntOrNull() ?: 0
        val min = m.groupValues[3].toIntOrNull() ?: 0
        return (d * 1440 + h * 60 + min).takeIf { it > 0 }
    }

    private fun meta(html: String, property: String): String? {
        val p = Regex.escape(property)
        return (Regex("<meta[^>]+(?:property|name)\\s*=\\s*[\"']$p[\"'][^>]*content\\s*=\\s*[\"']([^\"']*)[\"']", RegexOption.IGNORE_CASE).find(html)
            ?: Regex("<meta[^>]+content\\s*=\\s*[\"']([^\"']*)[\"'][^>]*(?:property|name)\\s*=\\s*[\"']$p[\"']", RegexOption.IGNORE_CASE).find(html))
            ?.groupValues?.get(1)?.let(::decodeEntities)?.takeIf { it.isNotBlank() }
    }

    private fun resolve(base: String, url: String): String = runCatching { URI(base).resolve(url.trim()).toString() }.getOrDefault(url)

    private fun stripTags(s: String) = s
        .replace(Regex("<(br|p|div|li)\\b[^>]*>", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("<[^>]+>"), "")
        .replace(Regex("\\s+"), " ")

    fun decodeEntities(s: String): String = s
        .replace(Regex("&#(\\d+);")) { it.groupValues[1].toIntOrNull()?.let { c -> String(Character.toChars(c)) } ?: it.value }
        .replace(Regex("&#x([0-9a-fA-F]+);")) { it.groupValues[1].toIntOrNull(16)?.let { c -> String(Character.toChars(c)) } ?: it.value }
        .replace("&quot;", "\"").replace("&apos;", "'").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&nbsp;", " ").replace("&auml;", "ä").replace("&ouml;", "ö").replace("&uuml;", "ü").replace("&Auml;", "Ä")
        .replace("&Ouml;", "Ö").replace("&Uuml;", "Ü").replace("&szlig;", "ß").replace("&amp;", "&")
}

/**
 * Rezept-Import per Link (Abschnitt 3.9, Entscheidung „Nur Import per Link“) und Bildsuche über Openverse.
 * Bilder werden auf dem eigenen Server gespeichert; die Handys fragen keinen Dritten.
 */
class RecipeService(
    private val media: MediaService,
    private val family: FamilyService,
    private val clock: AppClock,
    private val fetcher: WebFetcher = WebFetcher(),
    private val openverseUrl: String = "https://api.openverse.org/v1/images/",
) {
    private data class Hit(val url: String, val thumb: String?, val credit: String, val at: Long)
    private val hits = ConcurrentHashMap<String, Hit>()
    private val previews = object : LinkedHashMap<String, Pair<ByteArray, String>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<ByteArray, String>>?) = size > 200
    }

    private fun requireMealsWrite(caller: Caller) {
        if ((family.permissionsOf(caller.memberId, caller.role)[Module.MEALS] ?: PermissionLevel.NONE) != PermissionLevel.WRITE) throw forbidden()
    }

    suspend fun import(caller: Caller, url: String): RecipeImportResponse {
        requireMealsWrite(caller)
        val link = Regex("https?://\\S+").find(url)?.value?.trimEnd('.', ',', ')') ?: throw badRequest("bad_url", "Im geteilten Text steht kein Link.")
        val page = fetcher.fetch(link, 3 * 1024 * 1024, "text/html,application/xhtml+xml")
        val html = String(page.bytes, charset(page.contentType))
        val parsed = RecipeParser.parse(html, page.finalUrl) ?: throw badRequest("no_recipe", "Auf dieser Seite wurde kein Rezept gefunden.")
        val imageId = parsed.imageUrl?.let { runCatching { storeImage(caller, it) }.getOrNull() }
        val recipe = RecipeData(
            title = parsed.title.take(120),
            imageMediaId = imageId,
            emoji = Meals.emojiFor(parsed.title),
            sourceUrl = link,
            servings = parsed.servings ?: 4,
            ingredients = parsed.ingredients.take(100).map { Ingredients.parse(it) },
            steps = parsed.steps.take(60),
            totalMinutes = parsed.totalMinutes,
        )
        val warning = if (!parsed.structured) "Die Seite liefert keine Rezeptdaten – nur Titel und Bild wurden übernommen. Zutaten bitte selbst ergänzen." else null
        return RecipeImportResponse(recipe, warning)
    }

    private fun charset(contentType: String): java.nio.charset.Charset =
        Regex("charset=([\\w-]+)", RegexOption.IGNORE_CASE).find(contentType)?.groupValues?.get(1)
            ?.let { runCatching { java.nio.charset.Charset.forName(it) }.getOrNull() } ?: Charsets.UTF_8

    private suspend fun storeImage(caller: Caller, url: String): String {
        val img = fetcher.fetch(url, 10 * 1024 * 1024, "image/*")
        val mime = img.contentType.substringBefore(';').trim().lowercase().let { if (it.startsWith("image/")) it else "image/jpeg" }
        return media.store(caller, if (mime == "image/gif") "image/png" else mime, img.bytes).id
    }

    suspend fun searchImages(caller: Caller, query: String): List<ImageResult> {
        requireMealsWrite(caller)
        val q = query.trim()
        if (q.length < 2) return emptyList()
        val url = openverseUrl + "?q=" + java.net.URLEncoder.encode(q, "UTF-8") + "&page_size=20&mature=false"
        val text = String(fetcher.fetch(url, 2 * 1024 * 1024, "application/json").bytes)
        val now = clock.now()
        hits.entries.removeIf { now - it.value.at > 3_600_000 }
        return parseOpenverse(text).onEach { (r, full, thumb) -> hits[r.id] = Hit(full, thumb, credit(r), now) }.map { it.first }
    }

    private val suggestCache = ConcurrentHashMap<String, Pair<Long, List<RecipeSuggestParser.Raw>>>()

    /** Rezeptvorschläge der bekannten Seiten; Ergebnisse 30 Minuten zwischengespeichert. */
    suspend fun suggest(caller: Caller, query: String, source: String?): RecipeSuggestions {
        requireMealsWrite(caller)
        val q = query.trim().take(80)
        val sources = if (source.isNullOrBlank() || source == "all") RecipeSources.all.keys.toList()
            else listOf(source).also { if (source !in RecipeSources.all) throw badRequest("bad_source", "Unbekannte Rezeptseite.") }
        val now = clock.now()
        suggestCache.entries.removeIf { now - it.value.first > 30 * 60_000L }
        val results = kotlinx.coroutines.coroutineScope {
            sources.map { src ->
                async {
                    val key = "$src|${q.lowercase()}"
                    src to runCatching {
                        suggestCache[key]?.second ?: run {
                            val body = String(fetcher.fetch(RecipeSuggestParser.sourceUrl(src, q), 3 * 1024 * 1024, if (src == "gaumenfreundin") "application/json" else "text/html").bytes, Charsets.UTF_8)
                            RecipeSuggestParser.parse(src, body).take(20).also { suggestCache[key] = now to it }
                        }
                    }
                }
            }.map { it.await() }
        }
        hits.entries.removeIf { now - it.value.at > 3_600_000 }
        val failed = results.filter { it.second.isFailure }.map { RecipeSources.all[it.first] ?: it.first }
        // Abwechselnd mischen, damit jede Seite oben vorkommt
        val lists = results.map { (src, r) -> r.getOrDefault(emptyList()).map { src to it } }
        val mixed = (0 until (lists.maxOfOrNull { it.size } ?: 0)).flatMap { i -> lists.mapNotNull { it.getOrNull(i) } }
        val items = mixed.map { (src, raw) ->
            val imageId = raw.image?.let { img ->
                val id = "rs-" + java.security.MessageDigest.getInstance("SHA-256").digest(img.toByteArray()).take(10).joinToString("") { "%02x".format(it) }
                hits[id] = Hit(img, null, "", now)
                id
            }
            RecipeSuggestion(src, raw.title.take(160), raw.url, imageId)
        }
        return RecipeSuggestions(items, failed)
    }

    private fun credit(r: ImageResult) = "Bild: ${r.title}" + (r.creator?.let { " von $it" } ?: "") + " (${r.license}, Openverse)"

    /** Vorschaubild eines Suchtreffers – nur für Treffer, die der Server selbst geliefert hat. */
    suspend fun preview(caller: Caller, id: String): Pair<ByteArray, String> {
        requireMealsWrite(caller)
        synchronized(previews) { previews[id] }?.let { return it }
        val hit = hits[id] ?: throw notFound("Treffer abgelaufen – bitte neu suchen.")
        // Openverse antwortet auf "Accept: image/*" beim Vorschaubild mit 406 – daher breiter fragen und den Typ selbst prüfen.
        val f = runCatching { fetcher.fetch(hit.thumb ?: hit.url, 3 * 1024 * 1024, "image/avif,image/webp,image/*,*/*;q=0.8") }
            .recoverCatching { if (hit.thumb != null) fetcher.fetch(hit.url, 3 * 1024 * 1024, "image/*,*/*;q=0.8") else throw it }
            .getOrThrow()
        val mime = f.contentType.substringBefore(';').trim().lowercase()
        if (!mime.startsWith("image/")) throw ApiException(HttpStatusCode.BadGateway, "fetch_failed", "Kein Bild erhalten.")
        val result = f.bytes to mime
        synchronized(previews) { previews[id] = result }
        return result
    }

    suspend fun importImage(caller: Caller, id: String): ImageImportResponse {
        requireMealsWrite(caller)
        val hit = hits[id] ?: throw notFound("Treffer abgelaufen – bitte neu suchen.")
        val mediaId = storeImage(caller, hit.url)
        return ImageImportResponse(media.info(caller.familyId, mediaId)!!.let { MediaDto(it.id, it.mime, it.size, it.hasThumb) }, hit.credit)
    }

    companion object {
        /** Openverse-Antwort → (Treffer, Bild-URL, Vorschau-URL). */
        fun parseOpenverse(text: String): List<Triple<ImageResult, String, String?>> {
            val results = Json.parseToJsonElement(text).jsonObject["results"]?.jsonArray ?: return emptyList()
            return results.mapNotNull { e ->
                val o = e.jsonObject
                fun s(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
                val id = s("id") ?: return@mapNotNull null
                val url = s("url") ?: return@mapNotNull null
                val license = listOfNotNull(s("license")?.uppercase(), s("license_version")).joinToString(" ").ifBlank { "frei" }
                Triple(ImageResult(id, s("title")?.take(120) ?: "Bild", s("creator")?.take(80), license, s("source")), url, s("thumbnail"))
            }
        }
    }
}
