package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.*
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.KSerializer
import kotlin.test.*

/** Periodenkalender: privat, nur mit Freigabe sichtbar, nur die Besitzerin schreibt. */
class CycleTest {
    private val base = ApiInfo.BASE_PATH

    private class Ctx(val client: HttpClient, val papa: TokenResponse, val mama: TokenResponse, val lena: TokenResponse)

    private fun withFamily(block: suspend ApplicationTestBuilder.(Ctx) -> Unit) {
        val services = Services(ServerConfig.forTest())
        try {
            testApplication {
                application { familyplanerModule(services) }
                val client = createClient { install(ContentNegotiation) { json(FamilyJson) } }
                val code = services.family.createSetupCode()!!
                val papa = client.postJson("$base/setup", SetupRequest(code, "F", "Papa", "p@x.de", "geheim-passwort-123", "x")).body<TokenResponse>()
                client.patch("$base/family") { contentType(ContentType.Application.Json); bearerAuth(papa.accessToken); setBody(UpdateFamilyRequest(requireApproval = false)) }
                suspend fun join(name: String, role: Role): TokenResponse {
                    val inv = client.postJson("$base/invites", InviteCreateRequest(role, 60), papa.accessToken).body<InviteDto>()
                    return client.postJson("$base/auth/join", JoinRequest(inv.code!!, name, "#B45309", "x")).body<JoinResponse>().tokens!!
                }
                block(Ctx(client, papa, join("Mama", Role.PARENT), join("Lena", Role.CHILD)))
            }
        } finally {
            services.close()
        }
    }

    private suspend fun HttpClient.postJson(path: String, body: Any, token: String? = null): HttpResponse = post(path) {
        contentType(ContentType.Application.Json); token?.let { bearerAuth(it) }; setBody(body)
    }

    private suspend fun <T> Ctx.push(token: String, type: String, ser: KSerializer<T>, data: T, id: String): PushResult =
        client.postJson("$base/sync/push", PushRequest(listOf(PushChange(id, type, FamilyJson.encodeToJsonElement(ser, data)))), token)
            .body<PushResponse>().results.single()

    private suspend fun Ctx.pull(token: String, since: Long = 0): PullResponse =
        client.get("$base/sync/pull?since=$since&limit=1000") { bearerAuth(token) }.body()

    private suspend fun Ctx.visible(token: String, type: String): List<RecordDto> =
        pull(token).records.filter { it.type == type && !it.deleted && it.data != null }

    @Test
    fun cycleDataIsPrivateUnlessShared() = withFamily { c ->
        val me = c.mama.memberId
        val period = CyclePeriodData("2026-11-25", 5)
        assertTrue(c.push(c.mama.accessToken, RecordTypes.CYCLE_PERIOD, CyclePeriodData.serializer(), period, CyclePeriodData.idFor(me, "2026-11-25")).accepted)
        assertTrue(c.push(c.mama.accessToken, RecordTypes.CYCLE_DAY, CycleDayData.serializer(), CycleDayData("2026-11-26", flow = 2, note = "privat"),
            CycleDayData.idFor(me, "2026-11-26")).accepted)
        // Falsche (zufällige) ID wird abgelehnt – keine Doppelten
        assertFalse(c.push(c.mama.accessToken, RecordTypes.CYCLE_PERIOD, CyclePeriodData.serializer(), period, java.util.UUID.randomUUID().toString()).accepted)

        assertEquals(1, c.visible(c.mama.accessToken, RecordTypes.CYCLE_PERIOD).size)
        // Auch Eltern sehen nichts ohne Freigabe
        assertTrue(c.visible(c.papa.accessToken, RecordTypes.CYCLE_PERIOD).isEmpty())
        assertTrue(c.visible(c.papa.accessToken, RecordTypes.CYCLE_DAY).isEmpty())
        assertTrue(c.visible(c.lena.accessToken, RecordTypes.CYCLE_PERIOD).isEmpty())
        // Papa kann nicht in Mamas Kalender schreiben (fremde ID) und kein Kind ohne Recht
        assertFalse(c.push(c.papa.accessToken, RecordTypes.CYCLE_PERIOD, CyclePeriodData.serializer(), period.copy(days = 2), CyclePeriodData.idFor(me, "2026-11-25")).accepted)
        assertFalse(c.push(c.lena.accessToken, RecordTypes.CYCLE_PERIOD, CyclePeriodData.serializer(), CyclePeriodData("2026-11-01"), CyclePeriodData.idFor(c.lena.memberId, "2026-11-01")).accepted)

        // Partner-Modus: Papa sieht Perioden und Vorhersage, aber nicht das Tagebuch
        val before = c.pull(c.papa.accessToken).latestSeq
        assertTrue(c.push(c.mama.accessToken, RecordTypes.CYCLE_SETTINGS, CycleSettingsData.serializer(),
            CycleSettingsData(sharedWith = listOf(c.papa.memberId, "fremde-id"), pillTime = "08:00"), CycleSettingsData.idFor(me)).accepted)
        val delta = c.pull(c.papa.accessToken, before).records
        assertTrue(delta.any { it.type == RecordTypes.CYCLE_PERIOD && !it.deleted }, "Perioden werden nach der Freigabe nachgeliefert")
        assertEquals(1, c.visible(c.papa.accessToken, RecordTypes.CYCLE_PERIOD).size)
        assertTrue(c.visible(c.papa.accessToken, RecordTypes.CYCLE_DAY).isEmpty())
        val shared = FamilyJson.decodeFromJsonElement(CycleSettingsData.serializer(), c.visible(c.papa.accessToken, RecordTypes.CYCLE_SETTINGS).single().data!!)
        assertEquals(listOf(c.papa.memberId), shared.sharedWith, "fremde IDs werden entfernt")
        assertNull(shared.pillTime, "private Einstellungen bleiben privat")
        assertTrue(c.visible(c.lena.accessToken, RecordTypes.CYCLE_PERIOD).isEmpty())

        // Freigabe entziehen: Papa bekommt einen Löschhinweis
        val mid = c.pull(c.papa.accessToken).latestSeq
        assertTrue(c.push(c.mama.accessToken, RecordTypes.CYCLE_SETTINGS, CycleSettingsData.serializer(), CycleSettingsData(), CycleSettingsData.idFor(me)).accepted)
        val revoked = c.pull(c.papa.accessToken, mid).records
        assertTrue(revoked.any { it.type == RecordTypes.CYCLE_PERIOD && it.deleted })
        assertTrue(c.visible(c.papa.accessToken, RecordTypes.CYCLE_PERIOD).isEmpty())
    }
}
