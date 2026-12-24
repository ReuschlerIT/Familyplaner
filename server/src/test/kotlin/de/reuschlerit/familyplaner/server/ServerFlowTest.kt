package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.*
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.encodeToJsonElement
import java.util.UUID
import kotlin.test.*

class ServerFlowTest {
    private val base = ApiInfo.BASE_PATH

    private fun withServer(block: suspend ApplicationTestBuilder.(Services, HttpClient) -> Unit) {
        val services = Services(ServerConfig.forTest())
        try {
            testApplication {
                application { familyplanerModule(services) }
                val client = createClient { install(ContentNegotiation) { json(FamilyJson) } }
                block(services, client)
            }
        } finally {
            services.close()
        }
    }

    private suspend fun HttpClient.postJson(path: String, body: Any, token: String? = null): HttpResponse = post(path) {
        contentType(ContentType.Application.Json)
        token?.let { bearerAuth(it) }
        setBody(body)
    }

    private suspend fun setupFamily(services: Services, client: HttpClient, requireApproval: Boolean = true): TokenResponse {
        val code = services.family.createSetupCode()!!
        val res = client.postJson(
            "$base/setup",
            SetupRequest(code, "Familie Test", "Papa", "papa@example.org", "geheim-passwort-123", "Pixel"),
        )
        assertEquals(HttpStatusCode.OK, res.status)
        val tokens = res.body<TokenResponse>()
        if (!requireApproval) {
            client.patch("$base/family") {
                contentType(ContentType.Application.Json); bearerAuth(tokens.accessToken)
                setBody(UpdateFamilyRequest(requireApproval = false))
            }
        }
        return tokens
    }

    private suspend fun invite(client: HttpClient, parent: TokenResponse, role: Role = Role.CHILD, minutes: Int = 60): InviteDto =
        client.postJson("$base/invites", InviteCreateRequest(role, minutes, "Lena"), parent.accessToken).body()

    private suspend fun joinChild(client: HttpClient, parent: TokenResponse, name: String = "Lena"): TokenResponse {
        val inv = invite(client, parent)
        val res = client.postJson("$base/auth/join", JoinRequest(inv.code!!, name, "#B45309", "Kinderhandy")).body<JoinResponse>()
        assertEquals(JoinStatus.APPROVED, res.status)
        return res.tokens!!
    }

    private fun eventChange(id: String, ev: EventData) = PushChange(id, RecordTypes.EVENT, FamilyJson.encodeToJsonElement(ev))

    @Test
    fun setupOnlyOnceAndWithCorrectCode() = withServer { services, client ->
        val code = services.family.createSetupCode()!!
        val wrong = client.postJson("$base/setup", SetupRequest("FALSCH", "F", "Papa", "a@b.de", "geheim-passwort-123", "x"))
        assertEquals(HttpStatusCode.Forbidden, wrong.status)
        val ok = client.postJson("$base/setup", SetupRequest(code, "F", "Papa", "a@b.de", "geheim-passwort-123", "x"))
        assertEquals(HttpStatusCode.OK, ok.status)
        val again = client.postJson("$base/setup", SetupRequest(code, "F", "Papa", "a@b.de", "geheim-passwort-123", "x"))
        assertEquals(HttpStatusCode.Conflict, again.status)
        assertNull(services.family.createSetupCode())
    }

    @Test
    fun loginAndRefreshRotation() = withServer { services, client ->
        setupFamily(services, client)
        val bad = client.postJson("$base/auth/login", LoginRequest("papa@example.org", "falsch-falsch", "x"))
        assertEquals(HttpStatusCode.Unauthorized, bad.status)
        val t = client.postJson("$base/auth/login", LoginRequest("PAPA@example.org", "geheim-passwort-123", "Tablet")).body<TokenResponse>()
        val t2 = client.postJson("$base/auth/refresh", RefreshRequest(t.refreshToken)).body<TokenResponse>()
        assertNotEquals(t.refreshToken, t2.refreshToken)
        // Antwort verloren gegangen: Das unmittelbar vorherige Token wird noch einmal angenommen …
        val t3 = client.postJson("$base/auth/refresh", RefreshRequest(t.refreshToken)).body<TokenResponse>()
        // … das dabei übersprungene Token t2 ist danach ungültig.
        assertEquals(HttpStatusCode.Unauthorized, client.postJson("$base/auth/refresh", RefreshRequest(t2.refreshToken)).status)
        // Nach einer normalen Erneuerung mit t3 gilt das ganz alte Token t nicht mehr.
        val t4 = client.postJson("$base/auth/refresh", RefreshRequest(t3.refreshToken)).body<TokenResponse>()
        assertEquals(HttpStatusCode.Unauthorized, client.postJson("$base/auth/refresh", RefreshRequest(t.refreshToken)).status)
        val me = client.get("$base/me") { bearerAuth(t4.accessToken) }.body<MeResponse>()
        assertEquals("Papa", me.member.name)
        assertEquals(PermissionLevel.WRITE, me.permissions[Module.HOUSEHOLD_BOOK])
    }

