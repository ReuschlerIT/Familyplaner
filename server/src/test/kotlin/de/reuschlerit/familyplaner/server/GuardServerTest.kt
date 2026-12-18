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
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.KSerializer
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import kotlin.test.*

/** Version 0.13.0: Kindergeräte – Rechte, Anfragen, Eltern-PIN, Befehle, Live-Ansicht. */
class GuardServerTest {
    private val base = ApiInfo.BASE_PATH
    private val berlin = ZoneId.of("Europe/Berlin")

    private class Ctx(val services: Services, val client: HttpClient, val parent: TokenResponse, val lena: TokenResponse, val max: TokenResponse)

    private fun withFamily(block: suspend ApplicationTestBuilder.(Ctx) -> Unit) {
        val services = Services(ServerConfig.forTest())
        try {
            testApplication {
                application { familyplanerModule(services) }
                val client = createClient { install(ContentNegotiation) { json(FamilyJson) } }
                val code = services.family.createSetupCode()!!
                val parent = client.postJson("$base/setup", SetupRequest(code, "F", "Papa", "p@x.de", "geheim-passwort-123", "x")).body<TokenResponse>()
                client.patch("$base/family") { contentType(ContentType.Application.Json); bearerAuth(parent.accessToken); setBody(UpdateFamilyRequest(requireApproval = false)) }
                suspend fun join(name: String): TokenResponse {
                    val inv = client.postJson("$base/invites", InviteCreateRequest(Role.CHILD, 60), parent.accessToken).body<InviteDto>()
                    return client.postJson("$base/auth/join", JoinRequest(inv.code!!, name, "#B45309", "x")).body<JoinResponse>().tokens!!
                }
                block(Ctx(services, client, parent, join("Lena"), join("Max")))
            }
        } finally {
            services.close()
        }
    }

    private suspend fun HttpClient.postJson(path: String, body: Any, token: String? = null): HttpResponse = post(path) {
        contentType(ContentType.Application.Json); token?.let { bearerAuth(it) }; setBody(body)
    }

    private suspend fun <T> Ctx.push(token: String, type: String, ser: KSerializer<T>, data: T, id: String = UUID.randomUUID().toString()): PushResult =
        client.postJson("$base/sync/push", PushRequest(listOf(PushChange(id, type, FamilyJson.encodeToJsonElement(ser, data)))), token)
            .body<PushResponse>().results.single()

    private suspend fun Ctx.pull(token: String): List<RecordDto> = client.get("$base/sync/pull?since=0&limit=1000") { bearerAuth(token) }.body<PullResponse>().records

    private suspend fun <T> Ctx.pulled(token: String, type: String, ser: KSerializer<T>): Map<String, T> =
        pull(token).filter { it.type == type && !it.deleted && it.data != null }.associate { it.id to FamilyJson.decodeFromJsonElement(ser, it.data!!) }

    private suspend fun Ctx.inbox(token: String): NotificationList = client.get("$base/notifications") { bearerAuth(token) }.body()

    private fun Ctx.setTime(t: ZonedDateTime) { services.clock.offsetMillis = t.toInstant().toEpochMilli() - System.currentTimeMillis() }

    private fun rulesId(c: Ctx) = DeviceRulesData.idFor(c.lena.memberId)

