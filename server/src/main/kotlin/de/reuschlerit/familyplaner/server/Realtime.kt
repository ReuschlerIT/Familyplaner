package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.DrawLive
import de.reuschlerit.familyplaner.shared.FamilyJson
import de.reuschlerit.familyplaner.shared.RummyLive
import de.reuschlerit.familyplaner.shared.WsEvent
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.websocket.DefaultWebSocketSession
import io.ktor.websocket.Frame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap

/**
 * Offene WebSocket-Verbindungen pro Familie. Es werden nur Hinweise („es gibt Neues“) verschickt, keine Inhalte –
 * Ausnahmen sind der Zwischenstand beim Zahlen-Rommé (0.21.0) und das entstehende Bild bei Malen & Raten (0.25.0), nur an die Mitspielenden.
 */
class WsHub {
    private class Conn(val deviceId: String, val memberId: String, /** Wer hier spielt (auch am Spiele-Tablet gesetzt). */ val player: String, val session: DefaultWebSocketSession)

    private val byFamily = ConcurrentHashMap<String, MutableSet<Conn>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun register(familyId: String, deviceId: String, memberId: String, session: DefaultWebSocketSession, player: String = memberId): () -> Unit {
        val conn = Conn(deviceId, memberId, player, session)
        byFamily.computeIfAbsent(familyId) { ConcurrentHashMap.newKeySet() }.add(conn)
        return { byFamily[familyId]?.remove(conn) }
    }

    fun connectedDevices(familyId: String): Set<String> = byFamily[familyId]?.map { it.deviceId }?.toSet() ?: emptySet()

    /** „Neue Benachrichtigung“ an verbundene Geräte dieser Mitglieder. Liefert die erreichten Geräte. */
    fun notifyMembers(familyId: String, memberIds: Set<String>): Set<String> {
        val text = FamilyJson.encodeToString(WsEvent.serializer(), WsEvent("notify", 0))
        val targets = byFamily[familyId]?.filter { it.memberId in memberIds } ?: return emptySet()
        targets.forEach { conn -> scope.launch { runCatching { conn.session.send(Frame.Text(text)) } } }
        return targets.map { it.deviceId }.toSet()
    }

    /** 0.21.0: Zwischenstand beim Auslegen an die anderen Mitspielenden. */
    fun sendRummy(familyId: String, players: List<String>, live: RummyLive, exceptDevice: String) = sendToPlayers(familyId, players, WsEvent("rummy", rummy = live), exceptDevice)

    fun sendDraw(familyId: String, players: List<String>, live: DrawLive, exceptDevice: String) = sendToPlayers(familyId, players, WsEvent("draw", draw = live), exceptDevice)

    private fun sendToPlayers(familyId: String, players: List<String>, event: WsEvent, exceptDevice: String) {
        val text = FamilyJson.encodeToString(WsEvent.serializer(), event)
        byFamily[familyId]?.filter { it.player in players && it.deviceId != exceptDevice }?.forEach { conn ->
            scope.launch { runCatching { conn.session.send(Frame.Text(text)) } }
        }
    }

    fun notifyChanged(familyId: String, seq: Long, exceptDevice: String?) {
        val text = FamilyJson.encodeToString(WsEvent.serializer(), WsEvent("changed", seq))
        byFamily[familyId]?.filter { it.deviceId != exceptDevice }?.forEach { conn ->
            scope.launch { runCatching { conn.session.send(Frame.Text(text)) } }
        }
    }
}

/**
 * Weckt Geräte über UnifiedPush (z. B. die ntfy-App) auf, wenn die App geschlossen ist.
 * Die Nachricht enthält absichtlich keinen Inhalt – das Gerät holt sich die Daten selbst (gefiltert) ab.
 */
class PushSender(private val rewrite: Pair<String, String>? = null) {
    private val log = LoggerFactory.getLogger("Push")
    private val client = HttpClient(CIO) {
        install(HttpTimeout) { requestTimeoutMillis = 10_000 }
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun wake(endpoints: Collection<String>, seq: Long, type: String = "changed") {
        val body = FamilyJson.encodeToString(WsEvent.serializer(), WsEvent(type, seq))
        endpoints.distinct().map { u -> rewrite?.takeIf { u.startsWith(it.first) }?.let { it.second + u.removePrefix(it.first) } ?: u }.forEach { url ->
            scope.launch {
                runCatching {
                    client.post(url) {
                        contentType(ContentType.Application.Json)
                        setBody(body)
                    }
                }.onFailure { log.debug("Push an {} fehlgeschlagen: {}", url.substringBefore('?'), it.message) }
            }
        }
    }
}