    @Test
    fun inviteIsSingleUseAndFormatted() = withServer { services, client ->
        val parent = setupFamily(services, client, requireApproval = false)
        val inv = invite(client, parent)
        assertTrue(inv.code!!.matches(Regex("[A-Z2-9]{4}-[A-Z2-9]{4}")))
        assertTrue(inv.joinUri!!.startsWith("familyplaner://join?server="))
        val first = client.postJson("$base/auth/join", JoinRequest(inv.code!!.lowercase(), "Lena", "#B45309", "x"))
        assertEquals(HttpStatusCode.OK, first.status)
        val second = client.postJson("$base/auth/join", JoinRequest(inv.code!!, "Max", "#6B4FC8", "y"))
        assertEquals(HttpStatusCode.NotFound, second.status)
    }

    @Test
    fun expiredInviteIsRejected() = withServer { services, client ->
        val parent = setupFamily(services, client, requireApproval = false)
        val inv = invite(client, parent, minutes = 15)
        services.clock.offsetMillis = 16 * 60_000L
        // Zugriffstoken der Eltern ist nach 16 Minuten abgelaufen – der Beitritt braucht aber keins.
        val res = client.postJson("$base/auth/join", JoinRequest(inv.code!!, "Lena", "#B45309", "x"))
        assertEquals(HttpStatusCode.Gone, res.status)
    }

    @Test
    fun joinIsRateLimited() = withServer { services, client ->
        setupFamily(services, client)
        val statuses = (1..6).map { client.postJson("$base/auth/join", JoinRequest("AAAA-BBBB", "X", "#000000", "x")).status }
        assertEquals(HttpStatusCode.TooManyRequests, statuses.last())
    }

    @Test
    fun joinWithParentApproval() = withServer { services, client ->
        val parent = setupFamily(services, client, requireApproval = true)
        val inv = invite(client, parent)
        val pending = client.postJson("$base/auth/join", JoinRequest(inv.code!!, "Lena", "#B45309", "Kinderhandy")).body<JoinResponse>()
        assertEquals(JoinStatus.PENDING, pending.status)
        val poll1 = client.postJson("$base/auth/join/poll", JoinPollRequest(pending.pollToken!!)).body<JoinResponse>()
        assertEquals(JoinStatus.PENDING, poll1.status)

        val requests = client.get("$base/join-requests") { bearerAuth(parent.accessToken) }.body<List<JoinRequestDto>>()
        assertEquals(listOf("Lena"), requests.map { it.name })
        client.post("$base/join-requests/${requests[0].memberId}/approve") { bearerAuth(parent.accessToken) }

        val poll2 = client.postJson("$base/auth/join/poll", JoinPollRequest(pending.pollToken!!)).body<JoinResponse>()
        assertEquals(JoinStatus.APPROVED, poll2.status)
        val me = client.get("$base/me") { bearerAuth(poll2.tokens!!.accessToken) }.body<MeResponse>()
        assertEquals(Role.CHILD, me.member.role)
        assertEquals(PermissionLevel.NONE, me.permissions[Module.HOUSEHOLD_BOOK])
    }

    @Test
    fun childCannotUseParentEndpoints() = withServer { services, client ->
        val parent = setupFamily(services, client, requireApproval = false)
        val child = joinChild(client, parent)
        assertEquals(HttpStatusCode.Forbidden, client.postJson("$base/invites", InviteCreateRequest(Role.PARENT, 60), child.accessToken).status)
        // Auch eine freigegebene Haushaltsbuch-Berechtigung wird serverseitig verworfen.
        val levels = Permissions.parent()
        client.put("$base/members/${child.memberId}/permissions") {
            contentType(ContentType.Application.Json); bearerAuth(parent.accessToken)
            setBody(PermissionsDto(child.memberId, levels))
        }
        val me = client.get("$base/me") { bearerAuth(child.accessToken) }.body<MeResponse>()
        assertEquals(PermissionLevel.NONE, me.permissions[Module.HOUSEHOLD_BOOK])
        assertEquals(PermissionLevel.WRITE, me.permissions[Module.CALENDAR])
    }

    @Test
    fun calendarVisibilityIsFilteredForChildren() = withServer { services, client ->
        val parent = setupFamily(services, client, requireApproval = false)
        val child = joinChild(client, parent)
        val full = UUID.randomUUID().toString()
        val busy = UUID.randomUUID().toString()
        val hidden = UUID.randomUUID().toString()
        val start = 1_800_000_000_000L
        val push = client.postJson(
            "$base/sync/push",
            PushRequest(
                listOf(
                    eventChange(full, EventData("Kino", start, start + 7_200_000)),
                    eventChange(busy, EventData("Zahnarzt Dr. Müller", start, start + 3_600_000, location = "Praxis", notes = "Privat", childVisibility = ChildVisibility.BUSY_ONLY)),
                    eventChange(hidden, EventData("Geschenk kaufen", start, start + 3_600_000, childVisibility = ChildVisibility.HIDDEN)),
                ),
            ),
            parent.accessToken,
        ).body<PushResponse>()
        assertTrue(push.results.all { it.accepted })

        val pulled = client.get("$base/sync/pull?since=0") { bearerAuth(child.accessToken) }.body<PullResponse>()
        val byId = pulled.records.associateBy { it.id }
        val busyData = FamilyJson.decodeFromJsonElement(EventData.serializer(), byId.getValue(busy).data!!)
        assertEquals("Termin von Papa", busyData.title)
        assertNull(busyData.location)
        assertNull(busyData.notes)
        assertTrue(busyData.busyOnly)
        assertTrue(byId.getValue(hidden).deleted)
        assertNull(byId.getValue(hidden).data)
        assertEquals("Kino", FamilyJson.decodeFromJsonElement(EventData.serializer(), byId.getValue(full).data!!).title)

        // Eltern sehen alles.
        val parentPull = client.get("$base/sync/pull?since=0") { bearerAuth(parent.accessToken) }.body<PullResponse>()
        assertEquals("Geschenk kaufen", FamilyJson.decodeFromJsonElement(EventData.serializer(), parentPull.records.first { it.id == hidden }.data!!).title)

        // Nachträglich für dieses Kind wieder vollständig freigeben.
        client.postJson(
            "$base/sync/push",
            PushRequest(listOf(eventChange(busy, EventData("Zahnarzt Dr. Müller", start, start + 3_600_000, childVisibility = ChildVisibility.BUSY_ONLY, childVisibilityOverrides = mapOf(child.memberId to ChildVisibility.FULL))))),
            parent.accessToken,
        )
        val delta = client.get("$base/sync/pull?since=${pulled.latestSeq}") { bearerAuth(child.accessToken) }.body<PullResponse>()
        assertEquals("Zahnarzt Dr. Müller", FamilyJson.decodeFromJsonElement(EventData.serializer(), delta.records.single().data!!).title)
    }