    @Test
    fun rulesRequestsAndPin() = withFamily { c ->
        // Eltern-PIN setzen: Hash bleibt auf dem Server, Kinder sehen die Einstellungen gar nicht
        assertFalse(c.push(c.parent.accessToken, RecordTypes.GUARD_SETTINGS, GuardSettingsData.serializer(), GuardSettingsData(pin = "12"), GuardSettingsData.ID).accepted)
        assertTrue(c.push(c.parent.accessToken, RecordTypes.GUARD_SETTINGS, GuardSettingsData.serializer(), GuardSettingsData(pin = "4711"), GuardSettingsData.ID).accepted)
        val seen = c.pulled(c.parent.accessToken, RecordTypes.GUARD_SETTINGS, GuardSettingsData.serializer()).values.single()
        assertTrue(seen.pinSet); assertNull(seen.pinHash); assertNull(seen.pin)
        assertTrue(c.pulled(c.lena.accessToken, RecordTypes.GUARD_SETTINGS, GuardSettingsData.serializer()).isEmpty())
        // Spätere Änderung ohne neue PIN behält die PIN
        assertTrue(c.push(c.parent.accessToken, RecordTypes.GUARD_SETTINGS, GuardSettingsData.serializer(), seen.copy(pinUnlockMinutes = 20), GuardSettingsData.ID).accepted)

        // Regeln: nur Eltern, nur für Kinder; Geschwister sehen sie nicht
        val rules = DeviceRulesData(c.lena.memberId, dailyMinutes = 60, locked = true, apps = listOf(AppRule("com.game", mode = AppMode.BLOCKED)))
        assertFalse(c.push(c.lena.accessToken, RecordTypes.GUARD_RULES, DeviceRulesData.serializer(), rules.copy(locked = false), rulesId(c)).accepted)
        assertFalse(c.push(c.parent.accessToken, RecordTypes.GUARD_RULES, DeviceRulesData.serializer(), DeviceRulesData(c.parent.memberId), DeviceRulesData.idFor(c.parent.memberId)).accepted)
        assertTrue(c.push(c.parent.accessToken, RecordTypes.GUARD_RULES, DeviceRulesData.serializer(), rules, rulesId(c)).accepted)
        assertTrue(c.pulled(c.lena.accessToken, RecordTypes.GUARD_RULES, DeviceRulesData.serializer())[rulesId(c)]!!.locked)
        assertNull(c.pulled(c.max.accessToken, RecordTypes.GUARD_RULES, DeviceRulesData.serializer())[rulesId(c)])

        // Anfrage: Eltern bekommen eine Benachrichtigung, Freigabe landet in den Regeln, Kind bekommt Antwort
        val reqId = UUID.randomUUID().toString()
        val req = GuardRequestData(c.lena.memberId, GuardRequestKind.UNLOCK, minutes = 30, message = "Hausaufgaben")
        assertFalse(c.push(c.max.accessToken, RecordTypes.GUARD_REQUEST, GuardRequestData.serializer(), req).accepted)
        assertTrue(c.push(c.lena.accessToken, RecordTypes.GUARD_REQUEST, GuardRequestData.serializer(), req.copy(status = GuardRequestStatus.APPROVED), reqId).accepted)
        assertEquals(GuardRequestStatus.PENDING, c.pulled(c.parent.accessToken, RecordTypes.GUARD_REQUEST, GuardRequestData.serializer())[reqId]!!.status)
        assertTrue(c.inbox(c.parent.accessToken).items.any { it.kind == NotificationKind.GUARD_REQUEST && "Lena" in it.title })
        assertFalse(c.push(c.lena.accessToken, RecordTypes.GUARD_REQUEST, GuardRequestData.serializer(), req.copy(status = GuardRequestStatus.APPROVED), reqId).accepted)
        assertTrue(c.push(c.parent.accessToken, RecordTypes.GUARD_REQUEST, GuardRequestData.serializer(), req.copy(status = GuardRequestStatus.APPROVED, approvedMinutes = 15), reqId).accepted)
        val after = c.pulled(c.lena.accessToken, RecordTypes.GUARD_RULES, DeviceRulesData.serializer())[rulesId(c)]!!
        assertTrue(after.grants.any { it.kind == GrantKind.UNLOCK_UNTIL })
        assertTrue(c.inbox(c.lena.accessToken).items.any { it.kind == NotificationKind.GUARD_ANSWER })
        assertFalse(c.push(c.parent.accessToken, RecordTypes.GUARD_REQUEST, GuardRequestData.serializer(), req.copy(status = GuardRequestStatus.DENIED), reqId).accepted)

        // Eltern-PIN am Kindgerät: falsch → nach 5 Versuchen Pause und Warnung, richtig → Freigabe
        suspend fun unlock(pin: String) = c.client.postJson("$base/guard/unlock", GuardUnlockRequest(pin, 10, "com.game"), c.lena.accessToken).body<GuardUnlockResult>()
        repeat(4) { assertFalse(unlock("0000").ok) }
        assertFalse(unlock("0000").ok)
        assertNotNull(unlock("4711").retryAfterSeconds)
        assertTrue(c.inbox(c.parent.accessToken).items.any { it.kind == NotificationKind.GUARD_ALERT })
        c.setTime(ZonedDateTime.now(berlin).plusMinutes(16))
        assertTrue(unlock("4711").ok)
        val pinned = c.pulled(c.lena.accessToken, RecordTypes.GUARD_RULES, DeviceRulesData.serializer())[rulesId(c)]!!
        assertTrue(pinned.grants.any { it.kind == GrantKind.APP_UNTIL && it.pkg == "com.game" && it.by == "PIN" })
    }

