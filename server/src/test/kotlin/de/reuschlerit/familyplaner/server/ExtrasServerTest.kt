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

/** Version 0.9.0: Zeitkapsel, Familienrat, Kochbuch, Abos, Müllabfuhr, Smart-Home. */
class ExtrasServerTest {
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

    @Test
    fun timeCapsuleStaysClosedUntilUnlockDay() = withFamily { c ->
        val today = LocalDate.now(berlin)
        val letter = MemoryData(MemoryKind.LETTER, "Liebe Lena, heute hast du laufen gelernt.", c.lena.memberId, date = today.toString(), unlockOn = today.plusDays(10).toString())
        val id = UUID.randomUUID().toString()
        assertTrue(c.push(c.parent.accessToken, RecordTypes.MEMORY, MemoryData.serializer(), letter, id).accepted)
        // Kinder dürfen nichts in die Zeitkapsel legen
        assertFalse(c.push(c.max.accessToken, RecordTypes.MEMORY, MemoryData.serializer(), letter.copy(forMemberId = c.max.memberId)).accepted)
        // Kindermund sehen alle
        assertTrue(c.push(c.parent.accessToken, RecordTypes.MEMORY, MemoryData.serializer(), MemoryData(MemoryKind.QUOTE, "Ich bin schon groß!", c.max.memberId, "mit 4", today.toString())).accepted)

        val lenaSees = c.pulled(c.lena.accessToken, RecordTypes.MEMORY, MemoryData.serializer())
        assertEquals("", lenaSees[id]!!.text) // nur der verschlossene Umschlag
        assertTrue(lenaSees[id]!!.locked)
        assertNull(c.pulled(c.max.accessToken, RecordTypes.MEMORY, MemoryData.serializer())[id]) // fremder Brief: gar nicht
        assertEquals(2, c.pulled(c.max.accessToken, RecordTypes.MEMORY, MemoryData.serializer()).size + 1)
        assertEquals(letter.text, c.pulled(c.parent.accessToken, RecordTypes.MEMORY, MemoryData.serializer())[id]!!.text)

        // Am Freischalt-Tag: Datensatz wird neu ausgeliefert, Lena bekommt Bescheid
        c.setTime(today.plusDays(10).atTime(9, 0).atZone(berlin))
        runBlocking { c.services.extras.monitor() }
        assertEquals(letter.text, c.pulled(c.lena.accessToken, RecordTypes.MEMORY, MemoryData.serializer())[id]!!.text)
        assertTrue(c.inbox(c.lena.accessToken).items.any { it.kind == NotificationKind.TIME_CAPSULE })
    }

    @Test
    fun familyCouncilVotesOnlyOwnAndAnnouncesResult() = withFamily { c ->
        val id = UUID.randomUUID().toString()
        val poll = FamilyPollData("Was machen wir am Sonntag?", listOf("Kino", "Schwimmbad", "Brettspiele"))
        // Lena (unter 10, nur lesen) darf keine Abstimmung anlegen, aber abstimmen
        assertFalse(c.push(c.lena.accessToken, RecordTypes.POLL, FamilyPollData.serializer(), poll).accepted)
        assertTrue(c.push(c.parent.accessToken, RecordTypes.POLL, FamilyPollData.serializer(), poll.copy(votes = mapOf(c.parent.memberId to listOf(0))), id).accepted)
        assertTrue(c.inbox(c.lena.accessToken).items.any { it.kind == NotificationKind.POLL })
        val seen = c.pulled(c.lena.accessToken, RecordTypes.POLL, FamilyPollData.serializer())[id]!!
        // Lena versucht, Papas Stimme zu ändern und die Frage umzuschreiben – nur ihre eigene Stimme zählt
        assertTrue(c.push(c.lena.accessToken, RecordTypes.POLL, FamilyPollData.serializer(),
            seen.copy(question = "Gehackt", votes = mapOf(c.parent.memberId to listOf(2), c.lena.memberId to listOf(1))), id).accepted)
        assertTrue(c.push(c.max.accessToken, RecordTypes.POLL, FamilyPollData.serializer(), seen.copy(votes = mapOf(c.max.memberId to listOf(1))), id).accepted)
        val now = c.pulled(c.parent.accessToken, RecordTypes.POLL, FamilyPollData.serializer())[id]!!
        assertEquals("Was machen wir am Sonntag?", now.question)
        assertEquals(mapOf(c.parent.memberId to listOf(0), c.lena.memberId to listOf(1), c.max.memberId to listOf(1)), now.votes)
        // Papa beendet: Ergebnis an alle
        assertTrue(c.push(c.parent.accessToken, RecordTypes.POLL, FamilyPollData.serializer(), now.copy(closed = true), id).accepted)
        assertTrue(c.inbox(c.max.accessToken).items.any { it.kind == NotificationKind.POLL && "Schwimmbad" in it.text })
        assertFalse(c.push(c.max.accessToken, RecordTypes.POLL, FamilyPollData.serializer(), now.copy(votes = mapOf(c.max.memberId to listOf(2))), id).accepted)
    }