    @Test
    fun childCannotChangeParentEventsOrVisibility() = withServer { services, client ->
        val parent = setupFamily(services, client, requireApproval = false)
        val child = joinChild(client, parent)
        val id = UUID.randomUUID().toString()
        client.postJson("$base/sync/push", PushRequest(listOf(eventChange(id, EventData("Elternabend", 1, 2)))), parent.accessToken)
        val attempt = client.postJson("$base/sync/push", PushRequest(listOf(eventChange(id, EventData("Gehackt", 1, 2)))), child.accessToken).body<PushResponse>()
        assertFalse(attempt.results.single().accepted)

        // Unter 10 nur Lesen – eigener Termin wird abgelehnt.
        val denied = client.postJson("$base/sync/push", PushRequest(listOf(eventChange(UUID.randomUUID().toString(), EventData("X", 1, 2)))), child.accessToken).body<PushResponse>()
        assertFalse(denied.results.single().accepted)
        client.postJson("$base/members/${child.memberId}/permissions/template", ApplyTemplateRequest(PermissionTemplate.CHILD_10_PLUS), parent.accessToken)

        val own = UUID.randomUUID().toString()
        val res = client.postJson(
            "$base/sync/push",
            PushRequest(listOf(eventChange(own, EventData("Training", 1, 2, childVisibility = ChildVisibility.HIDDEN)))),
            child.accessToken,
        ).body<PushResponse>()
        assertTrue(res.results.single().accepted)
        val parentView = client.get("$base/sync/pull?since=0") { bearerAuth(parent.accessToken) }.body<PullResponse>()
        val stored = FamilyJson.decodeFromJsonElement(EventData.serializer(), parentView.records.first { it.id == own }.data!!)
        assertEquals(ChildVisibility.FULL, stored.childVisibility)
    }

    @Test
    fun childWithReadCanOnlyCheckOffOwnTask() = withServer { services, client ->
        val parent = setupFamily(services, client, requireApproval = false)
        val child = joinChild(client, parent)
        val id = UUID.randomUUID().toString()
        val task = TaskData("Zimmer aufräumen", assigneeId = child.memberId, points = 5)
        client.postJson("$base/sync/push", PushRequest(listOf(PushChange(id, RecordTypes.TASK, FamilyJson.encodeToJsonElement(task)))), parent.accessToken)

        val cheat = client.postJson("$base/sync/push", PushRequest(listOf(PushChange(id, RecordTypes.TASK, FamilyJson.encodeToJsonElement(task.copy(points = 100))))), child.accessToken).body<PushResponse>()
        assertFalse(cheat.results.single().accepted)
        val done = client.postJson("$base/sync/push", PushRequest(listOf(PushChange(id, RecordTypes.TASK, FamilyJson.encodeToJsonElement(task.copy(doneAt = 5))))), child.accessToken).body<PushResponse>()
        assertTrue(done.results.single().accepted)
    }

    @Test
    fun removedMemberLosesAccess() = withServer { services, client ->
        val parent = setupFamily(services, client, requireApproval = false)
        val child = joinChild(client, parent)
        client.delete("$base/members/${child.memberId}") { bearerAuth(parent.accessToken) }
        assertEquals(HttpStatusCode.Unauthorized, client.get("$base/me") { bearerAuth(child.accessToken) }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.postJson("$base/auth/refresh", RefreshRequest(child.refreshToken)).status)
    }

    @Test
    fun secondDeviceForExistingMember() = withServer { services, client ->
        val parent = setupFamily(services, client, requireApproval = true)
        val inv = client.post("$base/invites") {
            contentType(ContentType.Application.Json); bearerAuth(parent.accessToken)
            setBody(InviteCreateRequest(Role.CHILD, 30, forMemberId = parent.memberId))
        }.body<InviteDto>()
        assertEquals(Role.PARENT, inv.role)
        // Ohne Namen, ohne Bestätigung: dasselbe Mitglied, neues Gerät
        val res = client.postJson("$base/auth/join", JoinRequest(inv.code!!, "", "#000000", "Tablet")).body<JoinResponse>()
        assertEquals(JoinStatus.APPROVED, res.status)
        val t = res.tokens!!
        assertEquals(parent.memberId, t.memberId)
        assertNotEquals(parent.deviceId, t.deviceId)
        assertEquals(1, client.get("$base/members") { bearerAuth(t.accessToken) }.body<List<MemberDto>>().size)
        // Beide Geräte bleiben gültig
        assertEquals(HttpStatusCode.OK, client.get("$base/me") { bearerAuth(parent.accessToken) }.status)
        // Code gilt nur einmal
        assertFalse(client.postJson("$base/auth/join", JoinRequest(inv.code!!, "", "#000000", "X")).status.isSuccess())
    }

