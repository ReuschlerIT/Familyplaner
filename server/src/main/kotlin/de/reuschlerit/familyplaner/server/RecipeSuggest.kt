package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import kotlinx.serialization.json.*

/**
 * Rezeptvorschläge von Gaumenfreundin, Familienkost und Chefkoch.
 * Liest nur die öffentlichen Such- bzw. Übersichtsseiten (Titel, Link, Vorschaubild).
 * Übernommen wird ein Rezept erst mit „Importieren“ über den normalen Rezept-Import.
 */
object RecipeSuggestParser {
    data class Raw(val title: String, val url: String, val image: String?)

    fun sourceUrl(source: String, query: String): String {
        val q = query.trim()
        val enc = java.net.URLEncoder.encode(q, "UTF-8")
        return when (source) {
            "gaumenfreundin" -> "https://www.gaumenfreundin.de/wp-json/wp/v2/posts?per_page=15&_embed=wp:featuredmedia" + (if (q.isNotEmpty()) "&search=$enc" else "")
            "familienkost" -> if (q.isEmpty()) "https://www.familienkost.de/" else "https://www.familienkost.de/rezepte_suche.php?fksearch=$enc"
            "chefkoch" -> "https://www.chefkoch.de/rs/s0/" + java.net.URLEncoder.encode(q.ifEmpty { "Familienessen" }, "UTF-8").replace("+", "%20") + "/Rezepte.html"
            else -> throw badRequest("bad_source", "Unbekannte Rezeptseite.")
        }
    }

    fun parse(source: String, body: String): List<Raw> = when (source) {
        "gaumenfreundin" -> gaumenfreundin(body)
        "familienkost" -> familienkost(body)
        "chefkoch" -> chefkoch(body)
        else -> emptyList()
    }

    fun gaumenfreundin(json: String): List<Raw> {
        val arr = runCatching { Json.parseToJsonElement(json).jsonArray }.getOrNull() ?: return emptyList()
        return arr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val link = o["link"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val title = o["title"]?.jsonObject?.get("rendered")?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val media = (o["_embedded"] as? JsonObject)?.get("wp:featuredmedia")?.jsonArray?.firstOrNull() as? JsonObject
            val sizes = (media?.get("media_details") as? JsonObject)?.get("sizes") as? JsonObject
            val img = listOf("medium", "wprm-metadata-4_3", "large").firstNotNullOfOrNull { k -> (sizes?.get(k) as? JsonObject)?.get("source_url")?.jsonPrimitive?.contentOrNull }
                ?: media?.get("source_url")?.jsonPrimitive?.contentOrNull
            Raw(decode(stripTags(title)), link, img)
        }
    }

    private val fkLink = Regex("<a href=\"(https://www\\.familienkost\\.de/rezept_[^\"]+\\.html)\">\\s*<img([^>]*)>", RegexOption.IGNORE_CASE)

    fun familienkost(html: String): List<Raw> = fkLink.findAll(html).mapNotNull { m ->
        val attrs = m.groupValues[2]
        val src = attr(attrs, "src")?.let { if (it.startsWith("/")) "https://www.familienkost.de$it" else it }
        val title = attr(attrs, "alt") ?: attr(attrs, "title") ?: return@mapNotNull null
        Raw(decode(title), m.groupValues[1], src)
    }.distinctBy { it.url }.toList()

    private val ld = Regex("<script[^>]*type=\"application/ld\\+json\"[^>]*>(.*?)</script>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val ckImg = Regex("https://img\\.chefkoch-cdn\\.de/rezepte/(\\d+)/bilder/\\d+/crop-(?:240x300|320x400)/[^\"\\s]+")
    private val ckId = Regex("/rezepte/(\\d+)/")

    fun chefkoch(html: String): List<Raw> {
        val images = HashMap<String, String>()
        ckImg.findAll(html).forEach { m -> images.putIfAbsent(m.groupValues[1], m.value) }
        val list = ld.findAll(html).mapNotNull { runCatching { Json.parseToJsonElement(it.groupValues[1].trim()) as? JsonObject }.getOrNull() }
            .firstOrNull { it["@type"]?.jsonPrimitive?.contentOrNull == "ItemList" } ?: return emptyList()
        return list["itemListElement"]?.jsonArray.orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val url = o["url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val name = o["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            if (!url.startsWith("https://www.chefkoch.de/rezepte/")) return@mapNotNull null
            Raw(decode(name), url, ckId.find(url)?.groupValues?.get(1)?.let { images[it] })
        }
    }

    private fun attr(attrs: String, name: String) = Regex("\\b$name=\"([^\"]*)\"", RegexOption.IGNORE_CASE).find(attrs)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }
    private fun stripTags(s: String) = s.replace(Regex("<[^>]+>"), "")

    fun decode(s: String): String = s
        .replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value }
        .replace(Regex("&#x([0-9a-fA-F]+);")) { m -> m.groupValues[1].toIntOrNull(16)?.let { String(Character.toChars(it)) } ?: m.value }
        .replace("&quot;", "\"").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ").replace("&amp;", "&")
        .trim()
}