    @Test
    fun cookbookTasteByEveryoneNotesByWriters() = withFamily { c ->
        val id = UUID.randomUUID().toString()
        assertTrue(c.push(c.parent.accessToken, RecordTypes.RECIPE, RecipeData.serializer(), RecipeData("Linsensuppe"), id).accepted)
        val r = c.pulled(c.lena.accessToken, RecordTypes.RECIPE, RecipeData.serializer())[id]!!
        assertTrue(c.push(c.lena.accessToken, RecordTypes.RECIPE, RecipeData.serializer(), r.copy(title = "X", taste = mapOf(c.lena.memberId to -1, c.max.memberId to 1)), id).accepted)
        assertTrue(c.push(c.parent.accessToken, RecordTypes.RECIPE, RecipeData.serializer(),
            c.pulled(c.parent.accessToken, RecordTypes.RECIPE, RecipeData.serializer())[id]!!.copy(cookLog = listOf(CookNote("Weniger Salz", c.parent.memberId, 1L))), id).accepted)
        val now = c.pulled(c.parent.accessToken, RecordTypes.RECIPE, RecipeData.serializer())[id]!!
        assertEquals("Linsensuppe", now.title)
        assertEquals(mapOf(c.lena.memberId to -1), now.taste)
        assertEquals("Weniger Salz", now.cookLog.single().text)
    }

    @Test
    fun subscriptionsAreParentOnlyAndRemind() = withFamily { c ->
        val today = LocalDate.now(berlin)
        // Monatlich kündbar mit Frist so, dass heute + 14 Tage der letzte Kündigungstag ist
        val sub = SubscriptionData("Streaming", startDate = today.plusDays(14 + 14 + 1).minusMonths(1).toString(), noticeDays = 14, remindDaysBefore = 14)
        assertFalse(c.push(c.lena.accessToken, RecordTypes.SUBSCRIPTION, SubscriptionData.serializer(), sub).accepted)
        assertTrue(c.push(c.parent.accessToken, RecordTypes.SUBSCRIPTION, SubscriptionData.serializer(), sub).accepted)
        assertTrue(c.pulled(c.lena.accessToken, RecordTypes.SUBSCRIPTION, SubscriptionData.serializer()).isEmpty())
        val term = Subscriptions.nextTerm(sub, today)!!
        c.setTime(term.cancelBy.minusDays(14).atTime(10, 0).atZone(berlin))
        runBlocking { c.services.extras.monitor(); c.services.extras.monitor() }
        assertEquals(1, c.inbox(c.parent.accessToken).items.count { it.kind == NotificationKind.SUBSCRIPTION })
    }

    @Test
    fun wasteCalendarImportAndEveningReminder() = withFamily { c ->
        val tomorrow = LocalDate.now(berlin).plusDays(1)
        val d = tomorrow.toString().replace("-", "")
        val ics = "BEGIN:VCALENDAR\nBEGIN:VEVENT\nDTSTART;VALUE=DATE:$d\nSUMMARY:Gelber Sack\nEND:VEVENT\nEND:VCALENDAR\n"
        c.services.extras.fetchIcs = { ics }
        // Nur Eltern richten ein; Link muss http(s) sein
        assertFalse(c.push(c.lena.accessToken, RecordTypes.WASTE_SETTINGS, WasteSettingsData.serializer(), WasteSettingsData("https://x"), WasteSettingsData.ID).accepted)
        assertFalse(c.push(c.parent.accessToken, RecordTypes.WASTE_SETTINGS, WasteSettingsData.serializer(), WasteSettingsData("file:///etc/passwd"), WasteSettingsData.ID).accepted)
        assertTrue(c.push(c.parent.accessToken, RecordTypes.WASTE_SETTINGS, WasteSettingsData.serializer(),
            WasteSettingsData("https://abfall.example/kalender.ics", responsible = mapOf(WasteKind.YELLOW to c.max.memberId)), WasteSettingsData.ID).accepted)
        assertEquals(HttpStatusCode.Forbidden, c.client.post("$base/waste/refresh") { bearerAuth(c.lena.accessToken) }.status)
        assertEquals(1, c.client.post("$base/waste/refresh") { bearerAuth(c.parent.accessToken) }.body<WasteImportResult>().count)
        assertEquals(WasteKind.YELLOW, c.pulled(c.lena.accessToken, RecordTypes.WASTE_PICKUP, WastePickupData.serializer()).values.single().kind)
        // Kein Hochladen fremder Daten über die Abholtermine
        assertFalse(c.push(c.parent.accessToken, RecordTypes.WASTE_PICKUP, WastePickupData.serializer(), WastePickupData(tomorrow.toString(), WasteKind.REST, "x")).accepted)
        // Datei-Import: kein Kalender → Fehler
        assertEquals(HttpStatusCode.BadRequest, c.client.post("$base/waste/import") { bearerAuth(c.parent.accessToken); setBody("hallo") }.status)

        c.setTime(tomorrow.minusDays(1).atTime(18, 30).atZone(berlin))
        runBlocking { c.services.extras.monitor(); c.services.extras.monitor() }
        val maxN = c.inbox(c.max.accessToken).items.filter { it.kind == NotificationKind.WASTE }
        assertEquals(1, maxN.size)
        assertTrue("Du bist dran" in maxN.single().title, maxN.single().title)
        assertTrue(c.inbox(c.parent.accessToken).items.single { it.kind == NotificationKind.WASTE }.text.contains("Max"))
    }