    @Test
    fun gamesTabletSeesAndDoesOnlyGames() = withServer { services, client ->
        val parent = setupFamily(services, client, requireApproval = false)
        val child = joinChild(client, parent)
        fun push(token: String, vararg c: PushChange) =
            kotlinx.coroutines.runBlocking { client.postJson("$base/sync/push", PushRequest(c.toList()), token).body<PushResponse>() }
        val eventId = UUID.randomUUID().toString()
        val gameId = UUID.randomUUID().toString()
        val game = Games.new(GameKind.CONNECT4, listOf(parent.memberId, child.memberId), GameLevel.EASY, 1, parent.memberId)
        push(parent.accessToken, eventChange(eventId, EventData("Arzt", 1, 2)), PushChange(gameId, RecordTypes.GAME, FamilyJson.encodeToJsonElement(game)))

        // Nur für ein bestehendes Mitglied, nur durch Eltern
        assertEquals(HttpStatusCode.BadRequest, client.postJson("$base/invites", InviteCreateRequest(Role.CHILD, 30, gamesOnly = true), parent.accessToken).status)
        for (who in listOf(parent, child)) {
            val inv = client.postJson("$base/invites", InviteCreateRequest(Role.CHILD, 30, forMemberId = who.memberId, gamesOnly = true), parent.accessToken).body<InviteDto>()
            assertTrue(inv.gamesOnly)
            val first = client.postJson("$base/auth/join", JoinRequest(inv.code!!, "", "#000000", "Spieletablet")).body<JoinResponse>().tokens!!
            assertTrue(first.gamesOnly)
            assertEquals(who.memberId, first.memberId)
            // Die Begrenzung bleibt auch nach dem Erneuern der Anmeldung
            val tab = client.postJson("$base/auth/refresh", RefreshRequest(first.refreshToken)).body<TokenResponse>()
            assertTrue(tab.gamesOnly)
            val me = client.get("$base/me") { bearerAuth(tab.accessToken) }.body<MeResponse>()
            assertTrue(me.gamesOnly)
            assertEquals(setOf(Module.GAMES), me.permissions.filterValues { it != PermissionLevel.NONE }.keys)
            assertEquals(PermissionLevel.WRITE, me.permissions[Module.GAMES])
            // Abgleich: nur das Spiel, kein Termin
            val seen = client.get("$base/sync/pull?since=0") { bearerAuth(tab.accessToken) }.body<PullResponse>().records
            assertTrue(seen.any { it.id == gameId })
            assertTrue(seen.none { it.id == eventId })
            assertTrue(seen.all { RecordTypes.all[it.type]!!.module == Module.GAMES })
            val denied = push(tab.accessToken, eventChange(UUID.randomUUID().toString(), EventData("X", 1, 2)), PushChange(eventId, RecordTypes.EVENT, null, true))
            assertTrue(denied.results.none { it.accepted })
            // Neues Spiel ja – im Namen des Mitglieds
            val own = Games.new(GameKind.CONNECT4, listOf(who.memberId, Board.CPU), GameLevel.EASY, 1, who.memberId)
            assertTrue(push(tab.accessToken, PushChange(UUID.randomUUID().toString(), RecordTypes.GAME, FamilyJson.encodeToJsonElement(own))).results.single().accepted)
            // Alles andere ist gesperrt, auch für das Tablet eines Elternteils
            for (path in listOf("notifications", "location/latest", "devices", "invites", "infoscreen/view", "smarthome", "admin/health", "members/${parent.memberId}/permissions", "location/settings"))
                assertEquals(HttpStatusCode.Forbidden, client.get("$base/$path") { bearerAuth(tab.accessToken) }.status, path)
            assertEquals(HttpStatusCode.Forbidden, client.postJson("$base/invites", InviteCreateRequest(Role.PARENT, 30), tab.accessToken).status)
            // Fremde Geräte abmelden geht nicht, sich selbst schon
            assertEquals(HttpStatusCode.Forbidden, client.delete("$base/devices/${who.deviceId}") { bearerAuth(tab.accessToken) }.status)
            assertTrue(client.get("$base/devices") { bearerAuth(parent.accessToken) }.body<List<DeviceDto>>().single { it.id == tab.deviceId }.gamesOnly)
            assertTrue(client.delete("$base/devices/${tab.deviceId}") { bearerAuth(tab.accessToken) }.status.isSuccess())
            assertEquals(HttpStatusCode.Unauthorized, client.get("$base/me") { bearerAuth(tab.accessToken) }.status)
            assertEquals(HttpStatusCode.OK, client.get("$base/me") { bearerAuth(who.accessToken) }.status)
        }
    }

