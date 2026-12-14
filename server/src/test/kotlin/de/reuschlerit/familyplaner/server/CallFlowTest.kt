package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.*
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.testApplication
import kotlin.test.*

/** App-Anrufe: Vermittlung von Angebot/Antwort, Ablehnen, verpasster Anruf, TURN-Zugangsdaten. */
class CallFlowTest {
    private val base = ApiInfo.BASE_PATH

    private suspend fun HttpClient.postJson(path: String, body: Any, token: String): HttpResponse = post(path) {
        contentType(ContentType.Application.Json); bearerAuth(token); setBody(body)
    }

    @Test
    fun callFlow() {
        val cfg = ServerConfig.forTest().copy(turnSecret = "0123456789abcdef0123", turnUrls = listOf("turn:example.org:3478"), stunUrls = listOf("stun:example.org:3478"))
        val services = Services(cfg)
        try {
            testApplication {
                application { familyplanerModule(services) }
                val client = createClient { install(ContentNegotiation) { json(FamilyJson) } }
                val code = services.family.createSetupCode()!!
                val papa = client.post("$base/setup") { contentType(ContentType.Application.Json); setBody(SetupRequest(code, "F", "Papa", "p@x.de", "geheim-passwort-123", "x")) }.body<TokenResponse>()
                client.patch("$base/family") { contentType(ContentType.Application.Json); bearerAuth(papa.accessToken); setBody(UpdateFamilyRequest(requireApproval = false)) }
                val inv = client.postJson("$base/invites", InviteCreateRequest(Role.CHILD, 60), papa.accessToken).body<InviteDto>()
                val lena = client.post("$base/auth/join") { contentType(ContentType.Application.Json); setBody(JoinRequest(inv.code!!, "Lena", "#B45309", "x")) }.body<JoinResponse>().tokens!!

                // Anrufen ist für Kinder erst nach Freigabe erlaubt (0.8.0)
                val perms = client.get("$base/members/${lena.memberId}/permissions") { bearerAuth(papa.accessToken) }.body<PermissionsDto>()
                client.put("$base/members/${lena.memberId}/permissions") {
                    contentType(ContentType.Application.Json); bearerAuth(papa.accessToken)
                    setBody(PermissionsDto(lena.memberId, perms.levels + (Module.CALLS to PermissionLevel.WRITE)))
                }
                // Lena ruft Papa an
                val start = client.postJson("$base/calls", StartCallRequest(papa.memberId), lena.accessToken).body<CallStart>()
                assertEquals(2, start.iceServers.size)
                val turn = start.iceServers.first { it.urls.first().startsWith("turn") }
                assertTrue(turn.username!!.endsWith(":" + lena.memberId))
                assertEquals(HttpStatusCode.NoContent, client.postJson("$base/calls/${start.callId}/signal", CallSignal("offer", "v=0 offer"), lena.accessToken).status)

                // Papa bekommt eine CALL-Benachrichtigung und das Angebot
                val inbox = client.get("$base/notifications") { bearerAuth(papa.accessToken) }.body<NotificationList>()
                assertTrue(inbox.items.any { it.kind == NotificationKind.CALL && it.deepLink.endsWith(start.callId) })
                val info = client.get("$base/calls/${start.callId}") { bearerAuth(papa.accessToken) }.body<CallInfo>()
                assertEquals("v=0 offer", info.offer); assertEquals("RINGING", info.state)
                client.postJson("$base/calls/${start.callId}/signal", CallSignal("answer", "v=0 answer"), papa.accessToken)

                val ev = client.get("$base/calls/${start.callId}/events?after=1") { bearerAuth(lena.accessToken) }.body<CallEvents>()
                assertEquals("ACTIVE", ev.state)
                assertEquals("v=0 answer", ev.events.single { it.type == "answer" }.sdp)

                client.postJson("$base/calls/${start.callId}/signal", CallSignal("hangup"), papa.accessToken)
                val end = client.get("$base/calls/${start.callId}/events?after=2") { bearerAuth(lena.accessToken) }.body<CallEvents>()
                assertEquals("ENDED", end.state); assertEquals("hangup", end.reason)

                // Zweiter Anruf: Lena legt vor dem Annehmen auf → Papa hat einen verpassten Anruf
                val s2 = client.postJson("$base/calls", StartCallRequest(papa.memberId), lena.accessToken).body<CallStart>()
                client.postJson("$base/calls/${s2.callId}/signal", CallSignal("offer", "o"), lena.accessToken)
                client.postJson("$base/calls/${s2.callId}/signal", CallSignal("hangup"), lena.accessToken)
                val inbox2 = client.get("$base/notifications") { bearerAuth(papa.accessToken) }.body<NotificationList>()
                assertTrue(inbox2.items.any { it.kind == NotificationKind.MISSED_CALL })

                // Fremde dürfen nichts sehen; sich selbst anrufen geht nicht
                assertEquals(HttpStatusCode.BadRequest, client.postJson("$base/calls", StartCallRequest(lena.memberId), lena.accessToken).status)
            }
        } finally {
            services.close()
        }
    }
}
