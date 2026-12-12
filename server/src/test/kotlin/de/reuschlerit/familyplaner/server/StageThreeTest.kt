package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.*
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.KSerializer
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.UUID
import javax.imageio.ImageIO
import kotlin.test.*

/** Etappe 3: Medien, Profilbild, Wetter, Chat, Pinnwand, Notfall, wiederkehrende Aufgaben. */
class StageThreeTest {
    private val base = ApiInfo.BASE_PATH

    private class Ctx(val services: Services, val client: HttpClient, val parent: TokenResponse, val child: TokenResponse, val child2: TokenResponse)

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
                val lena = join("Lena")
                val max = join("Max")
                block(Ctx(services, client, parent, lena, max))
            }
        } finally {
            services.close()
        }
    }

    private suspend fun HttpClient.postJson(path: String, body: Any, token: String? = null): HttpResponse = post(path) {
        contentType(ContentType.Application.Json); token?.let { bearerAuth(it) }; setBody(body)
    }

    private suspend fun <T> Ctx.push(token: String, type: String, ser: KSerializer<T>, data: T, id: String = UUID.randomUUID().toString()): Pair<String, PushResult> {
        val res = client.postJson("$base/sync/push", PushRequest(listOf(PushChange(id, type, FamilyJson.encodeToJsonElement(ser, data)))), token).body<PushResponse>()
        return id to res.results.single()
    }

    private suspend fun Ctx.pull(token: String): Map<String, RecordDto> =
        client.get("$base/sync/pull?since=0") { bearerAuth(token) }.body<PullResponse>().records.associateBy { it.id }

    private fun <T> RecordDto.decode(ser: KSerializer<T>): T = FamilyJson.decodeFromJsonElement(ser, data!!)

    @Test
    fun imageUploadStripsMetadataAndMakesThumbnail() = withFamily { c ->
        val img = BufferedImage(1200, 800, BufferedImage.TYPE_INT_RGB)
        val png = ByteArrayOutputStream().also { ImageIO.write(img, "png", it) }.toByteArray()
        val media = c.client.post("$base/media") {
            bearerAuth(c.child.accessToken); contentType(ContentType.Image.PNG); setBody(png)
        }.body<MediaDto>()
        assertEquals("image/jpeg", media.mime)
        assertTrue(media.hasThumb)

        val thumb = c.client.get("$base/media/${media.id}?size=thumb") { bearerAuth(c.parent.accessToken) }.readRawBytes()
        val t = ImageIO.read(thumb.inputStream())
        assertEquals(256, maxOf(t.width, t.height))

        // Profilbild setzen; Mitgliederliste zeigt die Bild-ID.
        val res = c.client.put("$base/members/${c.child.memberId}/avatar") {
            contentType(ContentType.Application.Json); bearerAuth(c.child.accessToken); setBody(SetAvatarRequest(media.id))
        }
        assertEquals(HttpStatusCode.OK, res.status)
        // Kinder dürfen das Bild anderer nicht ändern.
        val other = c.client.put("$base/members/${c.child2.memberId}/avatar") {
            contentType(ContentType.Application.Json); bearerAuth(c.child.accessToken); setBody(SetAvatarRequest(media.id))
        }
        assertEquals(HttpStatusCode.Forbidden, other.status)
        val members = c.client.get("$base/members") { bearerAuth(c.parent.accessToken) }.body<List<MemberDto>>()
        assertEquals(media.id, members.first { it.id == c.child.memberId }.avatarMediaId)
    }

    @Test
    fun unsupportedFileTypeIsRejected() = withFamily { c ->
        val res = c.client.post("$base/media") { bearerAuth(c.parent.accessToken); contentType(ContentType.Application.OctetStream); setBody(byteArrayOf(1, 2, 3)) }
        assertEquals(HttpStatusCode.BadRequest, res.status)
    }

    @Test
    fun weatherUsesFamilyLocationAndCaches() = withFamily { c ->
        var calls = 0
        c.services.weather = WeatherService(c.services.clock) { _, _ ->
            calls++
            """{"current":{"temperature_2m":8.4,"weather_code":61},
               "daily":{"time":["2026-12-10","2026-12-11"],"weather_code":[61,3],
               "temperature_2m_max":[9.1,7.0],"temperature_2m_min":[3.2,1.0],"precipitation_probability_max":[80,10]}}"""
        }
        assertEquals(HttpStatusCode.Conflict, c.client.get("$base/weather") { bearerAuth(c.child.accessToken) }.status)
        c.client.patch("$base/family") {
            contentType(ContentType.Application.Json); bearerAuth(c.parent.accessToken)
            setBody(UpdateFamilyRequest(placeName = "Erfurt", latitude = 50.98, longitude = 11.03))
        }
        val w = c.client.get("$base/weather") { bearerAuth(c.child.accessToken) }.body<WeatherResponse>()
        assertEquals("Erfurt", w.placeName)
        assertEquals("Regenjacke anziehen!", w.tip)
        assertEquals(2, w.days.size)
        c.client.get("$base/weather") { bearerAuth(c.parent.accessToken) }
        assertEquals(1, calls)
    }

    @Test
    fun privateChatsAreOnlyVisibleToTheirMembers() = withFamily { c ->
        c.services.family.applyTemplate(caller(c.parent), c.child.memberId, PermissionTemplate.CHILD_10_PLUS)
        val (chatId, created) = c.push(c.child.accessToken, RecordTypes.CHAT, ChatData.serializer(), ChatData(memberIds = listOf(c.child.memberId, c.child2.memberId), direct = true))
        assertTrue(created.accepted)
        val (msgId, sent) = c.push(c.child.accessToken, RecordTypes.CHAT_MESSAGE, ChatMessageData.serializer(), ChatMessageData(chatId, "Geheim!"))
        assertTrue(sent.accepted)

        assertEquals("Geheim!", c.pull(c.child2.accessToken).getValue(msgId).decode(ChatMessageData.serializer()).text)
        // Auch Eltern sehen fremde Einzelchats nicht.
        val parentView = c.pull(c.parent.accessToken)
        assertTrue(parentView.getValue(msgId).deleted)
        assertNull(parentView.getValue(msgId).data)
        assertTrue(parentView.getValue(chatId).deleted)
        // Und können nicht hineinschreiben.
        assertFalse(c.push(c.parent.accessToken, RecordTypes.CHAT_MESSAGE, ChatMessageData.serializer(), ChatMessageData(chatId, "Hallo")).second.accepted)
    }

    @Test
    fun othersCanOnlyReactOrVoteAndEditWindowApplies() = withFamily { c ->
        val family = c.parent.familyId
        val poll = PollData("Was essen wir Samstag?", listOf("Pizza", "Nudeln", "Suppe"))
        val (id, ok) = c.push(c.parent.accessToken, RecordTypes.CHAT_MESSAGE, ChatMessageData.serializer(), ChatMessageData(family, "Umfrage", poll = poll))
        assertTrue(ok.accepted)
        val original = c.pull(c.child.accessToken).getValue(id).decode(ChatMessageData.serializer())
        assertTrue(original.sentAt > 0)

        // Kind stimmt ab, reagiert und versucht den Text zu ändern + fremde Stimme zu setzen.
        val tampered = original.copy(
            text = "Gehackt",
            votes = mapOf(c.child.memberId to listOf(0, 2), c.parent.memberId to listOf(1)),
            reactions = mapOf(c.child.memberId to "👍"),
        )
        assertFalse(c.push(c.child.accessToken, RecordTypes.CHAT_MESSAGE, ChatMessageData.serializer(), tampered, id).second.accepted)
        val fair = original.copy(votes = mapOf(c.child.memberId to listOf(0, 2), c.parent.memberId to listOf(1)), reactions = mapOf(c.child.memberId to "👍"))
        assertTrue(c.push(c.child.accessToken, RecordTypes.CHAT_MESSAGE, ChatMessageData.serializer(), fair, id).second.accepted)
        val after = c.pull(c.parent.accessToken).getValue(id).decode(ChatMessageData.serializer())
        assertEquals(mapOf(c.child.memberId to listOf(0)), after.votes) // nur eigene Stimme, Einfachauswahl
        assertEquals("👍", after.reactions[c.child.memberId])
        assertEquals("Umfrage", after.text)

        // Bearbeiten nach 15 Minuten nicht mehr möglich.
        c.services.clock.offsetMillis = 16 * 60_000L
        val fresh = c.client.postJson("$base/auth/refresh", RefreshRequest(c.parent.refreshToken)).body<TokenResponse>()
        assertFalse(c.push(fresh.accessToken, RecordTypes.CHAT_MESSAGE, ChatMessageData.serializer(), after.copy(text = "Neu"), id).second.accepted)
        // Für alle löschen geht weiterhin und entfernt den Inhalt.
        assertTrue(c.push(fresh.accessToken, RecordTypes.CHAT_MESSAGE, ChatMessageData.serializer(), after.copy(deletedForAll = true), id).second.accepted)
        val gone = c.pull(fresh.accessToken).getValue(id).decode(ChatMessageData.serializer())
        assertTrue(gone.deletedForAll)
        assertNull(gone.poll)
    }

    @Test
    fun readMarkerOnlyForSelf() = withFamily { c ->
        val chat = c.parent.familyId
        val own = ChatReadData(chat, c.child.memberId, 123)
        assertTrue(c.push(c.child.accessToken, RecordTypes.CHAT_READ, ChatReadData.serializer(), own, ChatReadData.idFor(chat, c.child.memberId)).second.accepted)
        val foreign = ChatReadData(chat, c.child2.memberId, 123)
        assertFalse(c.push(c.child.accessToken, RecordTypes.CHAT_READ, ChatReadData.serializer(), foreign, ChatReadData.idFor(chat, c.child2.memberId)).second.accepted)
    }

    @Test
    fun recurringTaskRotatesBetweenChildren() = withFamily { c ->
        val due = 1_900_000_000_000L
        val task = TaskData("Müll rausbringen", dueAt = due, assigneeId = c.child.memberId, recurrence = Recurrence.WEEKLY.name, rotation = listOf(c.child.memberId, c.child2.memberId))
        val (id, _) = c.push(c.parent.accessToken, RecordTypes.TASK, TaskData.serializer(), task)
        // Lena (nur Lesen) hakt ab → Server legt die nächste Aufgabe für Max an.
        assertTrue(c.push(c.child.accessToken, RecordTypes.TASK, TaskData.serializer(), task.copy(doneAt = due), id).second.accepted)
        val tasks = c.pull(c.parent.accessToken).values.filter { it.type == RecordTypes.TASK }.map { it.decode(TaskData.serializer()) }
        assertEquals(2, tasks.size)
        val next = tasks.single { it.doneAt == null }
        assertEquals(c.child2.memberId, next.assigneeId)
        assertEquals(due + 7 * 86_400_000L, next.dueAt)
        // Erneutes Abhaken/Abwählen erzeugt keine weitere Kopie.
        assertTrue(c.push(c.parent.accessToken, RecordTypes.TASK, TaskData.serializer(), task.copy(doneAt = null), id).second.accepted)
        assertTrue(c.push(c.parent.accessToken, RecordTypes.TASK, TaskData.serializer(), task.copy(doneAt = due), id).second.accepted)
        assertEquals(2, c.pull(c.parent.accessToken).values.count { it.type == RecordTypes.TASK })
    }

    @Test
    fun pinboardOthersMayOnlyReact() = withFamily { c ->
        val (id, _) = c.push(c.parent.accessToken, RecordTypes.PIN_POST, PinPostData.serializer(), PinPostData("Oma kommt am Sonntag"))
        val res = c.push(c.child.accessToken, RecordTypes.PIN_POST, PinPostData.serializer(), PinPostData("Geändert", reactions = mapOf(c.child.memberId to "❤️")), id)
        assertTrue(res.second.accepted)
        val post = c.pull(c.parent.accessToken).getValue(id).decode(PinPostData.serializer())
        assertEquals("Oma kommt am Sonntag", post.text)
        assertEquals("❤️", post.reactions[c.child.memberId])
    }

    @Test
    fun emergencyInfoEditableByParentsOnly() = withFamily { c ->
        val info = EmergencyInfoData(c.child.memberId, bloodType = "A+", allergies = "Erdnüsse")
        assertFalse(c.push(c.child.accessToken, RecordTypes.EMERGENCY_INFO, EmergencyInfoData.serializer(), info, EmergencyInfoData.idFor(c.child.memberId)).second.accepted)
        assertFalse(c.push(c.parent.accessToken, RecordTypes.EMERGENCY_INFO, EmergencyInfoData.serializer(), info, UUID.randomUUID().toString()).second.accepted)
        assertTrue(c.push(c.parent.accessToken, RecordTypes.EMERGENCY_INFO, EmergencyInfoData.serializer(), info, EmergencyInfoData.idFor(c.child.memberId)).second.accepted)
        assertEquals("Erdnüsse", c.pull(c.child.accessToken).getValue(EmergencyInfoData.idFor(c.child.memberId)).decode(EmergencyInfoData.serializer()).allergies)
    }

    private fun caller(t: TokenResponse) = Caller(t.memberId, t.familyId, t.deviceId, Role.PARENT)
}