    @Test
    fun appUpdateFromServer() = withServer { services, client ->
        val parent = setupFamily(services, client, requireApproval = false)
        // Ohne hinterlegte APK: kein Update
        assertEquals(HttpStatusCode.NoContent, client.get("$base/app/update") { bearerAuth(parent.accessToken) }.status)
        val dir = java.io.File(services.config.dataDir, "apk").apply { mkdirs() }
        java.io.File(dir, "app.apk").writeBytes(ByteArray(1234) { 1 })
        java.io.File(dir, "info.json").writeText("""{"versionName":"9.9.9","versionCode":99,"notes":"Neu"}""")
        val info = client.get("$base/app/update") { bearerAuth(parent.accessToken) }.body<AppUpdateInfo>()
        assertEquals(99, info.versionCode)
        assertEquals(1234L, info.size)
        val apk = client.get("$base/app/update/apk") { bearerAuth(parent.accessToken) }
        assertEquals(HttpStatusCode.OK, apk.status)
        assertEquals(1234, apk.body<ByteArray>().size)
        // Ohne Anmeldung gibt es nichts
        assertEquals(HttpStatusCode.Unauthorized, client.get("$base/app/update/apk").status)
    }

    @Test
    fun infoscreenIsOwnDeviceType() = withServer { services, client ->
        val parent = setupFamily(services, client, requireApproval = true)
        val inv = client.postJson("$base/invites", InviteCreateRequest(Role.DEVICE, 60, prefillName = "Flur"), parent.accessToken).body<InviteDto>()
        // Kein Name nötig, keine Bestätigung, Name vom Elternteil
        val res = client.postJson("$base/auth/join", JoinRequest(inv.code!!, "", "#000000", "Tablet")).body<JoinResponse>()
        assertEquals(JoinStatus.APPROVED, res.status)
        val dev = res.tokens!!
        val me = client.get("$base/me") { bearerAuth(dev.accessToken) }.body<MeResponse>()
        assertEquals(Role.DEVICE, me.member.role)
        assertEquals("Flur", me.member.name)
        assertEquals(PermissionLevel.READ, me.permissions[Module.CALENDAR])
        assertEquals(PermissionLevel.NONE, me.permissions[Module.CHAT])
        // Alte Apps (ohne Versionsangabe) bekommen den Infoscreen nicht in der Mitgliederliste, neue schon
        assertEquals(1, client.get("$base/members") { bearerAuth(parent.accessToken) }.body<List<MemberDto>>().size)
        val withNew = client.get("$base/members") { bearerAuth(parent.accessToken); header("X-Fp-App", "14") }.body<List<MemberDto>>()
        assertEquals(listOf(Role.PARENT, Role.DEVICE), withNew.map { it.role })
        // Darf nichts ändern
        val denied = client.postJson("$base/sync/push", PushRequest(listOf(eventChange(UUID.randomUUID().toString(), EventData("X", 1, 2)))), dev.accessToken).body<PushResponse>()
        assertFalse(denied.results.single().accepted)
        // Teilt keinen Standort
        val loc = client.postJson("$base/location", LocationReport(listOf(LocationPoint(50.0, 8.0, 10f, 80, false, 1_000L))), dev.accessToken).body<LocationReportResponse>()
        assertFalse(loc.sharing)
        // Keine Beitrittsanfrage entstanden
        assertTrue(client.get("$base/join-requests") { bearerAuth(parent.accessToken) }.body<List<JoinRequestDto>>().isEmpty())
        // 0.16.2: Fernbefehle – nur Eltern, nur an Infoscreens, nur bekannte Befehle
        assertEquals(HttpStatusCode.OK, client.post("$base/devices/${me.member.id}/start") { bearerAuth(parent.accessToken) }.status)
        assertEquals(HttpStatusCode.OK, client.post("$base/devices/${me.member.id}/update") { bearerAuth(parent.accessToken) }.status)
        val inbox = client.get("$base/notifications") { bearerAuth(dev.accessToken) }.body<NotificationList>()
        assertEquals(setOf("START", "UPDATE"), inbox.items.mapNotNull { DeviceCommands.parse(it.deepLink) }.toSet())
        // 0.19.7: Display aus/an – auch der Infoscreen im Browser erfährt davon
        assertEquals(false, client.get("$base/infoscreen/view") { bearerAuth(dev.accessToken) }.body<InfoscreenView>().screenOff)
        Thread.sleep(5)
        assertEquals(HttpStatusCode.OK, client.post("$base/devices/${me.member.id}/screen_off") { bearerAuth(parent.accessToken) }.status)
        assertEquals(true, client.get("$base/infoscreen/view") { bearerAuth(dev.accessToken) }.body<InfoscreenView>().screenOff)
        assertEquals(HttpStatusCode.Forbidden, client.post("$base/devices/${me.member.id}/screen_on") { bearerAuth(dev.accessToken) }.status)
        // 0.20.0: Status mit Adresse im Heimnetz – nur Eltern sehen ihn, nur Infoscreens melden ihn
        assertEquals(HttpStatusCode.Forbidden, client.get("$base/infoscreens/status") { bearerAuth(dev.accessToken) }.status)
        assertEquals(true, client.get("$base/infoscreens/status") { bearerAuth(parent.accessToken) }.body<List<InfoscreenStatus>>().single().connected) // wie im Browser: gerade erst gemeldet
        suspend fun report(token: String, ip: String) = client.put("$base/devices/me/status") { bearerAuth(token); contentType(ContentType.Application.Json); setBody(DeviceStatusReport(ip, "0.20.0")) }.status
        assertEquals(HttpStatusCode.Forbidden, report(parent.accessToken, "192.168.1.5"))
        assertEquals(HttpStatusCode.NoContent, report(dev.accessToken, "192.168.1.5"))
        val st = client.get("$base/infoscreens/status") { bearerAuth(parent.accessToken) }.body<List<InfoscreenStatus>>().single()
        assertEquals(me.member.id, st.memberId); assertEquals("192.168.1.5", st.ip); assertEquals("0.20.0", st.version)
        assertFalse(st.connected) // die App gilt nur mit offener Live-Verbindung als verbunden
        report(dev.accessToken, "8.8.8.8")
        assertEquals(null, client.get("$base/infoscreens/status") { bearerAuth(parent.accessToken) }.body<List<InfoscreenStatus>>().single().ip)
        // 0.19.10: Fixierung lösen – nur Eltern; ändert nichts am Display-Zustand
        assertEquals(HttpStatusCode.OK, client.post("$base/devices/${me.member.id}/unlock") { bearerAuth(parent.accessToken) }.status)
        assertEquals(HttpStatusCode.OK, client.post("$base/devices/${me.member.id}/lock") { bearerAuth(parent.accessToken) }.status)
        assertEquals(HttpStatusCode.Forbidden, client.post("$base/devices/${me.member.id}/unlock") { bearerAuth(dev.accessToken) }.status)
        assertEquals(true, client.get("$base/infoscreen/view") { bearerAuth(dev.accessToken) }.body<InfoscreenView>().screenOff)
        assertEquals(HttpStatusCode.BadRequest, client.post("$base/devices/${me.member.id}/wipe") { bearerAuth(parent.accessToken) }.status)
        assertEquals(HttpStatusCode.Forbidden, client.post("$base/devices/${me.member.id}/start") { bearerAuth(dev.accessToken) }.status)
        val parentId = client.get("$base/me") { bearerAuth(parent.accessToken) }.body<MeResponse>().member.id
        assertEquals(HttpStatusCode.NotFound, client.post("$base/devices/$parentId/start") { bearerAuth(parent.accessToken) }.status)
    }

