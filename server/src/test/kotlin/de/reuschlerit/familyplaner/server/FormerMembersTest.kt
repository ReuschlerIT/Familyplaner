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

/** Version 0.13.1: Daten ehemaliger Mitglieder bleiben erhalten und lassen sich neu zuweisen. */
class FormerMembersTest {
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


    private suspend fun Ctx.former(): List<FormerMemberDto> = client.get("$base/members/former") { bearerAuth(parent.accessToken) }.body()

    private suspend fun Ctx.transfer(old: String, req: MemberTransferRequest, token: String = parent.accessToken): HttpResponse =
        client.postJson("$base/members/former/$old/transfer", req, token)

    @Test
    fun keepAndReassign() = withFamily { c ->
        val lena = c.lena.memberId
        val max = c.max.memberId
        val p = c.parent.accessToken
        val tt = TimetableData(lena, lessons = listOf(Lesson(1, 0, "Mathe")))
        assertTrue(c.push(p, RecordTypes.TIMETABLE, TimetableData.serializer(), tt, TimetableData.idFor(lena)).accepted)
        assertTrue(c.push(p, RecordTypes.ALLOWANCE_ACCOUNT, AllowanceAccountData.serializer(), AllowanceAccountData(lena, 500), AllowanceAccountData.idFor(lena)).accepted)
        val taskId = UUID.randomUUID().toString()
        assertTrue(c.push(p, RecordTypes.TASK, TaskData.serializer(), TaskData("Zimmer aufräumen", assigneeId = lena), taskId).accepted)
        // Max hat schon einen eigenen Stundenplan
        assertTrue(c.push(p, RecordTypes.TIMETABLE, TimetableData.serializer(), TimetableData(max, lessons = listOf(Lesson(2, 1, "Kunst"))), TimetableData.idFor(max)).accepted)

        // Nur Eltern sehen die Liste; aktive Mitglieder tauchen nicht auf
        assertEquals(HttpStatusCode.Forbidden, c.client.get("$base/members/former") { bearerAuth(c.max.accessToken) }.status)
        assertTrue(c.former().none { it.id == lena })

        // Lena entfernen: alles bleibt erhalten
        assertEquals(HttpStatusCode.NoContent, c.client.delete("$base/members/$lena") { bearerAuth(p) }.status)
        assertNotNull(c.pulled(p, RecordTypes.TIMETABLE, TimetableData.serializer())[TimetableData.idFor(lena)])
        val f = c.former().single { it.id == lena }
        assertEquals("Lena", f.name)
        assertEquals(1, f.counts[RecordTypes.TIMETABLE]); assertEquals(1, f.counts[RecordTypes.TASK]); assertEquals(1, f.counts[RecordTypes.ALLOWANCE_ACCOUNT])

        // Nicht an aktive Mitglieder als Quelle, nicht durch Kinder
        assertEquals(HttpStatusCode.BadRequest, c.transfer(max, MemberTransferRequest(lena)).status)
        assertEquals(HttpStatusCode.Forbidden, c.transfer(lena, MemberTransferRequest(max), c.max.accessToken).status)

        // Ohne „ersetzen“ bleibt Max' Stundenplan, Aufgabe und Konto wandern
        val r1 = c.transfer(lena, MemberTransferRequest(max)).body<MemberTransferResult>()
        assertEquals(1, r1.skipped)
        assertEquals(2, r1.moved)
        val tasks = c.pulled(p, RecordTypes.TASK, TaskData.serializer())
        assertEquals(max, tasks[taskId]!!.assigneeId)
        val accounts = c.pulled(p, RecordTypes.ALLOWANCE_ACCOUNT, AllowanceAccountData.serializer())
        assertEquals(500, accounts[AllowanceAccountData.idFor(max)]!!.amountCents)
        assertNull(accounts[AllowanceAccountData.idFor(lena)])
        assertEquals("Kunst", c.pulled(p, RecordTypes.TIMETABLE, TimetableData.serializer())[TimetableData.idFor(max)]!!.lessons.single().subject)
        assertEquals(mapOf(RecordTypes.TIMETABLE to 1), c.former().single { it.id == lena }.counts)

        // Mit „ersetzen“ bekommt Max Lenas Stundenplan
        val r2 = c.transfer(lena, MemberTransferRequest(max, listOf(RecordTypes.TIMETABLE), replace = true)).body<MemberTransferResult>()
        assertEquals(1, r2.replaced)
        val timetables = c.pulled(p, RecordTypes.TIMETABLE, TimetableData.serializer())
        assertEquals("Mathe", timetables[TimetableData.idFor(max)]!!.lessons.single().subject)
        assertEquals(max, timetables[TimetableData.idFor(max)]!!.memberId)
        assertNull(timetables[TimetableData.idFor(lena)])
        // Max sieht seinen Stundenplan
        assertNotNull(c.pulled(c.max.accessToken, RecordTypes.TIMETABLE, TimetableData.serializer())[TimetableData.idFor(max)])
        // Nichts mehr übrig → Lena verschwindet aus der Liste
        assertTrue(c.former().none { it.id == lena })
    }

