package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import io.ktor.http.HttpStatusCode
import org.slf4j.LoggerFactory
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Kindergeräte (0.13.0): Benachrichtigungen bei Anfragen, Freigaben anwenden, Eltern-PIN prüfen (mit Sperre nach
 * Fehlversuchen) und Live-Ansicht (Bildschirm/Kamera) als Bild-Relay – Bilder liegen nur im Arbeitsspeicher.
 */
class GuardService(
    private val family: FamilyService,
    private val sync: SyncService,
    private val notifications: NotificationService,
    private val clock: AppClock,
) {
    private val log = LoggerFactory.getLogger("Guard")

    private fun zone(familyId: String): ZoneId = runCatching { ZoneId.of(family.familyTimezone(familyId)) }.getOrDefault(ZoneId.of("Europe/Berlin"))
    private fun name(familyId: String, memberId: String) = family.memberNames(familyId)[memberId] ?: "Kind"

    private fun parents(familyId: String) = notifications.parentsOf(familyId)
    private fun child(familyId: String, memberId: String) = family.activeMembers(familyId).filter { it.first == memberId }.map { NotificationService.Recipient(it.first, it.second) }

    fun onChange(caller: Caller, type: String, id: String, old: String?, new: String?, deleted: Boolean) {
        if (deleted || new == null) return
        runCatching {
            when (type) {
                RecordTypes.GUARD_REQUEST -> requestChanged(caller, old?.let { FamilyJson.decodeFromString(GuardRequestData.serializer(), it) },
                    FamilyJson.decodeFromString(GuardRequestData.serializer(), new))
                RecordTypes.GUARD_STATUS -> statusChanged(caller, old?.let { FamilyJson.decodeFromString(DeviceStatusData.serializer(), it) },
                    FamilyJson.decodeFromString(DeviceStatusData.serializer(), new))
            }
        }.onFailure { log.warn("Kindergeräte", it) }
    }

    private fun requestChanged(caller: Caller, old: GuardRequestData?, req: GuardRequestData) {
        val f = caller.familyId
        if (old == null) {
            val who = name(f, req.memberId)
            val what = when (req.kind) {
                GuardRequestKind.MORE_TIME -> "bittet um ${Guard.minutesText(req.minutes)} mehr Zeit"
                GuardRequestKind.UNLOCK -> "bittet ums Entsperren (${Guard.minutesText(req.minutes)})"
                GuardRequestKind.APP -> "möchte „${req.appLabel ?: req.pkg ?: "eine App"}“ nutzen"
            }
            notifications.emit(f, parents(f), NotificationKind.GUARD_REQUEST, "🔓 $who $what", req.message ?: "Antippen zum Freigeben oder Ablehnen.",
                "familyplaner://open/guard/${req.memberId}", actorId = caller.memberId, groupKey = "guard:${req.memberId}")
            return
        }
        if (old.status != GuardRequestStatus.PENDING || req.status == GuardRequestStatus.PENDING) return
        val approved = req.status == GuardRequestStatus.APPROVED
        if (approved) {
            // Freigabe direkt in die Regeln übernehmen (das Kindgerät bekommt sie beim nächsten Abgleich)
            val today = Instant.ofEpochMilli(clock.now()).atZone(zone(f)).toLocalDate()
            // Anfrage von einem Gerät mit eigenen Regeln: Freigabe nur dort
            val deviceRulesId = req.deviceId?.let { DeviceRulesData.idFor(req.memberId, it) }
            val deviceRules = deviceRulesId?.let { sync.record(f, it, DeviceRulesData.serializer()) }
            val rulesId = if (deviceRules != null) deviceRulesId else DeviceRulesData.idFor(req.memberId)
            val rules = deviceRules ?: sync.record(f, rulesId, DeviceRulesData.serializer()) ?: DeviceRulesData(req.memberId)
            val updated = Guard.applyRequest(rules, req, req.approvedMinutes ?: req.minutes, caller.memberId, today, clock.now())
            sync.systemUpsert(f, RecordTypes.GUARD_RULES, rulesId, caller.memberId, FamilyJson.encodeToString(DeviceRulesData.serializer(), updated))
        }
        val by = name(f, caller.memberId)
        val minutes = req.approvedMinutes ?: req.minutes
        val title = if (approved) "✅ $by hat es erlaubt" else "❌ $by hat es abgelehnt"
        val text = listOfNotNull(
            if (approved) when {
                req.kind == GuardRequestKind.APP && minutes == 0 -> "„${req.appLabel ?: "App"}“ ist jetzt dauerhaft erlaubt."
                else -> "${Guard.minutesText(minutes)} freigegeben."
            } else null,
            req.answer,
        ).joinToString(" ").ifEmpty { "Antwort auf deine Anfrage." }
        notifications.emit(f, child(f, req.memberId), NotificationKind.GUARD_ANSWER, title, text, "familyplaner://open/guard", actorId = caller.memberId)
    }

    /** Schutz auf dem Kindgerät ausgeschaltet → Eltern warnen. */
    private fun statusChanged(caller: Caller, old: DeviceStatusData?, st: DeviceStatusData) {
        val before = old?.protection ?: return
        val after = st.protection
        val lost = buildList {
            if (before.accessibility && !after.accessibility) add("Bedienungshilfe")
            if (before.usageAccess && !after.usageAccess) add("Nutzungszugriff")
            if (before.deviceAdmin && !after.deviceAdmin) add("Geräteadministrator")
        }
        if (lost.isEmpty()) return
        val f = caller.familyId
        notifications.emit(f, parents(f), NotificationKind.GUARD_ALERT, "⚠️ Kinderschutz bei ${name(f, st.memberId)} eingeschränkt",
            "Ausgeschaltet: ${lost.joinToString()}. Sperren und Bildschirmzeit wirken so nicht mehr zuverlässig.",
            "familyplaner://open/guard/${st.memberId}", actorId = caller.memberId)
    }

    // ---------------- Eltern-PIN am Kindgerät ----------------

    private data class Fails(var count: Int = 0, var lockedUntil: Long = 0)
    private val fails = ConcurrentHashMap<String, Fails>()

    fun unlock(caller: Caller, req: GuardUnlockRequest): GuardUnlockResult {
        val f = caller.familyId
        val now = clock.now()
        val key = caller.memberId
        val st = fails.getOrPut(key) { Fails() }
        synchronized(st) {
            if (st.lockedUntil > now) {
                val secs = ((st.lockedUntil - now) / 1000).toInt() + 1
                return GuardUnlockResult(false, message = "Zu viele falsche Versuche. Bitte in ${(secs + 59) / 60} Min. erneut versuchen.", retryAfterSeconds = secs)
            }
        }
        val settings = sync.record(f, GuardSettingsData.ID, GuardSettingsData.serializer())
        if (settings?.pinSet != true) return GuardUnlockResult(false, message = "Es ist noch keine Eltern-PIN festgelegt.")
        if (!Guard.checkPin(req.pin, settings)) {
            val n = synchronized(st) {
                st.count++
                // 5 Fehlversuche: 15 Min. Pause, ab 10: 1 Std.
                if (st.count % 5 == 0) st.lockedUntil = now + (if (st.count >= 10) 60 else 15) * 60_000L
                st.count
            }
            if (n == 5 || n == 10) notifications.emit(f, parents(f), NotificationKind.GUARD_ALERT, "⚠️ Falsche Eltern-PIN",
                "Auf dem Handy von ${name(f, caller.memberId)} wurde $n-mal eine falsche Eltern-PIN eingegeben.", "familyplaner://open/guard/${caller.memberId}",
                actorId = caller.memberId)
            return GuardUnlockResult(false, message = "Falsche PIN.")
        }
        fails.remove(key)
        val today = Instant.ofEpochMilli(now).atZone(zone(f)).toLocalDate()
        // Gerät mit eigenen Regeln: PIN-Freigabe nur für dieses Gerät
        val deviceRulesId = DeviceRulesData.idFor(caller.memberId, caller.deviceId)
        val deviceRules = sync.record(f, deviceRulesId, DeviceRulesData.serializer())
        val rulesId = if (deviceRules != null) deviceRulesId else DeviceRulesData.idFor(caller.memberId)
        val rules = deviceRules ?: sync.record(f, rulesId, DeviceRulesData.serializer()) ?: return GuardUnlockResult(true, message = "Keine Regeln – alles erlaubt.")
        val minutes = (req.minutes ?: settings.pinUnlockMinutes).coerceIn(1, 240)
        val pkg = req.pkg?.takeIf { it.matches(Regex("[A-Za-z0-9_.]{1,200}")) }
        val updated = Guard.pinUnlock(rules, pkg, minutes, today, now)
        val owner = sync.recordOwner(f, rulesId) ?: caller.memberId
        sync.systemUpsert(f, RecordTypes.GUARD_RULES, rulesId, owner, FamilyJson.encodeToString(DeviceRulesData.serializer(), updated))
        if (rules.screenLocked) {
            notifications.emit(f, parents(f), NotificationKind.GUARD_REQUEST, "🔑 Bildschirmsperre mit Eltern-PIN aufgehoben",
                "Handy von ${name(f, caller.memberId)} ist wieder entsperrt.", "familyplaner://open/guard/${caller.memberId}", actorId = caller.memberId)
            return GuardUnlockResult(true, message = "Entsperrt ✓")
        }
        notifications.emit(f, parents(f), NotificationKind.GUARD_REQUEST, "🔑 Mit Eltern-PIN freigegeben",
            "Handy von ${name(f, caller.memberId)}: ${Guard.minutesText(minutes)} ${when (pkg) { null -> "alles"; Guard.KEY_POWER -> "Ausschalten"; Guard.KEY_VOLUME -> "Lautstärke"; else -> "eine App" }} frei.",
            "familyplaner://open/guard/${caller.memberId}", actorId = caller.memberId)
        return GuardUnlockResult(true, until = now + minutes * 60_000L)
    }

    // ---------------- Live-Ansicht ----------------

    private class Session(
        val id: String, val familyId: String, val memberId: String, val parentId: String, val source: LiveSource, val startedAt: Long,
        @Volatile var state: LiveState = LiveState.WAITING, @Volatile var message: String? = null,
        @Volatile var frame: ByteArray? = null, @Volatile var frameSeq: Long = 0, @Volatile var lastPoll: Long = startedAt,
    )
    private val sessions = ConcurrentHashMap<String, Session>()

    private fun Session.info() = LiveInfo(id, memberId, source, state, message, frameSeq, startedAt)

    private fun expire(now: Long) {
        sessions.values.forEach { s ->
            if (s.state in setOf(LiveState.WAITING, LiveState.ACTIVE) && (now - s.startedAt > Guard.LIVE_MAX_MS || now - s.lastPoll > Guard.LIVE_IDLE_MS)) {
                s.state = LiveState.ENDED; s.message = s.message ?: "Zeit abgelaufen."; s.frame = null
            }
        }
        sessions.entries.removeIf { now - it.value.startedAt > Guard.LIVE_MAX_MS + 10 * 60_000L }
    }

    fun startLive(caller: Caller, req: LiveStartRequest): LiveInfo {
        if (!caller.isParent) throw forbidden("Nur Eltern.")
        val members = family.activeMembers(caller.familyId)
        if (members.none { it.first == req.memberId && it.second == Role.CHILD }) throw badRequest("not_child", "Nur für Kindgeräte.")
        val now = clock.now()
        expire(now)
        // Pro Kind nur eine Live-Ansicht
        sessions.values.filter { it.familyId == caller.familyId && it.memberId == req.memberId && it.state in setOf(LiveState.WAITING, LiveState.ACTIVE) }
            .forEach { it.state = LiveState.ENDED; it.frame = null }
        val s = Session(UUID.randomUUID().toString(), caller.familyId, req.memberId, caller.memberId, req.source, now)
        sessions[s.id] = s
        val kind = when (req.source) {
            LiveSource.SCREEN -> GuardCommandKind.LIVE_SCREEN
            LiveSource.CAMERA_BACK -> GuardCommandKind.LIVE_CAMERA_BACK
            LiveSource.CAMERA_FRONT -> GuardCommandKind.LIVE_CAMERA_FRONT
        }
        val cmd = GuardCommandData(req.memberId, kind, sessionId = s.id, createdBy = caller.memberId, createdAt = now)
        sync.systemUpsert(caller.familyId, RecordTypes.GUARD_COMMAND, UUID.randomUUID().toString(), caller.memberId,
            FamilyJson.encodeToString(GuardCommandData.serializer(), cmd))
        return s.info()
    }

    private fun session(caller: Caller, id: String): Session {
        val s = sessions[id] ?: throw notFound()
        if (s.familyId != caller.familyId) throw notFound()
        if (caller.memberId != s.memberId && caller.memberId != s.parentId) throw forbidden()
        return s
    }

    fun info(caller: Caller, id: String): LiveInfo {
        expire(clock.now())
        val s = session(caller, id)
        if (caller.memberId == s.parentId) s.lastPoll = clock.now()
        return s.info()
    }

    fun setState(caller: Caller, id: String, u: LiveStateUpdate): LiveInfo {
        val s = session(caller, id)
        val child = caller.memberId == s.memberId
        when (u.state) {
            LiveState.ACTIVE -> { if (!child) throw forbidden(); if (s.state == LiveState.WAITING) s.state = LiveState.ACTIVE }
            LiveState.DECLINED -> { if (!child) throw forbidden(); s.state = LiveState.DECLINED; s.message = u.message?.take(120) ?: "Abgelehnt." }
            LiveState.ENDED -> { s.state = LiveState.ENDED; s.message = u.message?.take(120) ?: (if (child) "Am Kindgerät beendet." else "Beendet."); s.frame = null }
            LiveState.WAITING -> throw badRequest("bad_state", "Ungültig.")
        }
        return s.info()
    }

    fun putFrame(caller: Caller, id: String, bytes: ByteArray): LiveInfo {
        expire(clock.now())
        val s = session(caller, id)
        if (caller.memberId != s.memberId) throw forbidden()
        if (bytes.size > Guard.MAX_FRAME_BYTES) throw ApiException(HttpStatusCode.PayloadTooLarge, "too_large", "Bild zu groß.")
        if (s.state != LiveState.ACTIVE) return s.info()
        s.frame = bytes
        s.frameSeq++
        return s.info()
    }

    fun frame(caller: Caller, id: String): ByteArray? {
        val s = session(caller, id)
        if (caller.memberId != s.parentId) throw forbidden()
        s.lastPoll = clock.now()
        return s.frame
    }
}
