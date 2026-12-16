package de.reuschlerit.familyplaner.data

import android.content.Context
import android.util.Base64
import android.util.JsonReader
import android.util.JsonToken
import dagger.hilt.android.qualifiers.ApplicationContext
import de.reuschlerit.familyplaner.BuildConfig
import de.reuschlerit.familyplaner.shared.FamilyJson
import de.reuschlerit.familyplaner.shared.MemberDto
import de.reuschlerit.familyplaner.shared.RecordTypes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Vollständige Sicherung als JSON-Datei: alle Einträge, die dieses Konto sehen darf (Kalender, Aufgaben,
 * Periodenkalender, Essensplan, Pinnwand …), dazu Profilbilder und auf Wunsch alle Fotos und Dateien.
 * Wiederherstellen ergänzt fehlende Einträge (oder überschreibt auf Wunsch) und lädt Bilder neu hoch.
 */
@Singleton
class BackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sync: SyncRepository,
    private val account: AccountRepository,
    private val api: ApiClient,
) {
    data class Result(val records: Int, val media: Int, val skippedMedia: Int, val avatars: Int = 0)

    companion object {
        const val FORMAT = "familyplaner-backup"
        const val VERSION = 1
        /** Größere Dateien (lange Videos) passen nicht sinnvoll in eine JSON-Datei. */
        const val MAX_MEDIA_BYTES = 25L * 1024 * 1024
        /** Lesebestätigungen gehören nicht in eine Sicherung. */
        private val SKIP_TYPES = setOf(RecordTypes.CHAT_READ)

        /** Alle Medien-IDs in einem Eintrag: Felder „mediaId“, „…MediaId“ und „mediaIds“. */
        fun mediaIds(e: JsonElement, out: MutableSet<String> = mutableSetOf()): Set<String> {
            when (e) {
                is JsonObject -> e.forEach { (k, v) ->
                    val isMediaKey = k == "mediaId" || k.endsWith("MediaId") || k == "mediaIds" || k.endsWith("MediaIds")
                    if (isMediaKey && v is JsonPrimitive && v.isString) out += v.content
                    else if (isMediaKey && v is JsonArray) v.forEach { x -> if (x is JsonPrimitive && x.isString) out += x.content }
                    else mediaIds(v, out)
                }
                is JsonArray -> e.forEach { mediaIds(it, out) }
                else -> {}
            }
            return out
        }

        /** Dateityp an den ersten Bytes erkennen (der Server prüft ihn ohnehin). */
        fun sniffMime(b: ByteArray): String? {
            fun at(i: Int, vararg x: Int) = x.withIndex().all { (j, v) -> b.size > i + j && (b[i + j].toInt() and 0xFF) == v }
            fun ascii(i: Int, s: String) = b.size >= i + s.length && String(b, i, s.length, Charsets.ISO_8859_1) == s
            return when {
                at(0, 0xFF, 0xD8, 0xFF) -> "image/jpeg"
                at(0, 0x89, 0x50, 0x4E, 0x47) -> "image/png"
                ascii(0, "GIF8") -> "image/gif"
                ascii(0, "RIFF") && ascii(8, "WEBP") -> "image/webp"
                ascii(0, "%PDF") -> "application/pdf"
                ascii(0, "OggS") -> "audio/ogg"
                at(0, 0x1A, 0x45, 0xDF, 0xA3) -> "video/webm"
                ascii(4, "ftyp") -> when {
                    ascii(8, "M4A") -> "audio/mp4"
                    ascii(8, "qt") -> "video/quicktime"
                    ascii(8, "3gp") -> "video/3gpp"
                    else -> "video/mp4"
                }
                ascii(0, "ID3") || at(0, 0xFF, 0xFB) -> "audio/mpeg"
                at(0, 0xFF, 0xF1) || at(0, 0xFF, 0xF9) -> "audio/aac"
                else -> null
            }
        }
    }

    /** Schreibt die Sicherung. [allMedia] = auch Fotos, Bilder und Dateien (sonst nur Profilbilder). */
    suspend fun export(out: OutputStream, allMedia: Boolean, progress: (String) -> Unit = {}): Result = withContext(Dispatchers.IO) {
        val me = account.me.value
        val members: List<MemberDto> = account.members.first()
        val records = sync.allRecords().filter { it.type !in SKIP_TYPES && it.data != null }
        val parsed = records.mapNotNull { r -> runCatching { r to FamilyJson.parseToJsonElement(r.data!!) }.getOrNull() }
        val wanted = linkedSetOf<String>()
        members.mapNotNullTo(wanted) { it.avatarMediaId }
        if (allMedia) parsed.forEach { (_, d) -> mediaIds(d, wanted) }

        var mediaCount = 0
        var skipped = 0
        val tmp = File(context.cacheDir, "backup-media").apply { mkdirs() }
        // Von Hand geschrieben (android.util.JsonWriter kann kein fertiges JSON einfügen); große Bilder Stück für Stück
        out.bufferedWriter().use { w ->
            fun str(v: String) = JsonPrimitive(v).toString()
            val header = buildJsonObject {
                put("format", FORMAT); put("version", VERSION); put("app", BuildConfig.VERSION_NAME)
                put("createdAt", System.currentTimeMillis()); put("createdBy", me?.member?.id ?: ""); put("familyName", me?.family?.name ?: "")
            }.toString()
            w.write(header.dropLast(1))
            w.write(",\"members\":[")
            members.forEachIndexed { i, m -> if (i > 0) w.write(","); w.write(FamilyJson.encodeToString(MemberDto.serializer(), m)) }
            // Medien zuerst, damit beim Wiederherstellen die neuen IDs feststehen, bevor die Einträge kommen
            w.write("],\"media\":[")
            var first = true
            wanted.forEachIndexed { i, id ->
                progress("Bilder und Dateien ${i + 1} / ${wanted.size}")
                val f = File(tmp, id.filter { it.isLetterOrDigit() || it == '-' })
                val ok = runCatching { api.downloadMediaTo(id, f) }.isSuccess && f.length() in 1..MAX_MEDIA_BYTES
                if (!ok) { skipped++; f.delete(); return@forEachIndexed }
                val bytes = f.readBytes(); f.delete()
                if (!first) w.write(",")
                first = false
                w.write("{\"id\":${str(id)},\"mime\":${str(sniffMime(bytes) ?: "application/octet-stream")},\"data\":\"")
                w.write(Base64.encodeToString(bytes, Base64.NO_WRAP))
                w.write("\"}")
                mediaCount++
            }
            w.write("],\"records\":[")
            parsed.forEachIndexed { i, (r, d) ->
                if (i > 0) w.write(",\n")
                w.write(buildJsonObject {
                    put("id", r.id); put("type", r.type); put("ownerId", r.ownerId); put("updatedAt", r.updatedAt); put("data", d)
                }.toString())
            }
            w.write("]}")
        }
        tmp.deleteRecursively()
        Result(parsed.size, mediaCount, skipped)
    }

    /**
     * Stellt eine Sicherung wieder her. Bilder werden neu hochgeladen (neue IDs), Einträge mit gleicher ID
     * nur ersetzt, wenn [overwrite]. Was dieses Konto nicht ändern darf, lehnt der Server ab.
     */
    suspend fun import(input: InputStream, overwrite: Boolean, progress: (String) -> Unit = {}): Result = withContext(Dispatchers.IO) {
        val idMap = HashMap<String, String>()
        val records = ArrayList<Triple<String, String, String>>() // id, type, json
        val avatars = HashMap<String, String>() // memberId → alte Medien-ID
        var format: String? = null
        var mediaCount = 0
        var skipped = 0
        JsonReader(input.bufferedReader()).use { r ->
            r.beginObject()
            while (r.hasNext()) {
                when (r.nextName()) {
                    "format" -> format = r.nextString()
                    "members" -> {
                        r.beginArray()
                        while (r.hasNext()) {
                            val m = runCatching { FamilyJson.decodeFromJsonElement(MemberDto.serializer(), readElement(r)) }.getOrNull()
                            m?.avatarMediaId?.let { avatars[m.id] = it }
                        }
                        r.endArray()
                    }
                    "media" -> {
                        if (format != FORMAT) throw IllegalArgumentException("Das ist keine Familyplaner-Sicherung.")
                        r.beginArray()
                        while (r.hasNext()) {
                            var id: String? = null; var mime: String? = null; var data: String? = null
                            r.beginObject()
                            while (r.hasNext()) when (r.nextName()) {
                                "id" -> id = r.nextString(); "mime" -> mime = r.nextString(); "data" -> data = r.nextString(); else -> r.skipValue()
                            }
                            r.endObject()
                            progress("Bilder und Dateien ${mediaCount + skipped + 1} hochladen …")
                            val bytes = data?.let { runCatching { Base64.decode(it, Base64.DEFAULT) }.getOrNull() }
                            val newId = if (id != null && bytes != null) runCatching { api.uploadMedia(bytes, mime ?: sniffMime(bytes) ?: "image/jpeg").id }.getOrNull() else null
                            if (id != null && newId != null) { idMap[id] = newId; mediaCount++ } else skipped++
                        }
                        r.endArray()
                    }
                    "records" -> {
                        if (format != FORMAT) throw IllegalArgumentException("Das ist keine Familyplaner-Sicherung.")
                        r.beginArray()
                        while (r.hasNext()) {
                            var id: String? = null; var type: String? = null; var data: JsonElement? = null
                            r.beginObject()
                            while (r.hasNext()) when (r.nextName()) {
                                "id" -> id = r.nextString(); "type" -> type = r.nextString(); "data" -> data = readElement(r); else -> r.skipValue()
                            }
                            r.endObject()
                            if (id != null && type != null && data != null && type in RecordTypes.all && type !in SKIP_TYPES) records += Triple(id, type, data.toString())
                        }
                        r.endArray()
                    }
                    else -> r.skipValue()
                }
            }
            r.endObject()
        }
        if (format != FORMAT) throw IllegalArgumentException("Das ist keine Familyplaner-Sicherung.")
        // Alte Medien-IDs in den Einträgen durch die neu hochgeladenen ersetzen
        var restored = 0
        records.forEachIndexed { i, (id, type, json) ->
            if (i % 100 == 0) progress("Einträge ${i + 1} / ${records.size}")
            var j = json
            idMap.forEach { (old, new) -> if (j.contains(old)) j = j.replace("\"$old\"", "\"$new\"") }
            if (sync.saveRaw(type, j, id, overwrite)) restored++
        }
        // Profilbilder der Mitglieder, die es in dieser Familie gibt
        val present = account.members.first().associateBy { it.id }
        var avatarCount = 0
        avatars.forEach { (memberId, old) ->
            val new = idMap[old] ?: return@forEach
            val m = present[memberId] ?: return@forEach
            if (m.avatarMediaId != null && !overwrite) return@forEach
            if (runCatching { api.setAvatar(memberId, new) }.isSuccess) avatarCount++
        }
        if (avatarCount > 0) runCatching { account.refresh() }
        sync.syncSoon()
        Result(restored, mediaCount, skipped, avatarCount)
    }

    private fun readElement(r: JsonReader): JsonElement = when (r.peek()) {
        JsonToken.BEGIN_OBJECT -> {
            val map = LinkedHashMap<String, JsonElement>()
            r.beginObject(); while (r.hasNext()) { val k = r.nextName(); map[k] = readElement(r) }; r.endObject()
            JsonObject(map)
        }
        JsonToken.BEGIN_ARRAY -> {
            val list = ArrayList<JsonElement>()
            r.beginArray(); while (r.hasNext()) list += readElement(r); r.endArray()
            JsonArray(list)
        }
        JsonToken.STRING -> JsonPrimitive(r.nextString())
        JsonToken.NUMBER -> {
            val s = r.nextString()
            JsonPrimitive(s.toLongOrNull() ?: s.toDoubleOrNull() ?: 0)
        }
        JsonToken.BOOLEAN -> JsonPrimitive(r.nextBoolean())
        JsonToken.NULL -> { r.nextNull(); JsonNull }
        else -> { r.skipValue(); JsonNull }
    }
}