    @Test
    fun infoscreenRightsFollowCards() = withServer { services, client ->
        val parent = setupFamily(services, client, requireApproval = false)
        val inv = client.postJson("$base/invites", InviteCreateRequest(Role.DEVICE, 60, prefillName = "Küche"), parent.accessToken).body<InviteDto>()
        val dev = client.postJson("$base/auth/join", JoinRequest(inv.code!!, "", "#000000", "Tablet")).body<JoinResponse>().tokens!!
        fun push(token: String, vararg c: PushChange) =
            kotlinx.coroutines.runBlocking { client.postJson("$base/sync/push", PushRequest(c.toList()), token).body<PushResponse>() }
        val taskId = UUID.randomUUID().toString()
        val itemId = UUID.randomUUID().toString()
        push(parent.accessToken,
            PushChange(taskId, RecordTypes.TASK, FamilyJson.encodeToJsonElement(TaskData("Müll rausbringen", assigneeId = parent.memberId))),
            PushChange(itemId, RecordTypes.SHOPPING_ITEM, FamilyJson.encodeToJsonElement(ShoppingItemData("Milch"))))
        // Ohne Erlaubnis: nur lesen
        assertFalse(push(dev.accessToken, PushChange(taskId, RecordTypes.TASK, FamilyJson.encodeToJsonElement(TaskData("Müll rausbringen", assigneeId = parent.memberId, doneAt = 5)))).results.single().accepted)

        // Eltern erlauben Abhaken und Ergänzen
        val layout = HomeLayoutData(dev.memberId, order = listOf("info:tasks", "info:shopping"),
            info = InfoscreenConfig(cards = mapOf("tasks" to InfoCardOptions(interact = true), "shopping" to InfoCardOptions(interact = true))))
        assertTrue(push(parent.accessToken, PushChange(HomeLayoutData.idFor(dev.memberId), RecordTypes.HOME_LAYOUT, FamilyJson.encodeToJsonElement(layout))).results.single().accepted)
        val perms = client.get("$base/me") { bearerAuth(dev.accessToken) }.body<MeResponse>().permissions
        assertEquals(PermissionLevel.WRITE, perms[Module.TASKS])
        assertEquals(PermissionLevel.NONE, perms[Module.CALLS])

        // Abhaken geht, Punkte gehören der zugewiesenen Person
        assertTrue(push(dev.accessToken, PushChange(taskId, RecordTypes.TASK, FamilyJson.encodeToJsonElement(TaskData("Müll rausbringen", assigneeId = parent.memberId, doneAt = 5)))).results.single().accepted)
        val pulled = client.get("$base/sync/pull?since=0") { bearerAuth(parent.accessToken) }.body<PullResponse>()
        assertEquals(parent.memberId, FamilyJson.decodeFromJsonElement(TaskData.serializer(), pulled.records.first { it.id == taskId }.data!!).doneBy)
        // Umbenennen nicht
        assertFalse(push(dev.accessToken, PushChange(taskId, RecordTypes.TASK, FamilyJson.encodeToJsonElement(TaskData("Anders", assigneeId = parent.memberId)))).results.single().accepted)
        // Einkaufsliste: ergänzen und abhaken ja, ändern und löschen nein
        assertTrue(push(dev.accessToken, PushChange(UUID.randomUUID().toString(), RecordTypes.SHOPPING_ITEM, FamilyJson.encodeToJsonElement(ShoppingItemData("Brot")))).results.single().accepted)
        assertTrue(push(dev.accessToken, PushChange(itemId, RecordTypes.SHOPPING_ITEM, FamilyJson.encodeToJsonElement(ShoppingItemData("Milch", checked = true)))).results.single().accepted)
        assertFalse(push(dev.accessToken, PushChange(itemId, RecordTypes.SHOPPING_ITEM, FamilyJson.encodeToJsonElement(ShoppingItemData("Bier")))).results.single().accepted)
        assertFalse(push(dev.accessToken, PushChange(itemId, RecordTypes.SHOPPING_ITEM, null)).results.single().accepted)
    }

