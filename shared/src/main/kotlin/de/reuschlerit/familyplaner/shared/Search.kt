package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Suche in den Inhalten der App (0.11.0): Termine, Aufgaben, Einkauf, Rezepte, Chat, Pinnwand, Vorrat …
 * Durchsucht werden nur Textfelder mit sprechenden Namen (Titel, Name, Notiz …), nie Codes, Passwörter,
 * IDs oder Links. Die Liste der Datensätze kommt aus dem lokalen Speicher des Handys.
 */
object ContentSearch {
    /** Ein gefundener Datensatz. [title] ist die Überschrift, [snippet] die Stelle, an der das Suchwort steht. */
    data class Hit(val type: String, val id: String, val title: String, val snippet: String?, val score: Int, val data: JsonObject)

    /** Diese Typen werden nie durchsucht (privat, technisch oder ohne lesbaren Inhalt). */
    val SKIP = setOf(
        RecordTypes.CHAT_READ, RecordTypes.ALARM_PIN, RecordTypes.CYCLE_PERIOD, RecordTypes.CYCLE_DAY, RecordTypes.CYCLE_SETTINGS,
        RecordTypes.XP_ENTRY, RecordTypes.HOME_LAYOUT, RecordTypes.MEMBER_STATUS, RecordTypes.GAME, RecordTypes.WASTE_SETTINGS,
        RecordTypes.MED_INTAKE, RecordTypes.ALLOWANCE_TX, RecordTypes.TIMETABLE_CHANGE, RecordTypes.WEATHER_PLACE,
        RecordTypes.STANDING_ORDER, RecordTypes.BUDGET, RecordTypes.ALLOWANCE_ACCOUNT, RecordTypes.SHOPPING_TERM, RecordTypes.SHOPPING_SUGGESTION, RecordTypes.SMART_AUTOMATION,
        RecordTypes.GUARD_RULES, RecordTypes.GUARD_STATUS, RecordTypes.GUARD_REQUEST, RecordTypes.GUARD_COMMAND, RecordTypes.GUARD_SETTINGS,
    )

    /** Felder mit lesbarem Text (auch in verschachtelten Listen, z. B. Zutaten oder Stundenplan-Fächer). */
    private val KEYS = setOf(
        "title", "name", "text", "notes", "note", "description", "location", "destination", "provider", "question", "options",
        "caption", "context", "relation", "doctor", "dose", "steps", "ingredients", "brand", "store", "stop", "direction", "line",
        "lines", "subject", "teacher", "room", "personName", "lessons", "category", "place", "unit", "mediaName",
    )

    /** Bei Karten & Codes nur den Namen durchsuchen – Nummern, Benutzernamen und Notizen können geheim sein. */
    private val ONLY_TITLE = setOf(RecordTypes.CODE)

    fun norm(s: String): String = s.lowercase()
        .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
        .replace(Regex("[^a-z0-9 ]"), " ").replace(Regex(" +"), " ").trim()

    /** Alle lesbaren Texte eines Datensatzes (Schlüssel → Text). */
    fun texts(type: String, obj: JsonObject): List<String> {
        if (type in ONLY_TITLE) return listOfNotNull(obj.str("title"))
        val out = mutableListOf<String>()
        obj.forEach { (k, v) -> if (k in KEYS) collect(v, out) else if (v is JsonArray || v is JsonObject) walkNested(v, out) }
        return out
    }

    // Verschachtelte Objekte ohne sprechenden Schlüssel (z. B. Liste von Linien): darin nur die bekannten Felder
    private fun walkNested(e: JsonElement, out: MutableList<String>) {
        when (e) {
            is JsonObject -> e.forEach { (k, v) ->
                if (k in KEYS) collect(v, out) else if (v is JsonArray || v is JsonObject) walkNested(v, out)
            }
            is JsonArray -> e.forEach { walkNested(it, out) }
            else -> {}
        }
    }

    private fun collect(e: JsonElement, out: MutableList<String>) {
        when (e) {
            is JsonPrimitive -> if (e.isString) e.contentOrNull?.takeIf { it.isNotBlank() && it.length < 2000 }?.let { out += it }
            is JsonArray -> e.forEach { collect(it, out) }
            is JsonObject -> walkNested(e, out)
        }
    }

    /** Überschrift eines Datensatzes für die Trefferliste. */
    fun titleOf(type: String, obj: JsonObject): String {
        val t = obj.str("title") ?: obj.str("name") ?: obj.str("question") ?: obj.str("stop") ?: obj.str("destination")
            ?: obj.str("caption") ?: obj.str("text") ?: obj.str("mediaName") ?: ""
        return t.lineSequence().firstOrNull().orEmpty().take(80)
    }

    /**
     * Alle Wörter der Eingabe müssen im Datensatz vorkommen (Wortanfang zählt mehr).
     * Treffer im Titel stehen vorne, danach neuere vor älteren (Reihenfolge der Eingabeliste = neueste zuerst).
     */
    fun search(records: List<Triple<String, String, JsonObject>>, query: String, limit: Int = 80): List<Hit> {
        val words = norm(query).split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        val hits = mutableListOf<Pair<Hit, Int>>()
        records.forEachIndexed { index, (type, id, obj) ->
            if (type in SKIP) return@forEachIndexed
            val texts = texts(type, obj)
            if (texts.isEmpty()) return@forEachIndexed
            val all = norm(texts.joinToString(" "))
            if (!words.all { it in all }) return@forEachIndexed
            val title = titleOf(type, obj)
            val nTitle = norm(title)
            val inTitle = words.all { it in nTitle }
            val startsWord = words.all { w -> Regex("(^| )" + Regex.escape(w)).containsMatchIn(all) }
            val score = (if (inTitle) 0 else 20) + (if (nTitle.startsWith(words.first())) 0 else 5) + (if (startsWord) 0 else 10)
            val snippet = if (inTitle) null else texts.firstOrNull { t -> words.any { it in norm(t) } }?.let { snippetOf(it, words) }
            hits += Hit(type, id, title.ifBlank { snippet ?: "" }, snippet, score, obj) to index
        }
        return hits.sortedWith(compareBy({ it.first.score }, { it.second })).map { it.first }.take(limit)
    }

    /** Ausschnitt um das erste Suchwort, höchstens ~70 Zeichen. */
    fun snippetOf(text: String, words: List<String>): String {
        val flat = text.replace('\n', ' ').trim()
        if (flat.length <= 70) return flat
        val n = flat.lowercase().replace("ä", "a").replace("ö", "o").replace("ü", "u")
        val first = words.firstOrNull()?.replace("ae", "a")?.replace("oe", "o")?.replace("ue", "u")
        val at = first?.let { n.indexOf(it) }?.takeIf { it >= 0 } ?: 0
        val start = (at - 25).coerceAtLeast(0)
        val end = (start + 70).coerceAtMost(flat.length)
        return (if (start > 0) "…" else "") + flat.substring(start, end).trim() + (if (end < flat.length) "…" else "")
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotBlank() }
}