    @Test
    fun forgetDeletesLeftovers() = withFamily { c ->
        val lena = c.lena.memberId
        val p = c.parent.accessToken
        assertTrue(c.push(p, RecordTypes.TIMETABLE, TimetableData.serializer(), TimetableData(lena), TimetableData.idFor(lena)).accepted)
        assertEquals(HttpStatusCode.BadRequest, c.client.delete("$base/members/former/$lena") { bearerAuth(p) }.status)
        c.client.delete("$base/members/$lena") { bearerAuth(p) }
        assertEquals(HttpStatusCode.NoContent, c.client.delete("$base/members/former/$lena") { bearerAuth(p) }.status)
        assertNull(c.pulled(p, RecordTypes.TIMETABLE, TimetableData.serializer())[TimetableData.idFor(lena)])
        assertTrue(c.former().none { it.id == lena })
    }

    @Test
    fun reinviteKeepsId() = withFamily { c ->
        val lena = c.lena.memberId
        val p = c.parent.accessToken
        assertTrue(c.push(p, RecordTypes.TIMETABLE, TimetableData.serializer(), TimetableData(lena, lessons = listOf(Lesson(1, 0, "Mathe"))), TimetableData.idFor(lena)).accepted)
        suspend fun join(req: InviteCreateRequest): TokenResponse {
            val inv = c.client.postJson("$base/invites", req, p).body<InviteDto>()
            assertEquals(lena, inv.forMemberId)
            val res = c.client.postJson("$base/auth/join", JoinRequest(inv.code!!, "egal", "#000000", "Neues Handy")).body<JoinResponse>()
            assertEquals(JoinStatus.APPROVED, res.status)
            return res.tokens!!
        }
        suspend fun ok(token: String) = c.client.get("$base/me") { bearerAuth(token) }.status

        // Aktives Mitglied, neues Handy: gleiche ID, altes Gerät wird abgemeldet
        val t1 = join(InviteCreateRequest(Role.CHILD, 60, forMemberId = lena, replaceDevices = true))
        assertEquals(lena, t1.memberId)
        assertEquals(HttpStatusCode.OK, ok(t1.accessToken))
        assertEquals(HttpStatusCode.Unauthorized, ok(c.lena.accessToken))

        // Weiteres Gerät ohne Abmelden: beide bleiben angemeldet
        val t2 = join(InviteCreateRequest(Role.CHILD, 60, forMemberId = lena))
        assertEquals(HttpStatusCode.OK, ok(t1.accessToken)); assertEquals(HttpStatusCode.OK, ok(t2.accessToken))

        // Entfernt und wieder eingeladen: gleiche ID, wieder aktiv, Stundenplan sofort da
        c.client.delete("$base/members/$lena") { bearerAuth(p) }
        assertTrue(c.client.get("$base/members") { bearerAuth(p) }.body<List<MemberDto>>().none { it.id == lena })
        val t3 = join(InviteCreateRequest(Role.CHILD, 60, forMemberId = lena))
        assertEquals(lena, t3.memberId)
        assertTrue(c.client.get("$base/members") { bearerAuth(p) }.body<List<MemberDto>>().any { it.id == lena })
        assertEquals("Mathe", c.pulled(t3.accessToken, RecordTypes.TIMETABLE, TimetableData.serializer())[TimetableData.idFor(lena)]!!.lessons.single().subject)
        assertTrue(c.former().none { it.id == lena })

        // Kinder dürfen keine Einladungen erzeugen; fremde IDs gibt es nicht
        assertEquals(HttpStatusCode.Forbidden, c.client.postJson("$base/invites", InviteCreateRequest(Role.CHILD, 60, forMemberId = lena), c.max.accessToken).status)
        assertEquals(HttpStatusCode.NotFound, c.client.postJson("$base/invites", InviteCreateRequest(Role.CHILD, 60, forMemberId = UUID.randomUUID().toString()), p).status)
    }

