package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.server.NotificationService.Recipient
import de.reuschlerit.familyplaner.shared.*
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.less
import org.jetbrains.exposed.sql.SqlExpressionBuilder.like
import org.jetbrains.exposed.sql.SqlExpressionBuilder.neq
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * Standort, Verlauf, Sicherheitszonen und SOS (Abschnitte 3.7, 10, 11).
 *
 * Sichtbarkeit:
 * - Eltern sehen alle Mitglieder, die ihren Standort teilen.
 * - Kinder (mit Recht auf das Modul Karte) sehen sich selbst, ihre Geschwister und Eltern, die das erlauben.
 *   Eltern können sich zeitweise verbergen: nach Zone des Kindes oder nach festem Rhythmus ([LocationHide], 0.23.0).
 * - Verlauf: Eltern von allen, Kinder nur den eigenen.
 */
class LocationService(
    private val db: Db,
    private val family: FamilyService,
    private val sync: SyncService,
    private val notifications: NotificationService,
    private val clock: AppClock,
    private val retentionDays: Int,
) {
    private val time = DateTimeFormatter.ofPattern("HH:mm")

    /** 0.10.0: Zonenwechsel melden (Smart-Home-Automatik, Laden-Erinnerung). [othersInside] = andere Personen in der Zone. */
    var onZoneChange: (familyId: String, memberId: String, role: Role, zoneId: String, zone: ZoneData, inside: Boolean, at: Long, othersInside: Int) -> Unit =
        { _, _, _, _, _, _, _, _ -> }

    // ---------------- Einstellungen ----------------

    private fun settingsRow(memberId: String): LocationSettingsDto = db.tx {
        LocationSettingsTable.selectAll().where { LocationSettingsTable.memberId eq memberId }.singleOrNull()?.let {
            LocationSettingsDto(memberId, it[LocationSettingsTable.sharing], it[LocationSettingsTable.visibleToChildren], it[LocationSettingsTable.pausedUntil],
                it[LocationSettingsTable.visibleOnInfoscreen],
                it[LocationSettingsTable.hideRules]?.let { json -> runCatching { FamilyJson.decodeFromString(LocationHide.serializer(), json) }.getOrNull() } ?: LocationHide())
        } ?: LocationSettingsDto(memberId, sharing = true, visibleToChildren = false)
    }

    /** Teilt das Mitglied gerade seinen Standort (eingeschaltet und nicht pausiert)? */
    fun isSharing(memberId: String): Boolean = settingsRow(memberId).let { it.sharing && (it.pausedUntil ?: 0) <= clock.now() }

    fun settings(caller: Caller): List<LocationSettingsDto> =
        family.activeMembers(caller.familyId)
            .filter { (id, role) -> (caller.isParent || id == caller.memberId) && role != Role.DEVICE }
            .map { own(caller, settingsRow(it.first)) }

    /** Verberge-Regeln gehen nur an das Elternteil selbst, nicht an das andere und nicht an Kinder. */
    private fun own(caller: Caller, s: LocationSettingsDto): LocationSettingsDto = when {
        s.memberId != caller.memberId || !caller.isParent -> s.copy(hide = LocationHide())
        s.hide.isEmpty -> s
        else -> s.copy(hiddenFor = family.activeMembers(caller.familyId).filter { it.second != Role.PARENT && it.second != Role.DEVICE }
            .map { it.first }.filter { hiddenFrom(caller.familyId, it, s.hide) })
    }

    private fun hiddenFrom(familyId: String, childId: String, hide: LocationHide): Boolean {
        if (hide.isEmpty) return false
        val known = if (hide.zones.isEmpty()) emptyMap() else sync.recordsOfType(familyId, RecordTypes.ZONE, ZoneData.serializer()).toMap()
        val now = Instant.ofEpochMilli(clock.now()).atZone(zoneId(familyId)).toLocalDateTime()
        return hide.hiddenFor(childId, now, known.keys) { zone ->
            db.tx {
                ZoneState.selectAll().where { (ZoneState.zoneId eq zone) and (ZoneState.memberId eq childId) }.singleOrNull()?.get(ZoneState.inside)
                    // neue Zone, seitdem noch keine Meldung: letzter bekannter Standort zählt
                    ?: Locations.selectAll().where { Locations.memberId eq childId }.orderBy(Locations.recordedAt, SortOrder.DESC).limit(1).singleOrNull()
                        ?.let { known.getValue(zone).contains(it[Locations.lat], it[Locations.lon]) }
            }
        }
    }

    fun updateSettings(caller: Caller, memberId: String, req: UpdateLocationSettings): LocationSettingsDto {
        val target = family.activeMembers(caller.familyId).firstOrNull { it.first == memberId } ?: throw notFound()
        val self = memberId == caller.memberId
        when {
            // Kinder: Freigabe legen die Eltern fest; das Kind selbst kann nichts ändern.
            target.second != Role.PARENT -> if (!caller.isParent) throw forbidden("Das legen deine Eltern fest.")
            // Eltern: nur die eigenen Einstellungen.
            !self -> throw forbidden("Jedes Elternteil entscheidet selbst über seinen Standort.")
        }
        if ((req.visibleToChildren != null || req.visibleOnInfoscreen != null || req.hide != null) && target.second != Role.PARENT) throw badRequest("bad_request", "Nur für Eltern.")
        if (req.hide?.valid() == false) throw badRequest("bad_hide", "Ungültige Regel zum Verbergen.")
        val old = settingsRow(memberId)
        val new = old.copy(
            sharing = req.sharing ?: old.sharing,
            visibleToChildren = req.visibleToChildren ?: old.visibleToChildren,
            pausedUntil = if (req.clearPause) null else req.pausedUntil ?: old.pausedUntil,
            visibleOnInfoscreen = req.visibleOnInfoscreen ?: old.visibleOnInfoscreen,
            hide = req.hide ?: old.hide,
        )
        val hideJson = new.hide.takeIf { !it.isEmpty }?.let { FamilyJson.encodeToString(LocationHide.serializer(), it) }
        db.tx {
            val n = LocationSettingsTable.update({ LocationSettingsTable.memberId eq memberId }) {
                it[sharing] = new.sharing; it[visibleToChildren] = new.visibleToChildren; it[pausedUntil] = new.pausedUntil
                it[visibleOnInfoscreen] = new.visibleOnInfoscreen; it[hideRules] = hideJson
            }
            if (n == 0) LocationSettingsTable.insert {
                it[LocationSettingsTable.memberId] = memberId; it[sharing] = new.sharing
                it[visibleToChildren] = new.visibleToChildren; it[pausedUntil] = new.pausedUntil
                it[visibleOnInfoscreen] = new.visibleOnInfoscreen; it[hideRules] = hideJson
            }
        }
        return own(caller, new)
    }

    // ---------------- Meldungen ----------------

    fun report(caller: Caller, req: LocationReport): LocationReportResponse {
        if (req.points.size > 500) throw badRequest("too_many", "Höchstens 500 Punkte pro Meldung.")
        if (caller.role == Role.DEVICE || !isSharing(caller.memberId)) return LocationReportResponse(0, sharing = false)
        val now = clock.now()
        val valid = req.points.filter {
            it.lat in -90.0..90.0 && it.lon in -180.0..180.0 && it.at <= now + 5 * 60_000 && it.at > now - retentionDays * 86_400_000L
        }.sortedBy { it.at }
        if (valid.isEmpty()) return LocationReportResponse(0, sharing = true)
        db.tx {
            Locations.batchInsert(valid) { p ->
                this[Locations.familyId] = caller.familyId
                this[Locations.memberId] = caller.memberId
                this[Locations.lat] = p.lat
                this[Locations.lon] = p.lon
                this[Locations.accuracy] = p.accuracy
                this[Locations.battery] = p.battery?.coerceIn(0, 100)
                this[Locations.charging] = p.charging
                this[Locations.recordedAt] = p.at
                this[Locations.receivedAt] = now
            }
            MonitorFlags.deleteWhere { key eq "silent:${caller.memberId}" }
        }
        // Zonen der Reihe nach prüfen, damit kurze Aufenthalte (z. B. ohne Netz) nicht verloren gehen.
        valid.forEach { checkZones(caller.familyId, caller.memberId, caller.role, it) }
        checkBattery(caller.familyId, caller.memberId, caller.role, valid.last())
        return LocationReportResponse(valid.size, sharing = true)
    }

    private fun zoneId(familyId: String) = runCatching { ZoneId.of(family.familyTimezone(familyId)) }.getOrDefault(ZoneId.of("Europe/Berlin"))

    private fun checkZones(familyId: String, memberId: String, role: Role, p: LocationPoint) {
        val zones = sync.recordsOfType(familyId, RecordTypes.ZONE, ZoneData.serializer())
        val tz = zoneId(familyId)
        zones.forEach { (zoneId, z) ->
            val d = Geo.distance(z.lat, z.lon, p.lat, p.lon)
            // Etwas Spielraum gegen Springen am Rand: drinnen ab Radius, draußen erst deutlich außerhalb.
            val margin = 20 + minOf((p.accuracy ?: 0f).toDouble(), 100.0) / 2
            val state = db.tx { ZoneState.selectAll().where { (ZoneState.zoneId eq zoneId) and (ZoneState.memberId eq memberId) }.singleOrNull() }
            val wasInside = state?.get(ZoneState.inside)
            val inside = when {
                d <= z.radius -> true
                d > z.radius + margin -> false
                else -> wasInside ?: false
            }
            if (wasInside == inside) return@forEach
            if (state != null && p.at < state[ZoneState.since]) return@forEach // ältere Meldung
            db.tx {
                val n = ZoneState.update({ (ZoneState.zoneId eq zoneId) and (ZoneState.memberId eq memberId) }) { it[ZoneState.inside] = inside; it[since] = p.at }
                if (n == 0) ZoneState.insert { it[ZoneState.zoneId] = zoneId; it[ZoneState.memberId] = memberId; it[ZoneState.inside] = inside; it[since] = p.at }
            }
            if (wasInside == null) return@forEach // erster bekannter Zustand: keine Meldung
            val kind = if (inside) ZoneEventKind.ENTER else ZoneEventKind.EXIT
            addEvent(familyId, memberId, kind, p.at, zoneId, z.name, p.lat, p.lon)
            val others = db.tx { ZoneState.selectAll().where { (ZoneState.zoneId eq zoneId) and (ZoneState.memberId neq memberId) and (ZoneState.inside eq true) }.count().toInt() }
            runCatching { onZoneChange(familyId, memberId, role, zoneId, z, inside, p.at, others) }
            val rule = z.rules[memberId] ?: return@forEach
            if (role == Role.PARENT) return@forEach
            val at = Instant.ofEpochMilli(p.at).atZone(tz)
            if (!z.activeAt(at)) return@forEach
            if ((inside && rule.enter) || (!inside && rule.exit)) {
                val name = family.memberNames(familyId)[memberId] ?: "Kind"
                val verb = if (inside) "hat die Zone „${z.name}“ betreten" else "hat die Zone „${z.name}“ verlassen"
                notifications.emit(
                    familyId, notifications.parentsOf(familyId), NotificationKind.ZONE,
                    "$name $verb", "${at.format(time)} Uhr", "familyplaner://open/map/$memberId", actorId = memberId,
                )
            }
        }
    }

    private fun checkBattery(familyId: String, memberId: String, role: Role, p: LocationPoint) {
        if (role == Role.PARENT) return
        val battery = p.battery ?: return
        val flag = "battery:$memberId"
        when {
            battery <= 15 && !p.charging -> if (setFlag(flag)) {
                val name = family.memberNames(familyId)[memberId] ?: "Kind"
                addEvent(familyId, memberId, ZoneEventKind.BATTERY_LOW, p.at, null, null, p.lat, p.lon)
                notifications.emit(
                    familyId, notifications.parentsOf(familyId), NotificationKind.BATTERY_LOW,
                    "🔋 Akku von $name fast leer", "Noch $battery %", "familyplaner://open/map/$memberId", actorId = memberId,
                )
            }
            battery >= 25 || p.charging -> clearFlag(flag)
        }
    }

    private fun addEvent(familyId: String, memberId: String, kind: ZoneEventKind, at: Long, zoneId: String?, zoneName: String?, lat: Double?, lon: Double?): String {
        val eventId = UUID.randomUUID().toString()
        db.tx {
            ZoneEvents.insert {
                it[id] = eventId
                it[ZoneEvents.familyId] = familyId
                it[ZoneEvents.memberId] = memberId
                it[ZoneEvents.zoneId] = zoneId
                it[ZoneEvents.zoneName] = zoneName?.take(100)
                it[ZoneEvents.kind] = kind.name
                it[ZoneEvents.at] = at
                it[ZoneEvents.lat] = lat
                it[ZoneEvents.lon] = lon
            }
        }
        return eventId
    }

    /** Merker setzen; liefert true, wenn er neu ist (dann wird gewarnt). */
    private fun setFlag(key: String): Boolean = db.tx {
        if (MonitorFlags.selectAll().where { MonitorFlags.key eq key }.count() > 0) false
        else { MonitorFlags.insert { it[MonitorFlags.key] = key; it[createdAt] = clock.now() }; true }
    }

    private fun clearFlag(key: String) = db.tx { MonitorFlags.deleteWhere { MonitorFlags.key eq key } }

    // ---------------- Abfragen ----------------

    /** Darf [caller] den Standort von [memberId] sehen? */
    private fun canSee(caller: Caller, memberId: String, role: Role): Boolean {
        if (caller.isParent || memberId == caller.memberId) return true
        if ((family.permissionsOf(caller.memberId, caller.role)[Module.MAP] ?: PermissionLevel.NONE) == PermissionLevel.NONE) return false
        if (role != Role.PARENT) return true
        // Infoscreen: eigener Schalter des Elternteils (Standard an), sonst wie bei Kindern
        val s = settingsRow(memberId)
        return if (caller.role == Role.DEVICE) s.visibleOnInfoscreen else s.visibleToChildren && !hiddenFrom(caller.familyId, caller.memberId, s.hide)
    }

    private fun requireMapAccess(caller: Caller) {
        if (!caller.isParent && (family.permissionsOf(caller.memberId, caller.role)[Module.MAP] ?: PermissionLevel.NONE) == PermissionLevel.NONE) throw forbidden()
    }

    fun latest(caller: Caller): List<MemberLocation> {
        requireMapAccess(caller)
        val zones = sync.recordsOfType(caller.familyId, RecordTypes.ZONE, ZoneData.serializer()).toMap()
        return family.activeMembers(caller.familyId)
            .filter { (id, role) -> canSee(caller, id, role) && isSharing(id) }
            .mapNotNull { (id, _) ->
                db.tx {
                    val row = Locations.selectAll().where { Locations.memberId eq id }
                        .orderBy(Locations.recordedAt, SortOrder.DESC).limit(1).singleOrNull() ?: return@tx null
                    val inZone = ZoneState.selectAll().where { (ZoneState.memberId eq id) and (ZoneState.inside eq true) }
                        .map { it[ZoneState.zoneId] }.firstOrNull { it in zones }
                    MemberLocation(
                        id, row[Locations.lat], row[Locations.lon], row[Locations.accuracy], row[Locations.battery], row[Locations.charging],
                        row[Locations.recordedAt], inZone, inZone?.let { zones[it]?.name },
                    )
                }
            }
    }

    fun history(caller: Caller, memberId: String, from: Long, to: Long): LocationHistory {
        requireMapAccess(caller)
        if (!caller.isParent && memberId != caller.memberId) throw forbidden("Du kannst nur deinen eigenen Verlauf sehen.")
        if (family.activeMembers(caller.familyId).none { it.first == memberId }) throw notFound()
        if (to <= from || to - from > 8 * 86_400_000L) throw badRequest("bad_range", "Zeitraum höchstens 8 Tage.")
        return db.tx {
            val points = Locations.selectAll()
                .where { (Locations.memberId eq memberId) and (Locations.recordedAt greaterEq from) and (Locations.recordedAt less to) }
                .orderBy(Locations.recordedAt)
                .limit(5000)
                .map { LocationPoint(it[Locations.lat], it[Locations.lon], it[Locations.accuracy], it[Locations.battery], it[Locations.charging], it[Locations.recordedAt]) }
            val events = ZoneEvents.selectAll()
                .where { (ZoneEvents.memberId eq memberId) and (ZoneEvents.at greaterEq from) and (ZoneEvents.at less to) }
                .orderBy(ZoneEvents.at)
                .map {
                    ZoneEventDto(
                        it[ZoneEvents.id], memberId, ZoneEventKind.valueOf(it[ZoneEvents.kind]), it[ZoneEvents.at],
                        it[ZoneEvents.zoneId], it[ZoneEvents.zoneName], it[ZoneEvents.lat], it[ZoneEvents.lon],
                    )
                }
            LocationHistory(memberId, points, events)
        }
    }

    // ---------------- SOS ----------------

    /** SOS: an alle Eltern, auch in Ruhezeiten; Standort wird gespeichert, auch wenn das Teilen pausiert ist. */
    fun sos(caller: Caller, req: SosRequest): SosResponse {
        val now = clock.now()
        val lat = req.lat?.takeIf { it in -90.0..90.0 }
        val lon = req.lon?.takeIf { it in -180.0..180.0 }
        if (lat != null && lon != null) db.tx {
            Locations.insert {
                it[familyId] = caller.familyId; it[memberId] = caller.memberId; it[Locations.lat] = lat; it[Locations.lon] = lon
                it[accuracy] = req.accuracy; it[battery] = req.battery?.coerceIn(0, 100); it[charging] = false
                it[recordedAt] = now; it[receivedAt] = now
            }
        }
        val eventId = addEvent(caller.familyId, caller.memberId, ZoneEventKind.SOS, now, null, null, lat, lon)
        val name = family.memberNames(caller.familyId)[caller.memberId] ?: "Jemand"
        val details = listOfNotNull(
            if (lat == null) "Standort unbekannt" else null,
            req.battery?.let { "Akku $it %" },
            Instant.ofEpochMilli(now).atZone(zoneId(caller.familyId)).format(time) + " Uhr",
        ).joinToString(" · ")
        // An alle Eltern; ist der Auslöser selbst ein Elternteil, auch an das andere Elternteil.
        val recipients = notifications.parentsOf(caller.familyId).filter { it.memberId != caller.memberId }
        val n = notifications.emit(
            caller.familyId, recipients, NotificationKind.SOS, "🆘 SOS von $name", details,
            "familyplaner://open/sos/${caller.memberId}", actorId = caller.memberId,
        )
        return SosResponse(eventId, n)
    }

    /** „Handy suchen“: Ein Elternteil lässt das Handy eines Familienmitglieds laut klingeln. */
    fun findPhone(caller: Caller, memberId: String): FindPhoneResponse {
        if (!caller.isParent) throw forbidden("Nur Eltern können ein Handy klingeln lassen.")
        val target = family.activeMembers(caller.familyId).firstOrNull { it.first == memberId }?.let { Recipient(it.first, it.second) }
            ?: throw notFound()
        if (target.memberId == caller.memberId) throw badRequest("self", "Das eigene Handy kann man nicht suchen.")
        val name = family.memberNames(caller.familyId)[caller.memberId] ?: "Ein Elternteil"
        val n = notifications.emit(caller.familyId, listOf(target), NotificationKind.FIND_PHONE, "📳 Handy wird gesucht",
            "$name lässt dieses Handy klingeln.", "familyplaner://open/home", actorId = caller.memberId)
        return FindPhoneResponse(n)
    }

    /** 0.16.2: Eltern starten bzw. aktualisieren die App auf einem Infoscreen aus der Ferne oder schalten sein Display (0.19.7). */
    fun deviceCommand(caller: Caller, memberId: String, action: String): FindPhoneResponse {
        if (!caller.isParent) throw forbidden("Nur Eltern können einen Infoscreen steuern.")
        val a = DeviceCommands.normalize(action) ?: throw badRequest("action", "Unbekannter Befehl.")
        val target = family.activeMembers(caller.familyId).firstOrNull { it.first == memberId && it.second == Role.DEVICE }
            ?.let { Recipient(it.first, it.second) } ?: throw notFound()
        val title = when (a) {
            DeviceCommands.START -> "Infoscreen starten"
            DeviceCommands.SCREEN_OFF -> "Display ausschalten"
            DeviceCommands.SCREEN_ON -> "Display einschalten"
            DeviceCommands.UNLOCK -> "Fixierung lösen"
            DeviceCommands.LOCK -> "Wieder fixieren"
            else -> "Infoscreen aktualisieren"
        }
        return FindPhoneResponse(notifications.emit(caller.familyId, listOf(target), NotificationKind.TEST, title, "", DeviceCommands.link(a), actorId = caller.memberId))
    }

    // ---------------- Hintergrundprüfungen (jede Minute) ----------------

    fun monitor() {
        val now = clock.now()
        db.tx { Families.selectAll().map { it[Families.id] } }.forEach { familyId ->
            val tz = zoneId(familyId)
            val local = Instant.ofEpochMilli(now).atZone(tz)
            val children = family.activeMembers(familyId).filter { it.second != Role.PARENT && it.second != Role.DEVICE }.map { it.first }
            val names = family.memberNames(familyId)

            // Funkstille: keine Meldung seit 30 Minuten (nur wenn das Kind zuletzt innerhalb von 24 Std. gemeldet hat).
            children.filter { isSharing(it) }.forEach { id ->
                val last = db.tx {
                    Locations.selectAll().where { Locations.memberId eq id }.orderBy(Locations.recordedAt, SortOrder.DESC).limit(1).singleOrNull()
                } ?: return@forEach
                val age = now - last[Locations.recordedAt]
                if (age in SILENT_MS..86_400_000L && setFlag("silent:$id")) {
                    addEvent(familyId, id, ZoneEventKind.SILENT, now, null, null, last[Locations.lat], last[Locations.lon])
                    notifications.emit(
                        familyId, notifications.parentsOf(familyId), NotificationKind.NOT_ARRIVED,
                        "Keine Standortmeldung von ${names[id] ?: "Kind"}", "Seit ${age / 60_000} Min. – Akku leer oder Ortung aus?",
                        "familyplaner://open/map/$id", actorId = id,
                    )
                }
            }

            // Nicht angekommen: bis zur Ankunftszeit nicht in der Zone (innerhalb einer Stunde danach prüfen).
            val minute = local.hour * 60 + local.minute
            sync.recordsOfType(familyId, RecordTypes.ZONE, ZoneData.serializer()).forEach { (zoneId, z) ->
                val by = z.arriveByMinute ?: return@forEach
                if (!z.activeOnDay(local.dayOfWeek) || minute < by || minute > by + 60) return@forEach
                z.rules.keys.filter { it in children && isSharing(it) }.forEach { id ->
                    val inside = db.tx {
                        ZoneState.selectAll().where { (ZoneState.zoneId eq zoneId) and (ZoneState.memberId eq id) }.singleOrNull()?.get(ZoneState.inside)
                    } == true
                    if (!inside && setFlag("arrive:$zoneId:$id:${local.toLocalDate()}")) {
                        addEvent(familyId, id, ZoneEventKind.NOT_ARRIVED, now, zoneId, z.name, null, null)
                        notifications.emit(
                            familyId, notifications.parentsOf(familyId), NotificationKind.NOT_ARRIVED,
                            "${names[id] ?: "Kind"} ist noch nicht in „${z.name}“ angekommen",
                            "Erwartet bis %02d:%02d Uhr".format(by / 60, by % 60), "familyplaner://open/map/$id", actorId = id,
                        )
                    }
                }
            }
        }
        cleanup()
    }

    fun cleanup() {
        val now = clock.now()
        val cutoff = now - retentionDays * 86_400_000L
        db.tx {
            Locations.deleteWhere { recordedAt less cutoff }
            ZoneEvents.deleteWhere { at less cutoff }
            // Tages-Merker (Nicht-Ankunft) nach 3 Tagen entfernen
            MonitorFlags.deleteWhere { (key like "arrive:%") and (createdAt less now - 3 * 86_400_000L) }
        }
        notifications.cleanup()
    }

    companion object {
        const val SILENT_MS = 30 * 60_000L
    }
}
