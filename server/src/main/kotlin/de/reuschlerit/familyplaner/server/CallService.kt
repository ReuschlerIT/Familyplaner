package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Vermittlung der App-Anrufe (nur im Arbeitsspeicher, nichts wird gespeichert außer der Benachrichtigung).
 * Anrufer: [start] → Angebot per [signal] → wartet mit [waitEvents] auf „answer“/„decline“.
 * Angerufener: bekommt eine CALL-Benachrichtigung (Push), holt mit [info] das Angebot und schickt „answer“.
 */
class CallService(
    private val family: FamilyService,
    private val notifications: NotificationService,
    private val clock: AppClock,
    private val turnSecret: String?,
    private val turnUrls: List<String>,
    private val stunUrls: List<String>,
) {
    private class Call(val id: String, val familyId: String, val from: String, val to: String, val createdAt: Long) {
        @Volatile var state = "RINGING"
        @Volatile var reason: String? = null
        @Volatile var offer: String? = null
        @Volatile var answer: String? = null
        @Volatile var endedAt = 0L
        @Volatile var notified = false
        val events = mutableListOf<CallEvent>()
        val version = MutableStateFlow(0)
    }

    private val calls = ConcurrentHashMap<String, Call>()

    fun iceServersFor(memberId: String): List<IceServerDto> {
        val list = mutableListOf<IceServerDto>()
        if (stunUrls.isNotEmpty()) list += IceServerDto(stunUrls)
        if (turnSecret != null && turnUrls.isNotEmpty()) {
            // coturn „use-auth-secret“: Benutzername = Ablaufzeit:Mitglied, Passwort = Base64(HMAC-SHA1(secret, Benutzername))
            val user = "${clock.now() / 1000 + 12 * 3600}:$memberId"
            val mac = Mac.getInstance("HmacSHA1").apply { init(SecretKeySpec(turnSecret.toByteArray(), "HmacSHA1")) }
            list += IceServerDto(turnUrls, user, java.util.Base64.getEncoder().encodeToString(mac.doFinal(user.toByteArray())))
        }
        return list
    }

    fun start(caller: Caller, to: String): CallStart {
        cleanup()
        if (to == caller.memberId) throw badRequest("self", "Du kannst dich nicht selbst anrufen.")
        // Ein Infoscreen (0.8.7) hat das Modul „Anrufe“ zum Lesen; er darf damit anrufen.
        if (caller.role != Role.DEVICE && !caller.isParent && family.permissionsOf(caller.memberId, caller.role)[Module.CALLS] == PermissionLevel.NONE)
            throw forbidden("Anrufen ist für dich noch nicht freigegeben. Frag Mama oder Papa.")
        family.activeMembers(caller.familyId).firstOrNull { it.first == to } ?: throw notFound("Dieses Familienmitglied gibt es nicht.")
        val busy = calls.values.any { it.state != "ENDED" && (it.from == to || it.to == to) }
        val call = Call(UUID.randomUUID().toString(), caller.familyId, caller.memberId, to, clock.now())
        calls[call.id] = call
        if (busy) end(call, "busy")
        return CallStart(call.id, iceServersFor(caller.memberId))
    }

    fun info(caller: Caller, id: String): CallInfo {
        val c = own(caller, id)
        expire(c)
        return CallInfo(c.id, c.from, c.to, c.state, c.createdAt, c.offer, c.answer, iceServersFor(caller.memberId), c.reason)
    }

    fun signal(caller: Caller, id: String, s: CallSignal) {
        val c = own(caller, id)
        expire(c)
        if ((s.sdp?.length ?: 0) > Calls.MAX_SDP) throw badRequest("too_large", "Verbindungsdaten zu groß.")
        val isCaller = caller.memberId == c.from
        when (s.type) {
            "offer" -> {
                if (!isCaller || c.state != "RINGING") throw badRequest("state", "Anruf läuft nicht mehr.")
                c.offer = s.sdp ?: throw badRequest("sdp", "Angebot fehlt.")
                if (!c.notified && !isDevice(c.familyId, c.to)) {
                    c.notified = true
                    val name = family.memberNames(c.familyId)[c.from] ?: "Jemand"
                    notifications.emit(c.familyId, listOf(recipient(c, c.to)), NotificationKind.CALL, "📞 $name ruft an",
                        "App-Anruf – zum Annehmen tippen", "familyplaner://open/call/${c.id}", actorId = c.from)
                }
            }
            "answer" -> {
                if (isCaller || c.state != "RINGING") throw badRequest("state", "Anruf läuft nicht mehr.")
                c.answer = s.sdp ?: throw badRequest("sdp", "Antwort fehlt.")
                c.state = "ACTIVE"
            }
            "decline" -> end(c, if (isCaller) "cancelled" else "declined")
            "hangup" -> end(c, if (c.state == "RINGING") (if (isCaller) "cancelled" else "declined") else "hangup")
            else -> throw badRequest("type", "Unbekannte Nachricht.")
        }
        push(c, s.type, if (s.type == "offer" || s.type == "answer") s.sdp else null)
    }

    /** Wartet bis zu [timeoutMs] auf neue Ereignisse nach [after]. */
    suspend fun waitEvents(caller: Caller, id: String, after: Int, timeoutMs: Long = 20_000): CallEvents {
        val c = own(caller, id)
        expire(c)
        fun current() = synchronized(c.events) { c.events.filter { it.seq > after } }
        if (current().isEmpty() && c.state != "ENDED") {
            withTimeoutOrNull(timeoutMs) { c.version.first { v -> v > after || c.state == "ENDED" || clock.now() - c.createdAt > Calls.RING_TIMEOUT_MS && c.state == "RINGING" } }
            expire(c)
        }
        return CallEvents(c.state, current(), c.reason)
    }

    private fun own(caller: Caller, id: String): Call {
        val c = calls[id] ?: throw notFound("Anruf beendet.")
        if (c.familyId != caller.familyId || (caller.memberId != c.from && caller.memberId != c.to)) throw notFound("Anruf beendet.")
        return c
    }

    private fun recipient(c: Call, memberId: String) =
        family.activeMembers(c.familyId).first { it.first == memberId }.let { NotificationService.Recipient(it.first, it.second) }

    /** Der angerufene Partner ist ein Infoscreen? Dann klingelt es bei ihm nicht (kein Mikrofon). */
    private fun isDevice(familyId: String, memberId: String) = family.activeMembers(familyId).firstOrNull { it.first == memberId }?.second == Role.DEVICE

    private fun push(c: Call, type: String, sdp: String?) {
        synchronized(c.events) { c.events += CallEvent(c.events.size + 1, type, sdp, clock.now()); c.version.value = c.events.size }
    }

    private fun end(c: Call, reason: String) {
        if (c.state == "ENDED") return
        val wasRinging = c.state == "RINGING"
        c.state = "ENDED"; c.reason = reason; c.endedAt = clock.now()
        push(c, "ended", null)
        if (wasRinging && c.notified && (reason == "missed" || reason == "cancelled") && !isDevice(c.familyId, c.to)) {
            val name = family.memberNames(c.familyId)[c.from] ?: "Jemand"
            runCatching {
                notifications.emit(c.familyId, listOf(recipient(c, c.to)), NotificationKind.MISSED_CALL, "Verpasster Anruf",
                    "$name hat dich über die App angerufen.", "familyplaner://open/chat", actorId = c.from)
            }
        }
    }

    private fun expire(c: Call) {
        if (c.state == "RINGING" && clock.now() - c.createdAt > Calls.RING_TIMEOUT_MS) end(c, "missed")
    }

    private fun cleanup() {
        val now = clock.now()
        calls.values.forEach { expire(it) }
        calls.entries.removeIf { it.value.state == "ENDED" && now - it.value.endedAt > 10 * 60_000L }
        // Aktive Gespräche nach 6 Stunden aufräumen
        calls.values.filter { it.state == "ACTIVE" && now - it.createdAt > 6 * 3600_000L }.forEach { end(it, "hangup") }
    }
}