    @Test
    fun rewriteAndRekey() {
        val old = UUID.randomUUID().toString(); val new = UUID.randomUUID().toString()
        val j = FamilyJson.parseToJsonElement("""{"a":"$old","l":["x","$old"],"m":{"$old":3},"n":"z"}""")
        assertTrue(MemberTransfer.contains(j, old))
        val r = MemberTransfer.rewrite(j, old, new)
        assertFalse(MemberTransfer.contains(r, old))
        assertEquals("""{"a":"$new","l":["x","$new"],"m":{"$new":3},"n":"z"}""", r.toString())
        assertEquals(TimetableData.idFor(new), MemberTransfer.rekey(RecordTypes.TIMETABLE, TimetableData.idFor(old), null, old, new))
        assertNull(MemberTransfer.rekey(RecordTypes.TIMETABLE, UUID.randomUUID().toString(), null, old, new))
    }

    /** 0.14.0: Neue APK auf dem Server → alle Mitglieder bekommen einmal je Version eine Benachrichtigung. */
    @Test
    fun appUpdatePush() = withFamily { c ->
        assertEquals(0, c.services.appUpdateNotifier.check(), "ohne APK keine Meldung")
        val dir = java.io.File(c.services.config.dataDir, "apk").apply { mkdirs() }
        java.io.File(dir, "app.apk").writeBytes(ByteArray(10) { 1 })
        fun info(code: Int, name: String) = java.io.File(dir, "info.json").writeText(
            FamilyJson.encodeToString(AppUpdateInfo.serializer(), AppUpdateInfo(name, code, "Neue Startseite")))
        info(40, "0.14.0")
        assertEquals(3, c.services.appUpdateNotifier.check(), "Papa, Lena und Max")
        assertEquals(0, c.services.appUpdateNotifier.check(), "nur einmal je Version")
        val inbox = c.client.get("$base/notifications") { bearerAuth(c.lena.accessToken) }.body<NotificationList>()
        // Auf der Leitung als TEST, damit ältere Apps die Liste weiter lesen können
        val n = inbox.items.single { it.deepLink.startsWith("familyplaner://open/update/") }
        assertEquals(NotificationKind.TEST, n.kind)
        assertEquals("Neue Familyplaner-Version 0.14.0", n.title)
        assertTrue(n.text.startsWith("Neue Startseite"))
        assertEquals("familyplaner://open/update/40", n.deepLink)
        info(39, "0.13.9")
        assertEquals(0, c.services.appUpdateNotifier.check(), "ältere Version: keine Meldung")
        info(41, "0.14.1")
        assertEquals(3, c.services.appUpdateNotifier.check())
    }

}