    @Test
    fun infoscreenSeesParentLocationUnlessDisabled() = withServer { services, client ->
        val parent = setupFamily(services, client, requireApproval = false)
        val inv = client.postJson("$base/invites", InviteCreateRequest(Role.DEVICE, 60, prefillName = "Flur"), parent.accessToken).body<InviteDto>()
        val dev = client.postJson("$base/auth/join", JoinRequest(inv.code!!, "", "#000000", "Tablet")).body<JoinResponse>().tokens!!
        val layout = HomeLayoutData(dev.memberId, order = listOf("info:map"), info = InfoscreenConfig(cards = mapOf("map" to InfoCardOptions())))
        client.postJson("$base/sync/push", PushRequest(listOf(PushChange(HomeLayoutData.idFor(dev.memberId), RecordTypes.HOME_LAYOUT,
            FamilyJson.encodeToJsonElement(layout)))), parent.accessToken).body<PushResponse>()
        client.postJson("$base/location", LocationReport(listOf(LocationPoint(50.0, 11.0, 10f, 80, false, services.clock.now()))), parent.accessToken)
            .body<LocationReportResponse>()
        // Kinder dürfen den Standort nicht sehen, der Infoscreen schon (Standard)
        val seen = client.get("$base/location/latest") { bearerAuth(dev.accessToken) }.body<List<MemberLocation>>()
        assertTrue(seen.any { it.memberId == parent.memberId })
        // Elternteil schaltet „Auf Infoscreens zeigen“ aus
        client.put("$base/location/settings/${parent.memberId}") {
            bearerAuth(parent.accessToken); contentType(ContentType.Application.Json); setBody(UpdateLocationSettings(visibleOnInfoscreen = false))
        }.body<LocationSettingsDto>()
        val after = client.get("$base/location/latest") { bearerAuth(dev.accessToken) }.body<List<MemberLocation>>()
        assertFalse(after.any { it.memberId == parent.memberId })
    }

    @Test
    fun importedCalendarReachesSecondParent() = withServer { services, client ->
        val papa = setupFamily(services, client, requireApproval = false)
        // Großer Import: 1100 Termine in Paketen zu 400 (wie die App)
        val start = 1_800_000_000_000L
        val changes = (0 until 1100).map { i ->
            eventChange(UUID.randomUUID().toString(), EventData("Import $i", start + i * 3_600_000L, start + i * 3_600_000L + 1_800_000L,
                memberIds = listOf(papa.memberId), sourceId = "device:1", externalEventId = "$i", childVisibility = ChildVisibility.HIDDEN))
        }
        changes.chunked(400).forEach { chunk ->
            val res = client.postJson("$base/sync/push", PushRequest(chunk), papa.accessToken).body<PushResponse>()
            assertTrue(res.results.all { it.accepted })
        }
        // Mama kommt danach als Elternteil dazu und lädt alles
        val inv = invite(client, papa, Role.PARENT)
        val mama = client.postJson("$base/auth/join", JoinRequest(inv.code!!, "Mama", "#C2185B", "Handy")).body<JoinResponse>().tokens!!
        var since = 0L
        val seen = mutableSetOf<String>()
        do {
            val page = client.get("$base/sync/pull?since=$since") { bearerAuth(mama.accessToken) }.body<PullResponse>()
            page.records.filter { it.type == RecordTypes.EVENT && !it.deleted }.forEach { seen += it.id }
            since = page.latestSeq
        } while (page.hasMore)
        assertEquals(1100, seen.size)
    }

