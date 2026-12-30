package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.*
import io.ktor.client.request.*
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.testApplication
import io.ktor.websocket.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import java.nio.ByteBuffer
import kotlin.test.*

/** Babyfon: Vermittlung zwischen Babygerät und mehreren Elterngeräten, Zugriff nur für Eltern derselben Familie. */
class BabyfonServerTest {
    private val base = ApiInfo.BASE_PATH

    private suspend fun DefaultClientWebSocketSession.text() = withTimeout(5_000) { (incoming.receive() as Frame.Text).readText() }
    private suspend fun DefaultClientWebSocketSession.bytes() = withTimeout(5_000) { (incoming.receive() as Frame.Binary).readBytes() }

    @Test
    fun relay() {
        val services = Services(ServerConfig.forTest())
        try {
            testApplication {
                application { familyplanerModule(services) }
                val client = createClient { install(ContentNegotiation) { json(FamilyJson) }; install(WebSockets) }
                val code = services.family.createSetupCode()!!
                val papa = client.post("$base/setup") { contentType(ContentType.Application.Json); setBody(SetupRequest(code, "F", "Papa", "p@x.de", "geheim-passwort-123", "x")) }.body<TokenResponse>()
                client.patch("$base/family") { contentType(ContentType.Application.Json); bearerAuth(papa.accessToken); setBody(UpdateFamilyRequest(requireApproval = false)) }
                val inv = client.post("$base/invites") { contentType(ContentType.Application.Json); bearerAuth(papa.accessToken); setBody(InviteCreateRequest(Role.CHILD, 60)) }.body<InviteDto>()
                val kid = client.post("$base/auth/join") { contentType(ContentType.Application.Json); setBody(JoinRequest(inv.code!!, "Lena", "#B45309", "x")) }.body<JoinResponse>().tokens!!

                val p = BabyPairing.create("Kinderzimmer")
                suspend fun HttpClient.open(token: String, room: String, role: String) = webSocketSession("$base/ws/babyfon?token=$token&room=$room&as=$role")

                // Kinder, falsche Räume und fehlende Anmeldung werden abgewiesen
                for ((t, r) in listOf(kid.accessToken to p.room, papa.accessToken to "kurz", "x" to p.room)) {
                    val s = client.open(t, r, "parent")
                    assertEquals(CloseReason.Codes.VIOLATED_POLICY.code, withTimeout(5_000) { s.closeReason.await() }?.code)
                }

                // 0.32.1: Zugang für ein Babygerät ohne Anmeldung: nur Eltern stellen ihn aus, er gilt nur für diesen Raum und nur als Babygerät
                suspend fun ask(token: String, room: String) = client.post("$base/babyfon/ticket") { contentType(ContentType.Application.Json); bearerAuth(token); setBody(BabyTicketRequest(room)) }
                assertEquals(403, ask(kid.accessToken, p.room).status.value)
                assertEquals(400, ask(papa.accessToken, "kurz").status.value)
                val ticket = ask(papa.accessToken, p.room).body<BabyTicket>().ticket
                assertEquals(401, client.get("$base/me") { bearerAuth(ticket) }.status.value)
                suspend fun withTicket(room: String, role: String) = client.webSocketSession("$base/ws/babyfon?ticket=$ticket&room=$room&as=$role")
                val refused = listOf(withTicket(BabyPairing.create("x").room, "baby"), withTicket(p.room, "parent"), client.open(ticket, p.room, "baby"))
                refused.forEach { s -> assertEquals(CloseReason.Codes.VIOLATED_POLICY.code, withTimeout(5_000) { s.closeReason.await() }?.code) }
                val guest = withTicket(p.room, "baby")
                val first = client.open(papa.accessToken, p.room, "parent")
                assertEquals("on", first.text())
                assertTrue(guest.text().startsWith("join "))
                first.close(); assertTrue(guest.text().startsWith("leave ")); guest.close()
                withTimeout(5_000) { while (services.baby.roomCount > 0) delay(20) }

                val mama = client.open(papa.accessToken, p.room, "parent")
                val baby = client.open(papa.accessToken, p.room, "baby")
                assertEquals("on", mama.text())
                val id1 = baby.text().removePrefix("join ").toInt()
                val second = client.open(papa.accessToken, p.room, "parent")
                assertEquals("on", second.text())
                val id2 = baby.text().removePrefix("join ").toInt()
                assertNotEquals(id1, id2)

                // Echter Verbindungsaufbau mit Verschlüsselung über den Server
                val cp = BabyCrypto(p.key, false); val cb = BabyCrypto(p.key, true)
                fun to(id: Int, b: ByteArray) = ByteBuffer.allocate(4 + b.size).putInt(id).put(b).array()
                mama.send(cp.hello)
                val h = baby.bytes()
                assertEquals(id1, ByteBuffer.wrap(h).int)
                assertTrue(cb.start(h.copyOfRange(4, h.size)))
                baby.send(to(id1, cb.hello))
                assertTrue(cp.start(mama.bytes()))
                baby.send(to(id1, cb.seal(Babyfon.T_LEVEL, byteArrayOf(42))))
                assertEquals(42, cp.open(mama.bytes())!!.second[0].toInt())
                // Pakete für ein Elterngerät erreichen nur dieses
                baby.send(to(id2, byteArrayOf(7)))
                assertContentEquals(byteArrayOf(7), second.bytes())

                // Ein Elterngerät geht, das Babygerät verbindet sich neu
                second.close()
                assertEquals("leave $id2", baby.text())
                val again = client.open(papa.accessToken, p.room, "baby")
                assertEquals("off", mama.text()); assertEquals("on", mama.text())
                assertEquals("join $id1", again.text())
                again.close()
                assertEquals("off", mama.text())
                mama.close()
                // Abgemeldetes Elterngerät: sein Zugang fürs Babygerät ist damit auch ungültig
                client.delete("$base/devices/${papa.deviceId}") { bearerAuth(papa.accessToken) }
                assertEquals(CloseReason.Codes.VIOLATED_POLICY.code, withTimeout(5_000) { withTicket(p.room, "baby").closeReason.await() }?.code)
                withTimeout(5_000) { while (services.baby.roomCount > 0) delay(20) }
            }
        } finally { services.close() }
    }
}