    @Test
    fun statusCommandsAndLive() = withFamily { c ->
        assertTrue(c.push(c.parent.accessToken, RecordTypes.GUARD_RULES, DeviceRulesData.serializer(), DeviceRulesData(c.lena.memberId), rulesId(c)).accepted)
        // Status meldet nur das Kind selbst; Schutz aus → Eltern gewarnt
        val stId = DeviceStatusData.idFor(c.lena.memberId)
        val st = DeviceStatusData(c.lena.memberId, usedMinutes = 42, protection = GuardProtection(accessibility = true, usageAccess = true))
        assertFalse(c.push(c.max.accessToken, RecordTypes.GUARD_STATUS, DeviceStatusData.serializer(), st, stId).accepted)
        assertTrue(c.push(c.lena.accessToken, RecordTypes.GUARD_STATUS, DeviceStatusData.serializer(), st, stId).accepted)
        assertEquals(42, c.pulled(c.parent.accessToken, RecordTypes.GUARD_STATUS, DeviceStatusData.serializer())[stId]!!.usedMinutes)
        assertTrue(c.push(c.lena.accessToken, RecordTypes.GUARD_STATUS, DeviceStatusData.serializer(), st.copy(protection = GuardProtection(usageAccess = true)), stId).accepted)
        assertTrue(c.inbox(c.parent.accessToken).items.any { it.kind == NotificationKind.GUARD_ALERT && "Bedienungshilfe" in it.text })

        // Befehle: nur Eltern; das Kind meldet nur das Ergebnis
        val cmdId = UUID.randomUUID().toString()
        val cmd = GuardCommandData(c.lena.memberId, GuardCommandKind.RINGER_SILENT)
        assertFalse(c.push(c.lena.accessToken, RecordTypes.GUARD_COMMAND, GuardCommandData.serializer(), cmd).accepted)
        assertFalse(c.push(c.parent.accessToken, RecordTypes.GUARD_COMMAND, GuardCommandData.serializer(), cmd.copy(kind = GuardCommandKind.LIVE_SCREEN)).accepted)
        assertTrue(c.push(c.parent.accessToken, RecordTypes.GUARD_COMMAND, GuardCommandData.serializer(), cmd, cmdId).accepted)
        assertNull(c.pulled(c.max.accessToken, RecordTypes.GUARD_COMMAND, GuardCommandData.serializer())[cmdId])
        assertTrue(c.push(c.lena.accessToken, RecordTypes.GUARD_COMMAND, GuardCommandData.serializer(), cmd.copy(kind = GuardCommandKind.RING, ok = true, result = "Lautlos"), cmdId).accepted)
        val done = c.pulled(c.parent.accessToken, RecordTypes.GUARD_COMMAND, GuardCommandData.serializer())[cmdId]!!
        assertEquals(GuardCommandKind.RINGER_SILENT, done.kind); assertEquals(true, done.ok); assertNotNull(done.doneAt)

        // Live-Ansicht: Kind muss zustimmen, Bilder nur an die anfragende Person
        assertEquals(HttpStatusCode.Forbidden, c.client.postJson("$base/guard/live", LiveStartRequest(c.max.memberId, LiveSource.SCREEN), c.lena.accessToken).status)
        val live = c.client.postJson("$base/guard/live", LiveStartRequest(c.lena.memberId, LiveSource.SCREEN), c.parent.accessToken).body<LiveInfo>()
        assertEquals(LiveState.WAITING, live.state)
        assertTrue(c.pulled(c.lena.accessToken, RecordTypes.GUARD_COMMAND, GuardCommandData.serializer()).values.any { it.sessionId == live.id && it.kind == GuardCommandKind.LIVE_SCREEN })
        suspend fun frame(token: String) = c.client.put("$base/guard/live/${live.id}/frame") { bearerAuth(token); setBody(byteArrayOf(1, 2, 3)) }
        frame(c.lena.accessToken) // vor der Zustimmung wird nichts gespeichert
        assertEquals(HttpStatusCode.NoContent, c.client.get("$base/guard/live/${live.id}/frame") { bearerAuth(c.parent.accessToken) }.status)
        assertEquals(LiveState.ACTIVE, c.client.postJson("$base/guard/live/${live.id}/state", LiveStateUpdate(LiveState.ACTIVE), c.lena.accessToken).body<LiveInfo>().state)
        assertEquals(HttpStatusCode.Forbidden, frame(c.max.accessToken).status)
        assertEquals(HttpStatusCode.OK, frame(c.lena.accessToken).status)
        assertContentEquals(byteArrayOf(1, 2, 3), c.client.get("$base/guard/live/${live.id}/frame") { bearerAuth(c.parent.accessToken) }.body<ByteArray>())
        assertEquals(HttpStatusCode.Forbidden, c.client.get("$base/guard/live/${live.id}/frame") { bearerAuth(c.lena.accessToken) }.status)
        assertEquals(LiveState.ENDED, c.client.postJson("$base/guard/live/${live.id}/state", LiveStateUpdate(LiveState.ENDED), c.parent.accessToken).body<LiveInfo>().state)
        assertEquals(HttpStatusCode.NoContent, c.client.get("$base/guard/live/${live.id}/frame") { bearerAuth(c.parent.accessToken) }.status)
    }
}