    @Test
    fun browserInfoscreenShowsViewForDevice() = withServer { services, client ->
        val parent = setupFamily(services, client, requireApproval = false)
        // Infoscreen anlegen, Kacheln festlegen
        val inv = client.postJson("$base/invites", InviteCreateRequest(Role.DEVICE, 60, prefillName = "Büro"), parent.accessToken).body<InviteDto>()
        val tablet = client.postJson("$base/auth/join", JoinRequest(inv.code!!, "", "#000000", "Tablet")).body<JoinResponse>().tokens!!
        val layout = HomeLayoutData(tablet.memberId, order = listOf("info:clock", "info:today", "info:tasks", "info:shopping", "info:calls"),
            info = InfoscreenConfig(title = "Büro", headerColor = 0xFFFFFFFF))
        val start = services.clock.now() + 3_600_000
        val changes = listOf(
            PushChange(HomeLayoutData.idFor(tablet.memberId), RecordTypes.HOME_LAYOUT, FamilyJson.encodeToJsonElement(layout)),
            PushChange(UUID.randomUUID().toString(), RecordTypes.TASK, FamilyJson.encodeToJsonElement(TaskData("Müll <b>raus</b>", assigneeId = parent.memberId))),
            PushChange(UUID.randomUUID().toString(), RecordTypes.SHOPPING_ITEM, FamilyJson.encodeToJsonElement(ShoppingItemData("Milch"))),
        )
        assertTrue(client.postJson("$base/sync/push", PushRequest(changes), parent.accessToken).body<PushResponse>().results.all { it.accepted })

        // PC im Browser: weiteres Gerät desselben Infoscreens
        val pcInv = client.postJson("$base/invites", InviteCreateRequest(Role.DEVICE, 60, forMemberId = tablet.memberId), parent.accessToken).body<InviteDto>()
        val pc = client.postJson("$base/auth/join", JoinRequest(pcInv.code!!, "", "#607D8B", "Browser")).body<JoinResponse>().tokens!!
        assertEquals(tablet.memberId, pc.memberId)

        val view = client.get("$base/infoscreen/view") { bearerAuth(pc.accessToken) }.body<InfoscreenView>()
        assertEquals("Büro", view.title)
        assertTrue(view.showClock)
        assertEquals(listOf("today", "tasks", "shopping"), view.cards.take(3))
        assertTrue("calls" in view.cards) // Anruf-Kachel gibt es auch im Browser
        assertTrue(parent.memberId in view.callTargets)
        assertFalse("clock" in view.cards)
        assertFalse(view.canCheckTasks)
        assertEquals("https://tiles.openfreemap.org/styles/liberty", view.mapStyle)

        // Ohne „Bedienen erlaubt“ darf der Browser nichts abhaken
        val shopId = view.shopping.single().id
        assertEquals(HttpStatusCode.Forbidden, client.post("$base/infoscreen/shopping/$shopId/check") { bearerAuth(pc.accessToken) }.status)

        // Eltern erlauben „Bedienen“ für die Einkaufsliste
        val layout2 = layout.copy(info = layout.info!!.copy(cards = mapOf("shopping" to InfoCardOptions(interact = true))))
        assertTrue(client.postJson("$base/sync/push", PushRequest(listOf(PushChange(HomeLayoutData.idFor(tablet.memberId), RecordTypes.HOME_LAYOUT,
            FamilyJson.encodeToJsonElement(layout2)))), parent.accessToken).body<PushResponse>().results.single().accepted)
        val view2 = client.get("$base/infoscreen/view") { bearerAuth(pc.accessToken) }.body<InfoscreenView>()
        assertTrue(view2.canEditShopping)
        assertEquals(HttpStatusCode.NoContent, client.post("$base/infoscreen/shopping/$shopId/check") { bearerAuth(pc.accessToken) }.status)
        assertEquals(HttpStatusCode.NoContent, client.postJson("$base/infoscreen/shopping", WebAddShopping("Brot"), pc.accessToken).status)
        assertEquals(listOf("Brot"), client.get("$base/infoscreen/view") { bearerAuth(pc.accessToken) }.body<InfoscreenView>().shopping.map { it.name })
        // Aufgaben bleiben gesperrt (kein Schreibrecht, kein Bedienen)
        val taskId = view.tasks.single().id
        assertEquals(HttpStatusCode.Forbidden, client.post("$base/infoscreen/tasks/$taskId/check") { bearerAuth(pc.accessToken) }.status)
        // Anruf aus dem Browser starten
        assertEquals(HttpStatusCode.OK, client.postJson("$base/calls", StartCallRequest(parent.memberId), pc.accessToken).status)
        assertEquals("Müll <b>raus</b>", view.tasks.single().title)
        assertEquals("Milch", view.shopping.single().name)
        assertEquals(0xFFFFFFFF, view.config.headerColor)
        assertTrue(view.members.any { it.id == parent.memberId })
        assertFalse(view.members.any { it.id == tablet.memberId })

        // Nur Infoscreens dürfen die Ansicht abrufen
        assertEquals(HttpStatusCode.Forbidden, client.get("$base/infoscreen/view") { bearerAuth(parent.accessToken) }.status)

        // Die Seite selbst wird ohne Anmeldung ausgeliefert, mit strengen Sicherheitsregeln
        val page = client.get("/infoscreen")
        assertEquals(HttpStatusCode.OK, page.status)
        assertTrue(page.bodyAsText().contains("/infoscreen/app.js"))
        assertTrue(page.headers["Content-Security-Policy"]!!.contains("script-src 'self'"))
        val js = client.get("/infoscreen/app.js")
        assertEquals(HttpStatusCode.OK, js.status)
        // Profilbilder: nie die Kurzform „background“ setzen, sonst geht background-size: cover verloren (0.12.1)
        assertFalse(js.bodyAsText().contains("a.style.background ="))
        assertEquals(HttpStatusCode.OK, client.get("/infoscreen/app.css").status)
        assertEquals(HttpStatusCode.OK, client.get("/infoscreen/maplibre.js").status)
        assertEquals(HttpStatusCode.OK, client.get("/infoscreen/maplibre-worker.js").status)
        assertTrue(page.headers["Permissions-Policy"]!!.contains("microphone=(self)"))
    }
}