    @Test
    fun smartHomeSwitchesOnlyReleasedDevices() = withFamily { c ->
        val calls = mutableListOf<String>()
        c.services.extras.haCall = { method, path, body ->
            calls += "$method $path ${body ?: ""}"
            when {
                path == "/api/states" -> 200 to """[{"entity_id":"switch.steckdose_tv","state":"off","attributes":{"friendly_name":"Fernseher"}},
                    {"entity_id":"sensor.temp","state":"21","attributes":{}},{"entity_id":"light.kinderzimmer","state":"on","attributes":{"friendly_name":"Licht Kinderzimmer"}}]"""
                path.startsWith("/api/services/") -> 200 to """[{"entity_id":"switch.steckdose_tv","state":"on","attributes":{}}]"""
                else -> 404 to ""
            }
        }
        val all = c.client.get("$base/smarthome/entities") { bearerAuth(c.parent.accessToken) }.body<List<SmartEntityDto>>()
        assertEquals(listOf("light.kinderzimmer", "switch.steckdose_tv"), all.map { it.entityId }) // Sensoren nicht schaltbar
        assertEquals(HttpStatusCode.Forbidden, c.client.get("$base/smarthome/entities") { bearerAuth(c.lena.accessToken) }.status)
        assertTrue(c.push(c.parent.accessToken, RecordTypes.SMART_DEVICE, SmartDeviceData.serializer(), SmartDeviceData("switch.steckdose_tv", "Fernseher")).accepted)
        assertFalse(c.push(c.lena.accessToken, RecordTypes.SMART_DEVICE, SmartDeviceData.serializer(), SmartDeviceData("light.kinderzimmer", "Licht")).accepted)

        val st = c.client.get("$base/smarthome") { bearerAuth(c.parent.accessToken) }.body<SmartHomeStatus>()
        assertEquals("off", st.devices.single().state)
        assertEquals("on", c.client.post("$base/smarthome/switch.steckdose_tv/toggle") { bearerAuth(c.parent.accessToken) }.body<SmartEntityDto>().state)
        assertTrue(calls.any { it.startsWith("POST /api/services/switch/toggle") && "switch.steckdose_tv" in it })
        // Nicht freigegebene Geräte lassen sich nicht schalten
        assertEquals(HttpStatusCode.NotFound, c.client.post("$base/smarthome/light.kinderzimmer/off") { bearerAuth(c.parent.accessToken) }.status)
        // Kinder sehen Smart-Home erst nach Freigabe
        assertEquals(HttpStatusCode.Forbidden, c.client.get("$base/smarthome") { bearerAuth(c.lena.accessToken) }.status)
    }

    @Test
    fun sizesForChildren() = withFamily { c ->
        val id = SizeProfileData.idFor(c.lena.memberId)
        assertTrue(c.push(c.parent.accessToken, RecordTypes.SIZE_PROFILE, SizeProfileData.serializer(), SizeProfileData(c.lena.memberId, shoes = "31"), id).accepted)
        assertFalse(c.push(c.parent.accessToken, RecordTypes.SIZE_PROFILE, SizeProfileData.serializer(), SizeProfileData(c.lena.memberId, shoes = "31")).accepted) // falsche ID
        assertEquals("31", c.pulled(c.lena.accessToken, RecordTypes.SIZE_PROFILE, SizeProfileData.serializer())[id]!!.shoes)
        assertFalse(c.push(c.lena.accessToken, RecordTypes.SIZE_PROFILE, SizeProfileData.serializer(), SizeProfileData(c.lena.memberId, shoes = "40"), id).accepted)
    }
}
