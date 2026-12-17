package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Abläufe der Version 0.9.0:
 *  - Müllabfuhr: ICS-Kalender der Gemeinde abrufen (täglich) bzw. Datei importieren, Erinnerung am Vorabend
 *  - Abos & Verträge: Erinnerung vor Ablauf der Kündigungsfrist
 *  - Zeitkapsel: am Freischalt-Tag ausliefern und Bescheid geben
 *  - Familienrat: neue Abstimmung, Ergebnis
 *  - Smart-Home: Geräte über Home Assistant schalten
 */
class ExtrasService(
    private val db: Db,
    private val family: FamilyService,
    private val sync: SyncService,
    private val notifications: NotificationService,
    private val clock: AppClock,
    private val haUrl: String?,
    private val haToken: String?,
    /** Für Tests austauschbar: lädt einen ICS-Kalender. */
    var fetchIcs: suspend (String) -> String = { url -> defaultFetch(url) },
    /** Für Tests austauschbar: Home-Assistant-Anfrage (Methode, Pfad, JSON) → (Status, Antwort). */
    var haCall: (suspend (String, String, String?) -> Pair<Int, String>)? = null,
) {
    private val log = org.slf4j.LoggerFactory.getLogger("Extras")
    private val dayFmt = DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMAN)
    private val dateFmt = DateTimeFormatter.ofPattern("d.M.yyyy", Locale.GERMAN)

    private fun zone(familyId: String): ZoneId = runCatching { ZoneId.of(family.familyTimezone(familyId)) }.getOrDefault(ZoneId.of("Europe/Berlin"))

    private fun setFlag(key: String): Boolean = db.tx {
        if (MonitorFlags.selectAll().where { MonitorFlags.key eq key }.count() > 0) false
        else { MonitorFlags.insert { it[MonitorFlags.key] = key; it[createdAt] = clock.now() }; true }
    }

    // ====================== Reaktionen auf Änderungen ======================

    fun onChange(caller: Caller, type: String, id: String, old: String?, new: String?, deleted: Boolean) {
        if (deleted || type != RecordTypes.POLL) return
        runCatching {
            val p = new?.let { FamilyJson.decodeFromString<FamilyPollData>(it) } ?: return
            val before = old?.let { runCatching { FamilyJson.decodeFromString<FamilyPollData>(it) }.getOrNull() }
            val readers = notifications.readersOf(caller.familyId, Module.POLLS)
            if (before == null) {
                val name = family.memberNames(caller.familyId)[caller.memberId] ?: "Jemand"
                notifications.emit(caller.familyId, readers, NotificationKind.POLL, "${p.emoji} Familienrat: ${p.question}",
                    "$name fragt: ${p.options.joinToString(" · ")}", "familyplaner://open/polls", actorId = caller.memberId, groupKey = "poll:$id")
            } else if (!before.closed && p.closed) pollResult(caller.familyId, id, p, readers)
        }.onFailure { log.warn("Folgeaktion fehlgeschlagen", it) }
    }

    private fun pollResult(familyId: String, id: String, p: FamilyPollData, readers: List<NotificationService.Recipient> = notifications.readersOf(familyId, Module.POLLS)) {
        if (!setFlag("poll-result:$id")) return
        val win = FamilyPolls.winners(p).map { p.options[it] }
        val text = when {
            win.isEmpty() -> "Niemand hat abgestimmt."
            win.size == 1 -> "Gewonnen hat: ${win.single()} (${FamilyPolls.counts(p).max()} Stimmen)"
            else -> "Gleichstand: ${win.joinToString(" / ")}"
        }
        notifications.emit(familyId, readers, NotificationKind.POLL, "${p.emoji} Ergebnis: ${p.question}", text, "familyplaner://open/polls", groupKey = "poll:$id")
    }

    // ====================== Hintergrund (jede Minute) ======================

    suspend fun monitor() {
        val now = clock.now()
        db.tx { Families.selectAll().map { it[Families.id] } }.forEach { familyId ->
            val local = Instant.ofEpochMilli(now).atZone(zone(familyId))
            runCatching { wasteFetchIfDue(familyId, now) }.onFailure { log.warn("Müllkalender", it) }
            runCatching { wasteReminder(familyId, local) }.onFailure { log.warn("Müll-Erinnerung", it) }
            runCatching { subscriptions(familyId, local) }.onFailure { log.warn("Abos", it) }
            runCatching { capsules(familyId, local) }.onFailure { log.warn("Zeitkapsel", it) }
            runCatching { pollsClosing(familyId, now) }.onFailure { log.warn("Familienrat", it) }
        }
    }

    private fun pollsClosing(familyId: String, now: Long) {
        sync.recordsOfType(familyId, RecordTypes.POLL, FamilyPollData.serializer()).forEach { (id, p) ->
            if (!p.closed && p.closesAt != null && p.closesAt!! <= now) pollResult(familyId, id, p)
        }
    }

    // ---------- Abos & Verträge ----------

    private fun subscriptions(familyId: String, local: ZonedDateTime) {
        if (local.hour < 9) return
        val today = local.toLocalDate()
        val parents = notifications.readersOf(familyId, Module.SUBSCRIPTIONS).filter { it.role == Role.PARENT }
        sync.recordsOfType(familyId, RecordTypes.SUBSCRIPTION, SubscriptionData.serializer()).forEach { (id, s) ->
            val term = Subscriptions.nextTerm(s, today) ?: return@forEach
            val left = java.time.temporal.ChronoUnit.DAYS.between(today, term.cancelBy)
            // Erinnerung X Tage vorher und am letzten Tag
            if (left != s.remindDaysBefore.toLong() && left != 0L) return@forEach
            if (!setFlag("sub:$id:${term.cancelBy}:$left")) return@forEach
            val title = if (left == 0L) "⏰ Heute kündigen: ${s.name}" else "⏰ ${s.name}: noch $left Tage bis zur Kündigungsfrist"
            notifications.emit(familyId, parents, NotificationKind.SUBSCRIPTION, title,
                "Kündigen bis ${term.cancelBy.format(dateFmt)}, sonst verlängert sich der Vertrag bis ${term.termEnd.format(dateFmt)}.",
                "familyplaner://open/subscriptions")
        }
    }

    // ---------- Zeitkapsel ----------

    private fun capsules(familyId: String, local: ZonedDateTime) {
        if (local.hour < 7) return
        val today = local.toLocalDate()
        sync.recordsOfType(familyId, RecordTypes.MEMORY, MemoryData.serializer()).forEach { (id, m) ->
            val unlock = m.unlockOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return@forEach
            if (unlock.isAfter(today) || unlock.isBefore(today.minusDays(3))) return@forEach
            if (!setFlag("capsule:$id")) return@forEach
            sync.touch(familyId, id)
            val kid = m.forMemberId ?: return@forEach
            val member = family.activeMembers(familyId).firstOrNull { it.first == kid } ?: return@forEach
            val from = m.authorId?.let { family.memberNames(familyId)[it] }
            notifications.emit(familyId, listOf(NotificationService.Recipient(member.first, member.second)), NotificationKind.TIME_CAPSULE,
                "💌 Die Zeitkapsel ist offen!", (if (from != null) "$from hat dir " else "Für dich liegt ") +
                    "${if (m.kind == MemoryKind.VOICE) "eine Sprachnachricht" else "ein Brief"} vom ${LocalDate.parse(m.date).format(dateFmt)} bereit.",
                "familyplaner://open/memories")
        }
    }

    // ---------- Müllabfuhr ----------

    private suspend fun wasteFetchIfDue(familyId: String, now: Long) {
        val s = sync.record(familyId, WasteSettingsData.ID, WasteSettingsData.serializer()) ?: return
        if (s.icsUrl.isNullOrBlank()) return
        // Einmal am Tag; nach einem Fehler nach 6 Stunden erneut
        val wait = if (s.lastError != null) 6 * 3_600_000L else 24 * 3_600_000L
        if (s.lastFetchAt != null && now - s.lastFetchAt!! < wait) return
        refreshWaste(familyId)
    }

    /** Kalender der Gemeinde neu laden. Liefert die Anzahl der Termine. */
    suspend fun refreshWaste(familyId: String): Int {
        val s = sync.record(familyId, WasteSettingsData.ID, WasteSettingsData.serializer()) ?: throw badRequest("no_waste", "Zuerst den Link zum Abfallkalender eintragen.")
        val url = s.icsUrl?.replaceFirst("webcal://", "https://") ?: throw badRequest("no_waste", "Zuerst den Link zum Abfallkalender eintragen.")
        val text = runCatching { fetchIcs(url) }.getOrElse { e ->
            saveWasteState(familyId, s.copy(lastFetchAt = clock.now(), lastError = "Abruf fehlgeschlagen: ${e.message?.take(120) ?: "unbekannt"}"))
            throw ApiException(HttpStatusCode.BadGateway, "waste_fetch", "Der Abfallkalender konnte nicht geladen werden.")
        }
        return importWaste(familyId, text, s)
    }

    /** ICS-Text übernehmen (aus dem Link oder als Datei hochgeladen). */
    fun importWaste(familyId: String, text: String, settings: WasteSettingsData? = null): Int {
        if (text.length > 3_000_000) throw badRequest("too_large", "Der Kalender ist zu groß.")
        val s = settings ?: sync.record(familyId, WasteSettingsData.ID, WasteSettingsData.serializer()) ?: WasteSettingsData()
        val today = Instant.ofEpochMilli(clock.now()).atZone(zone(familyId)).toLocalDate()
        if (!text.contains("BEGIN:VEVENT", ignoreCase = true)) {
            saveWasteState(familyId, s.copy(lastFetchAt = clock.now(), lastError = "Keine Termine gefunden (kein iCal/ICS-Kalender)."))
            throw badRequest("bad_ics", "Das ist kein iCal/ICS-Kalender.")
        }
        val pickups = Waste.fromIcs(text, today.minusDays(7), today.plusDays(400))
        val keep = pickups.associateBy { WastePickupData.idFor(it.date, it.kind, it.title) }
        // künftige Termine, die nicht mehr im Kalender stehen, entfernen
        sync.recordsOfType(familyId, RecordTypes.WASTE_PICKUP, WastePickupData.serializer()).forEach { (id, p) ->
            if (id !in keep && !LocalDate.parse(p.date).isBefore(today)) sync.systemUpsert(familyId, RecordTypes.WASTE_PICKUP, id, "", null, deleted = true, notify = false)
        }
        val existing = sync.recordsOfType(familyId, RecordTypes.WASTE_PICKUP, WastePickupData.serializer()).toMap()
        keep.forEach { (id, p) ->
            if (existing[id] != p) sync.systemUpsert(familyId, RecordTypes.WASTE_PICKUP, id, "", FamilyJson.encodeToString(WastePickupData.serializer(), p), notify = false)
        }
        saveWasteState(familyId, s.copy(lastFetchAt = clock.now(), lastError = if (pickups.isEmpty()) "Keine künftigen Abholtermine im Kalender." else null, count = pickups.size))
        return pickups.size
    }

    private fun saveWasteState(familyId: String, s: WasteSettingsData) {
        sync.systemUpsert(familyId, RecordTypes.WASTE_SETTINGS, WasteSettingsData.ID, "", FamilyJson.encodeToString(WasteSettingsData.serializer(), s))
    }

    private fun wasteReminder(familyId: String, local: ZonedDateTime) {
        val s = sync.record(familyId, WasteSettingsData.ID, WasteSettingsData.serializer()) ?: return
        if (local.hour < s.remindHour) return
        val tomorrow = local.toLocalDate().plusDays(1)
        val due = sync.recordsOfType(familyId, RecordTypes.WASTE_PICKUP, WastePickupData.serializer())
            .filter { it.second.date == tomorrow.toString() && it.second.kind !in s.muted }
        if (due.isEmpty() || !setFlag("waste:$familyId:$tomorrow")) return
        val readers = notifications.readersOf(familyId, Module.WASTE)
        val names = family.memberNames(familyId)
        val what = due.joinToString(", ") { "${it.second.kind.emoji} ${it.second.title}" }
        // Zuständige bekommen eine persönliche Nachricht, alle anderen den Hinweis, wer dran ist
        val byPerson = due.groupBy { Waste.responsibleFor(s, it.second.kind, tomorrow) }
        notifications.emit(familyId, readers, NotificationKind.WASTE, "🗑️ Morgen: $what",
            byPerson.entries.joinToString(" · ") { (who, list) ->
                (who?.let { names[it] } ?: "Jemand") + " stellt " + list.joinToString(" und ") { it.second.title } + " raus"
            }, "familyplaner://open/waste", groupKey = "waste:$tomorrow",
            textFor = { r ->
                val mine = byPerson[r.memberId]
                if (mine != null) "🗑️ Du bist dran: ${mine.joinToString(" und ") { it.second.title }} rausstellen" to
                    "Abholung morgen, ${tomorrow.format(dayFmt)}."
                else "🗑️ Morgen: $what" to byPerson.entries.joinToString(" · ") { (who, list) ->
                    (who?.let { names[it] } ?: "Noch niemand eingeteilt") + ": " + list.joinToString(" und ") { it.second.title }
                }
            })
    }

    // ====================== Smart-Home (Home Assistant) ======================

    val smartHomeConfigured: Boolean get() = (haUrl != null && haToken != null) || haCall != null

    private suspend fun ha(method: String, path: String, body: String? = null): Pair<Int, String> {
        haCall?.let { return it(method, path, body) }
        val url = haUrl ?: throw badRequest("no_ha", "Home Assistant ist auf dem Server nicht eingerichtet.")
        val client = HttpClient(CIO) { install(HttpTimeout) { requestTimeoutMillis = 8_000 } }
        return client.use { c ->
            val r = if (method == "POST") c.post(url + path) {
                header("Authorization", "Bearer $haToken"); contentType(ContentType.Application.Json); setBody(body ?: "{}")
            } else c.get(url + path) { header("Authorization", "Bearer $haToken") }
            r.status.value to r.bodyAsText()
        }
    }

    private fun parseState(o: JsonObject): SmartEntityDto? {
        val id = o["entity_id"]?.jsonPrimitive?.contentOrNull ?: return null
        val attrs = o["attributes"] as? JsonObject
        val name = attrs?.get("friendly_name")?.jsonPrimitive?.contentOrNull ?: id
        val power = (attrs?.get("current_power_w") ?: attrs?.get("power"))?.let { (it as? JsonPrimitive)?.contentOrNull }?.let { "$it W" }
        return SmartEntityDto(id, name, o["state"]?.jsonPrimitive?.contentOrNull ?: "unknown", SmartHome.domainOf(id), power = power)
    }

    /** Alle schaltbaren Geräte aus Home Assistant (für Eltern zum Freigeben). */
    suspend fun entities(caller: Caller): List<SmartEntityDto> {
        if (!caller.isParent) throw forbidden("Nur Eltern geben Geräte frei.")
        val (status, body) = runCatching { ha("GET", "/api/states") }.getOrElse { throw ApiException(HttpStatusCode.BadGateway, "ha_unreachable", "Home Assistant ist nicht erreichbar.") }
        if (status == 401) throw ApiException(HttpStatusCode.BadGateway, "ha_auth", "Home Assistant lehnt den Zugangsschlüssel ab.")
        if (status !in 200..299) throw ApiException(HttpStatusCode.BadGateway, "ha_error", "Home Assistant antwortet mit Fehler $status.")
        return (FamilyJson.parseToJsonElement(body) as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(::parseState) }
            .filter { SmartHome.validEntity(it.entityId) }.sortedWith(compareBy({ it.domain }, { it.name.lowercase() }))
    }

    private fun canSwitch(caller: Caller, d: SmartDeviceData): Boolean =
        caller.isParent || (d.kidsMaySwitch && family.permissionsOf(caller.memberId, caller.role)[Module.SMART_HOME] == PermissionLevel.WRITE)

    /** Freigegebene Geräte mit aktuellem Zustand. */
    suspend fun status(caller: Caller): SmartHomeStatus {
        if ((family.permissionsOf(caller.memberId, caller.role)[Module.SMART_HOME] ?: PermissionLevel.NONE) == PermissionLevel.NONE) throw forbidden()
        val devices = sync.recordsOfType(caller.familyId, RecordTypes.SMART_DEVICE, SmartDeviceData.serializer()).map { it.second }
        fun dto(d: SmartDeviceData, state: String, power: String? = null) =
            SmartEntityDto(d.entityId, d.name, state, SmartHome.domainOf(d.entityId), emoji = d.emoji, room = d.room, canSwitch = canSwitch(caller, d), power = power)
        if (!smartHomeConfigured) return SmartHomeStatus(false, false, devices.map { dto(it, "unknown") }, "Home Assistant ist auf dem Server noch nicht eingerichtet (FP_HA_URL, FP_HA_TOKEN).")
        if (devices.isEmpty()) return SmartHomeStatus(true, true, emptyList())
        val states = runCatching { ha("GET", "/api/states") }.getOrNull()
        if (states == null || states.first !in 200..299) return SmartHomeStatus(true, false, devices.map { dto(it, "unknown") },
            if (states?.first == 401) "Home Assistant lehnt den Zugangsschlüssel ab." else "Home Assistant ist gerade nicht erreichbar.")
        val byId = (FamilyJson.parseToJsonElement(states.second) as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(::parseState) }.associateBy { it.entityId }
        return SmartHomeStatus(true, true, devices.map { d -> byId[d.entityId]?.let { dto(d, it.state, it.power) } ?: dto(d, "unavailable") })
    }

    /** Gerät schalten: action = toggle, on, off. */
    suspend fun switch(caller: Caller, entityId: String, action: String): SmartEntityDto {
        val d = sync.recordsOfType(caller.familyId, RecordTypes.SMART_DEVICE, SmartDeviceData.serializer()).map { it.second }.firstOrNull { it.entityId == entityId }
            ?: throw notFound("Dieses Gerät ist nicht freigegeben.")
        if (!canSwitch(caller, d)) throw forbidden("Du darfst dieses Gerät nicht schalten.")
        val domain = SmartHome.domainOf(entityId)
        val service = when (domain) {
            "scene", "script" -> "turn_on"
            "cover" -> when (action) { "on" -> "open_cover"; "off" -> "close_cover"; else -> "toggle" }
            "lock" -> if (action == "on") "unlock" else "lock"
            else -> when (action) { "on" -> "turn_on"; "off" -> "turn_off"; else -> "toggle" }
        }
        val (status, body) = runCatching { ha("POST", "/api/services/$domain/$service", "{\"entity_id\":\"$entityId\"}") }
            .getOrElse { throw ApiException(HttpStatusCode.BadGateway, "ha_unreachable", "Home Assistant ist nicht erreichbar.") }
        if (status !in 200..299) throw ApiException(HttpStatusCode.BadGateway, "ha_error", "Schalten fehlgeschlagen (Home Assistant: $status).")
        val changed = (runCatching { FamilyJson.parseToJsonElement(body) }.getOrNull() as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonObject)?.let(::parseState) }.firstOrNull { it.entityId == entityId }
        val state = changed?.state ?: runCatching { ha("GET", "/api/states/$entityId").second.let { parseState(FamilyJson.parseToJsonElement(it).jsonObject)?.state } }.getOrNull() ?: "unknown"
        return SmartEntityDto(entityId, d.name, state, domain, emoji = d.emoji, room = d.room, canSwitch = true, power = changed?.power)
    }

    companion object {
        suspend fun defaultFetch(url: String): String {
            val client = HttpClient(CIO) { install(HttpTimeout) { requestTimeoutMillis = 20_000 } }
            return client.use { c ->
                val r = c.get(url) { header("User-Agent", "Familyplaner (Abfallkalender)"); header("Accept", "text/calendar, */*") }
                if (!r.status.isSuccess()) error("HTTP ${r.status.value}")
                r.bodyAsText().also { if (it.length > 3_000_000) error("zu groß") }
            }
        }
    }
}
