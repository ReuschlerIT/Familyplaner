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
            runCatching { petWorld(familyId, local, now) }.onFailure { log.warn("Tierwelt", it) }
        }
    }

    // ---------- 3D-Tierwelt (0.18.1) ----------

    /** Hunger-Erinnerung an die Besitzenden (höchstens einmal am Tag je Tier, 9–19 Uhr) und Start der Wochen-Quest (montags ab 9 Uhr). */
    private fun petWorld(familyId: String, local: ZonedDateTime, now: Long) {
        if (local.hour !in 9..19) return
        val pets = sync.recordsOfType(familyId, RecordTypes.PET, PetData.serializer())
        if (pets.isEmpty()) return
        val readers = notifications.readersOf(familyId, Module.GAMES)
        val today = local.toLocalDate()
        pets.forEach { (id, p) ->
            if (PetWorld.farewellDue(p, now)) return@forEach   // wartet auf den Abschied, braucht keine Pflege mehr
            val cur = PetWorld.current(p, now)
            if (cur.hunger >= 25 && cur.energy >= 15) return@forEach
            if (!setFlag("pethunger:$id:$today")) return@forEach
            val (title, text) = if (cur.hunger < 25) "🥺 ${p.name} hat Hunger" to "Schau unter Spiele → Haustier vorbei und füttere ${p.name}."
                else "😴 ${p.name} ist sehr müde" to "Leg ${p.name} unter Spiele → Haustier schlafen."
            notifications.emit(familyId, readers.filter { it.memberId in p.owners }, NotificationKind.GAME_TURN, title, text,
                "familyplaner://open/petworld", null, groupKey = "petworld")
        }
        if (local.dayOfWeek == java.time.DayOfWeek.MONDAY) {
            val week = PetQuests.weekKey(now, local.zone)
            if (setFlag("petquest:$familyId:$week")) {
                val kind = PetQuests.kindFor(week)
                notifications.emit(familyId, readers, NotificationKind.GAME_TURN, "${kind.emoji} Neue Haustier-Wochen-Quest",
                    "${kind.title}. Geschafft gibt es ${PetQuests.REWARD_TREATS} Leckerlis für alle.", "familyplaner://open/petworld", null, groupKey = "petworld")
            }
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
        Waste.places(s).forEach { p ->
            if (p.icsUrl.isNullOrBlank()) return@forEach
            // Einmal am Tag; nach einem Fehler nach 6 Stunden erneut
            val wait = if (p.lastError != null) 6 * 3_600_000L else 24 * 3_600_000L
            if (p.lastFetchAt != null && now - p.lastFetchAt!! < wait) return@forEach
            runCatching { refreshWaste(familyId, p.id) }
        }
    }

    /** Kalender neu laden: einen Wohnort ([placeId]) oder alle mit Link (null). Liefert die Anzahl der Termine. */
    suspend fun refreshWaste(familyId: String, placeId: String? = null): Int {
        val s = sync.record(familyId, WasteSettingsData.ID, WasteSettingsData.serializer()) ?: throw badRequest("no_waste", "Zuerst den Link zum Abfallkalender eintragen.")
        val targets = Waste.places(s).filter { (placeId == null || it.id == placeId) && !it.icsUrl.isNullOrBlank() }
        if (targets.isEmpty()) throw badRequest("no_waste", "Zuerst den Link zum Abfallkalender eintragen.")
        var total = 0
        var failed: ApiException? = null
        targets.forEach { p ->
            val url = p.icsUrl!!.replaceFirst("webcal://", "https://")
            val text = runCatching { fetchIcs(url) }.getOrElse { e ->
                saveWastePlace(familyId, p.copy(lastFetchAt = clock.now(), lastError = "Abruf fehlgeschlagen: ${e.message?.take(120) ?: "unbekannt"}"))
                failed = ApiException(HttpStatusCode.BadGateway, "waste_fetch", "Der Abfallkalender „${p.name}“ konnte nicht geladen werden.")
                return@forEach
            }
            total += runCatching { importWaste(familyId, text, p.id) }.getOrElse { if (it is ApiException) { failed = it; 0 } else throw it }
        }
        if (total == 0) failed?.let { throw it }
        return total
    }

    /** ICS-Text für einen Wohnort übernehmen (aus dem Link oder als Datei hochgeladen). */
    fun importWaste(familyId: String, text: String, placeId: String? = null): Int {
        if (text.length > 3_000_000) throw badRequest("too_large", "Der Kalender ist zu groß.")
        val s = sync.record(familyId, WasteSettingsData.ID, WasteSettingsData.serializer()) ?: WasteSettingsData()
        val place = Waste.place(s, placeId) ?: throw notFound("Wohnort nicht gefunden.")
        val pid = place.id.ifEmpty { null }
        val today = Instant.ofEpochMilli(clock.now()).atZone(zone(familyId)).toLocalDate()
        if (!text.contains("BEGIN:VEVENT", ignoreCase = true)) {
            saveWastePlace(familyId, place.copy(lastFetchAt = clock.now(), lastError = "Keine Termine gefunden (kein iCal/ICS-Kalender)."))
            throw badRequest("bad_ics", "Das ist kein iCal/ICS-Kalender.")
        }
        val pickups = Waste.fromIcs(text, today.minusDays(7), today.plusDays(400), pid)
        val keep = pickups.associateBy { WastePickupData.idFor(it.date, it.kind, it.title, it.placeId) }
        // künftige Termine dieses Wohnorts, die nicht mehr im Kalender stehen, entfernen
        sync.recordsOfType(familyId, RecordTypes.WASTE_PICKUP, WastePickupData.serializer()).forEach { (id, p) ->
            if (p.placeId == pid && id !in keep && !LocalDate.parse(p.date).isBefore(today)) sync.systemUpsert(familyId, RecordTypes.WASTE_PICKUP, id, "", null, deleted = true, notify = false)
        }
        val existing = sync.recordsOfType(familyId, RecordTypes.WASTE_PICKUP, WastePickupData.serializer()).toMap()
        keep.forEach { (id, p) ->
            if (existing[id] != p) sync.systemUpsert(familyId, RecordTypes.WASTE_PICKUP, id, "", FamilyJson.encodeToString(WastePickupData.serializer(), p), notify = false)
        }
        saveWastePlace(familyId, place.copy(lastFetchAt = clock.now(), lastError = if (pickups.isEmpty()) "Keine künftigen Abholtermine im Kalender." else null, count = pickups.size))
        return pickups.size
    }

    private fun saveWastePlace(familyId: String, p: WastePlace) {
        val s = sync.record(familyId, WasteSettingsData.ID, WasteSettingsData.serializer()) ?: WasteSettingsData()
        sync.systemUpsert(familyId, RecordTypes.WASTE_SETTINGS, WasteSettingsData.ID, "", FamilyJson.encodeToString(WasteSettingsData.serializer(), Waste.withPlace(s, p)))
    }

    private fun wasteReminder(familyId: String, local: ZonedDateTime) {
        val s = sync.record(familyId, WasteSettingsData.ID, WasteSettingsData.serializer()) ?: return
        if (local.hour < s.remindHour) return
        val tomorrow = local.toLocalDate().plusDays(1)
        val all = sync.recordsOfType(familyId, RecordTypes.WASTE_PICKUP, WastePickupData.serializer()).filter { it.second.date == tomorrow.toString() }
        val several = Waste.places(s).size > 1
        Waste.places(s).forEach { place ->
            val due = all.filter { (it.second.placeId ?: Waste.MAIN) == place.id && it.second.kind !in place.muted }
            // Erster Wohnort: alter Schlüssel, damit nach dem Update nicht doppelt erinnert wird
            val flag = if (place.id == Waste.MAIN) "waste:$familyId:$tomorrow" else "waste:$familyId:${place.id}:$tomorrow"
            if (due.isEmpty() || !setFlag(flag)) return@forEach
            val readers = notifications.readersOf(familyId, Module.WASTE).filter { place.memberIds.isEmpty() || it.memberId in place.memberIds }
            if (readers.isEmpty()) return@forEach
            val names = family.memberNames(familyId)
            val at = if (several) " (${place.name})" else ""
            val what = due.joinToString(", ") { "${it.second.kind.emoji} ${it.second.title}" }
            // Zuständige bekommen eine persönliche Nachricht, alle anderen den Hinweis, wer dran ist
            val byPerson = due.groupBy { Waste.responsibleFor(place, it.second.kind, tomorrow) }
            notifications.emit(familyId, readers, NotificationKind.WASTE, "🗑️ Morgen$at: $what",
                byPerson.entries.joinToString(" · ") { (who, list) ->
                    (who?.let { names[it] } ?: "Jemand") + " stellt " + list.joinToString(" und ") { it.second.title } + " raus"
                }, "familyplaner://open/waste", groupKey = "waste:${place.id}:$tomorrow",
                textFor = { r ->
                    val mine = byPerson[r.memberId]
                    if (mine != null) "🗑️ Du bist dran$at: ${mine.joinToString(" und ") { it.second.title }} rausstellen" to
                        "Abholung morgen, ${tomorrow.format(dayFmt)}."
                    else "🗑️ Morgen$at: $what" to byPerson.entries.joinToString(" · ") { (who, list) ->
                        (who?.let { names[it] } ?: "Noch niemand eingeteilt") + ": " + list.joinToString(" und ") { it.second.title }
                    }
                })
        }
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

    // ---------- 0.10.0: Szenen, Bewegungsmelder, Erreichbarkeit ----------

    /** Aktionen ausführen (Szene/Automatik). „light.*“ schaltet alle Lichter. Liefert die Zahl der Fehlschläge. */
    suspend fun runActions(actions: List<SmartAction>): Int {
        if (!smartHomeConfigured) throw badRequest("no_ha", "Home Assistant ist auf dem Server nicht eingerichtet.")
        var failed = 0
        actions.filter { SmartScenes.validAction(it) }.forEach { a ->
            val domain = SmartHome.domainOf(a.entityId)
            val service = when (domain) {
                "scene", "script" -> "turn_on"
                "cover" -> when (a.action) { "on" -> "open_cover"; "off" -> "close_cover"; else -> "toggle" }
                "lock" -> if (a.action == "on") "unlock" else "lock"
                else -> when (a.action) { "on" -> "turn_on"; "off" -> "turn_off"; else -> "toggle" }
            }
            val target = if (a.entityId.endsWith(".*")) "all" else a.entityId
            val ok = runCatching { ha("POST", "/api/services/$domain/$service", "{\"entity_id\":\"$target\"}").first in 200..299 }.getOrDefault(false)
            if (!ok) failed++
        }
        return failed
    }

    /** Bewegungs- und Anwesenheitsmelder aus Home Assistant (für Eltern, Infoscreen-Einstellung). */
    suspend fun motionSensors(caller: Caller): List<SmartEntityDto> {
        if (!caller.isParent) throw forbidden()
        val (status, body) = runCatching { ha("GET", "/api/states") }.getOrElse { throw ApiException(HttpStatusCode.BadGateway, "ha_unreachable", "Home Assistant ist nicht erreichbar.") }
        if (status !in 200..299) throw ApiException(HttpStatusCode.BadGateway, "ha_error", "Home Assistant antwortet mit Fehler $status.")
        return (FamilyJson.parseToJsonElement(body) as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.filter { o ->
            val id = o["entity_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val cls = (o["attributes"] as? JsonObject)?.get("device_class")?.jsonPrimitive?.contentOrNull
            id.startsWith("binary_sensor.") && (cls in setOf("motion", "occupancy", "presence", "moving") || "motion" in id || "bewegung" in id)
        }.mapNotNull(::parseState).sortedBy { it.name.lowercase() }
    }

    private val motionCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, MotionState>>()

    /** Zustand eines Bewegungsmelders (2 Sekunden zwischengespeichert, damit mehrere Tablets HA nicht überlasten). */
    suspend fun motion(entityId: String): MotionState {
        if (!smartHomeConfigured) return MotionState(false, false, error = "Home Assistant ist nicht eingerichtet.")
        val now = clock.now()
        motionCache[entityId]?.let { (at, m) -> if (now - at < 2_000) return m }
        val m = runCatching {
            val (status, body) = ha("GET", "/api/states/$entityId")
            if (status !in 200..299) MotionState(true, false, error = "Home Assistant: $status")
            else {
                val o = FamilyJson.parseToJsonElement(body).jsonObject
                val changed = o["last_changed"]?.jsonPrimitive?.contentOrNull?.let { runCatching { java.time.OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() }
                MotionState(true, o["state"]?.jsonPrimitive?.contentOrNull == "on", changed)
            }
        }.getOrElse { MotionState(true, false, error = "Home Assistant ist nicht erreichbar.") }
        motionCache[entityId] = now to m
        return m
    }

    /** Für den Server-Zustand: „ok“, „nicht eingerichtet“ oder Fehlertext. */
    suspend fun haHealth(): String {
        if (!smartHomeConfigured) return "nicht eingerichtet"
        return runCatching {
            when (val st = ha("GET", "/api/").first) { in 200..299 -> "ok"; 401 -> "Zugangsschlüssel abgelehnt"; else -> "Fehler $st" }
        }.getOrElse { "nicht erreichbar" }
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
