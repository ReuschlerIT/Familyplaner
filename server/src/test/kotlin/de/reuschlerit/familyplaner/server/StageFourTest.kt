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
import kotlinx.serialization.KSerializer
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlin.test.*

/** Etappe 4: Benachrichtigungen, Standort, Sicherheitszonen, SOS, Hintergrundprüfungen. */
class StageFourTest {
    private val base = ApiInfo.BASE_PATH

    // Schule in Erfurt und ein Punkt ca. 1 km entfernt
    private val schoolLat = 50.9787
    private val schoolLon = 11.0328
    private val awayLat = 50.9877
    private val awayLon = 11.0328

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

    private suspend fun HttpClient.putJson(path: String, body: Any, token: String): HttpResponse = put(path) {
        contentType(ContentType.Application.Json); bearerAuth(token); setBody(body)
    }

    private suspend fun <T> Ctx.push(token: String, type: String, ser: KSerializer<T>, data: T, id: String = UUID.randomUUID().toString()): PushResult =
        client.postJson("$base/sync/push", PushRequest(listOf(PushChange(id, type, FamilyJson.encodeToJsonElement(ser, data)))), token)
            .body<PushResponse>().results.single()

    private suspend fun Ctx.report(token: String, lat: Double, lon: Double, battery: Int? = 80, at: Long = services.clock.now()): LocationReportResponse =
        client.postJson("$base/location", LocationReport(listOf(LocationPoint(lat, lon, 10f, battery, false, at))), token).body()

    private suspend fun Ctx.inbox(token: String): NotificationList = client.get("$base/notifications") { bearerAuth(token) }.body()

    @Test
    fun locationVisibilityFollowsFamilyRules() = withFamily { c ->
        assertTrue(c.report(c.lena.accessToken, schoolLat, schoolLon).sharing)
        c.report(c.max.accessToken, awayLat, awayLon)
        c.report(c.parent.accessToken, awayLat, awayLon)

        val forParent = c.client.get("$base/location/latest") { bearerAuth(c.parent.accessToken) }.body<List<MemberLocation>>()
        assertEquals(3, forParent.size)
        // Kinder sehen sich und Geschwister, Eltern aber erst nach deren Freigabe.
        val forLena = c.client.get("$base/location/latest") { bearerAuth(c.lena.accessToken) }.body<List<MemberLocation>>()
        assertEquals(setOf(c.lena.memberId, c.max.memberId), forLena.map { it.memberId }.toSet())
        c.client.putJson("$base/location/settings/${c.parent.memberId}", UpdateLocationSettings(visibleToChildren = true), c.parent.accessToken)
        val after = c.client.get("$base/location/latest") { bearerAuth(c.lena.accessToken) }.body<List<MemberLocation>>()
        assertTrue(after.any { it.memberId == c.parent.memberId })

        // Kinder können ihre Freigabe nicht selbst abschalten; Eltern schon.
        assertEquals(HttpStatusCode.Forbidden, c.client.putJson("$base/location/settings/${c.lena.memberId}", UpdateLocationSettings(sharing = false), c.lena.accessToken).status)
        // Ein Elternteil kann nicht für das andere entscheiden – und nicht für sich als Kind.
        assertEquals(HttpStatusCode.OK, c.client.putJson("$base/location/settings/${c.lena.memberId}", UpdateLocationSettings(sharing = false), c.parent.accessToken).status)
        assertFalse(c.report(c.lena.accessToken, schoolLat, schoolLon).sharing)
        val hidden = c.client.get("$base/location/latest") { bearerAuth(c.parent.accessToken) }.body<List<MemberLocation>>()
        assertTrue(hidden.none { it.memberId == c.lena.memberId })
    }

    /** 0.23.0: Elternstandort verbergen, solange das Kind in einer Zone ist, oder nach festem Rhythmus. */
    @Test
    fun parentHidesLocationByZoneAndSchedule() = withFamily { c ->
        val url = "$base/location/settings/${c.parent.memberId}"; val zone = UUID.randomUUID().toString(); val t0 = c.services.clock.now()
        suspend fun sees(token: String) = c.client.get("$base/location/latest") { bearerAuth(token) }.body<List<MemberLocation>>().any { it.memberId == c.parent.memberId }
        suspend fun hide(h: LocationHide) = c.client.putJson(url, UpdateLocationSettings(visibleToChildren = true, hide = h), c.parent.accessToken)
        c.push(c.parent.accessToken, RecordTypes.ZONE, ZoneData.serializer(), ZoneData("Schule", schoolLat, schoolLon, 200), zone)
        c.report(c.parent.accessToken, awayLat, awayLon)
        c.report(c.lena.accessToken, awayLat, awayLon, at = t0 - 60_000); c.report(c.max.accessToken, awayLat, awayLon, at = t0 - 60_000)

        assertEquals(HttpStatusCode.OK, hide(LocationHide(zones = listOf(HideZoneRule(zone)))).status)
        assertTrue(sees(c.lena.accessToken))
        c.report(c.lena.accessToken, schoolLat, schoolLon, at = t0 - 30_000)   // Lena betritt die Zone
        assertFalse(sees(c.lena.accessToken)); assertTrue(sees(c.max.accessToken)); assertTrue(sees(c.parent.accessToken))
        val mine = c.client.get("$base/location/settings") { bearerAuth(c.parent.accessToken) }.body<List<LocationSettingsDto>>().first { it.memberId == c.parent.memberId }
        assertEquals(listOf(c.lena.memberId), mine.hiddenFor); assertEquals(zone, mine.hide.zones.single().zoneId)
        c.report(c.lena.accessToken, awayLat, awayLon, at = t0)                 // und verlässt sie wieder
        assertTrue(sees(c.lena.accessToken))

        // außerhalb der Zone verbergen, nur für Max
        hide(LocationHide(zones = listOf(HideZoneRule(zone, whenInside = false, children = listOf(c.max.memberId)))))
        assertTrue(sees(c.lena.accessToken)); assertFalse(sees(c.max.accessToken))

        // Rhythmus: läuft gerade / erst nächste Woche; andere Änderungen lassen die Regeln stehen
        val today = java.time.Instant.ofEpochMilli(t0).atZone(java.time.ZoneId.of("Europe/Berlin")).toLocalDate()
        hide(LocationHide(schedules = listOf(HideSchedule(today.minusDays(1).toString(), 0, 3, 0, 2))))
        assertFalse(sees(c.lena.accessToken))
        c.client.putJson(url, UpdateLocationSettings(visibleOnInfoscreen = false), c.parent.accessToken)
        assertFalse(sees(c.lena.accessToken))
        hide(LocationHide(schedules = listOf(HideSchedule(today.plusDays(7).toString(), 0, 3, 0, 2))))
        assertTrue(sees(c.lena.accessToken))
        assertEquals(HttpStatusCode.BadRequest, hide(LocationHide(schedules = listOf(HideSchedule("x", 0, 3, 0, 2)))).status)
        assertEquals(HttpStatusCode.Forbidden, c.client.putJson(url, UpdateLocationSettings(hide = LocationHide()), c.lena.accessToken).status)
    }

    @Test
    fun childrenSeeOnlyTheirOwnHistory() = withFamily { c ->
        val now = c.services.clock.now()
        c.report(c.lena.accessToken, schoolLat, schoolLon, at = now - 60_000)
        c.report(c.lena.accessToken, awayLat, awayLon, at = now)
        c.report(c.max.accessToken, awayLat, awayLon)
        val range = "from=${now - 3_600_000}&to=${now + 60_000}"
        val own = c.client.get("$base/location/history/${c.lena.memberId}?$range") { bearerAuth(c.lena.accessToken) }.body<LocationHistory>()
        assertEquals(2, own.points.size)
        assertEquals(HttpStatusCode.Forbidden, c.client.get("$base/location/history/${c.max.memberId}?$range") { bearerAuth(c.lena.accessToken) }.status)
        assertEquals(HttpStatusCode.OK, c.client.get("$base/location/history/${c.lena.memberId}?$range") { bearerAuth(c.parent.accessToken) }.status)
    }

    @Test
    fun leavingAZoneNotifiesParents() = withFamily { c ->
        val zone = ZoneData("Schule", schoolLat, schoolLon, 200, rules = mapOf(c.lena.memberId to ZoneRule(enter = true, exit = true)))
        // Nur Eltern legen Zonen an.
        assertFalse(c.push(c.lena.accessToken, RecordTypes.ZONE, ZoneData.serializer(), zone).accepted)
        val zoneId = UUID.randomUUID().toString()
        assertTrue(c.push(c.parent.accessToken, RecordTypes.ZONE, ZoneData.serializer(), zone, zoneId).accepted)

        val t0 = c.services.clock.now()
        c.report(c.lena.accessToken, schoolLat, schoolLon, at = t0)            // erster Zustand: keine Meldung
        assertTrue(c.inbox(c.parent.accessToken).items.none { it.kind == NotificationKind.ZONE })
        val latest = c.client.get("$base/location/latest") { bearerAuth(c.parent.accessToken) }.body<List<MemberLocation>>()
        assertEquals("Schule", latest.first { it.memberId == c.lena.memberId }.zoneName)

        c.report(c.lena.accessToken, awayLat, awayLon, at = t0 + 60_000)      // verlassen
        val zoneNote = c.inbox(c.parent.accessToken).items.single { it.kind == NotificationKind.ZONE }
        assertEquals("Lena hat die Zone „Schule“ verlassen", zoneNote.title)
        assertEquals("familyplaner://open/map/${c.lena.memberId}", zoneNote.deepLink)
        // Kinder bekommen keine Zonen-Meldungen.
        assertTrue(c.inbox(c.max.accessToken).items.none { it.kind == NotificationKind.ZONE })

        // Ereignis erscheint im Verlauf.
        val h = c.client.get("$base/location/history/${c.lena.memberId}?from=${t0 - 1000}&to=${t0 + 120_000}") { bearerAuth(c.parent.accessToken) }.body<LocationHistory>()
        assertEquals(listOf(ZoneEventKind.EXIT), h.events.map { it.kind })
    }

    @Test
    fun sosReachesParentsEvenWhenPaused() = withFamily { c ->
        val prefs = NotificationPrefs(pausedUntil = c.services.clock.now() + 3_600_000)
        c.client.putJson("$base/notifications/prefs/${c.parent.memberId}", prefs, c.parent.accessToken)

        // Normale Nachricht kommt während der Pause nicht an …
        c.push(c.lena.accessToken, RecordTypes.CHAT_MESSAGE, ChatMessageData.serializer(), ChatMessageData(c.lena.familyId, "Hallo"))
        assertTrue(c.inbox(c.parent.accessToken).items.isEmpty())
        // … SOS schon.
        val sos = c.client.postJson("$base/sos", SosRequest(schoolLat, schoolLon, 15f, 12), c.lena.accessToken).body<SosResponse>()
        assertEquals(1, sos.notified)
        val note = c.inbox(c.parent.accessToken).items.single()
        assertEquals(NotificationKind.SOS, note.kind)
        assertEquals("🆘 SOS von Lena", note.title)
        assertTrue(note.text.contains("Akku 12 %"))
        assertFalse(note.silent)
        // SOS lässt sich nicht abschalten.
        c.client.putJson("$base/notifications/prefs/${c.parent.memberId}", NotificationPrefs(overrides = mapOf(NotificationKind.SOS to false)), c.parent.accessToken)
        assertTrue(c.client.get("$base/notifications/prefs/${c.parent.memberId}") { bearerAuth(c.parent.accessToken) }.body<NotificationPrefs>().overrides.isEmpty())
    }

    @Test
    fun chatNotificationsRespectPrivacyAndMuting() = withFamily { c ->
        // Einzelchat Papa ↔ Lena: Max erfährt nichts davon.
        val chatId = UUID.randomUUID().toString()
        c.push(c.parent.accessToken, RecordTypes.CHAT, ChatData.serializer(), ChatData(null, listOf(c.parent.memberId, c.lena.memberId), direct = true), chatId)
        c.push(c.lena.accessToken, RecordTypes.CHAT_MESSAGE, ChatMessageData.serializer(), ChatMessageData(chatId, "Kannst du mich abholen?"))
        val papa = c.inbox(c.parent.accessToken)
        assertEquals(NotificationKind.CHAT_DIRECT, papa.items.single().kind)
        assertEquals("Lena", papa.items.single().title)
        assertEquals("Kannst du mich abholen?", papa.items.single().text)
        assertEquals(1, papa.unread)
        assertTrue(c.inbox(c.max.accessToken).items.isEmpty())
        assertTrue(c.inbox(c.lena.accessToken).items.isEmpty()) // eigene Nachricht: keine Meldung

        // Familien-Chat: alle außer dem Absender; stummgeschaltet → nichts mehr.
        c.push(c.max.accessToken, RecordTypes.CHAT_MESSAGE, ChatMessageData.serializer(), ChatMessageData(c.max.familyId, "Essen ist fertig"))
        assertEquals("Max in Familie", c.inbox(c.lena.accessToken).items.single().title)
        c.client.putJson("$base/notifications/prefs/${c.lena.memberId}", NotificationPrefs(mutedChats = mapOf(c.lena.familyId to Long.MAX_VALUE)), c.lena.accessToken)
        c.push(c.max.accessToken, RecordTypes.CHAT_MESSAGE, ChatMessageData.serializer(), ChatMessageData(c.max.familyId, "Kommt ihr?"))
        assertEquals(1, c.inbox(c.lena.accessToken).items.size)

        // Gelesen über den Link – gilt für alle Geräte des Mitglieds.
        c.client.postJson("$base/notifications/read", MarkReadRequest(deepLink = "familyplaner://open/chat/$chatId"), c.parent.accessToken)
        assertEquals(2, c.inbox(c.parent.accessToken).unread) // nur noch die beiden Familien-Nachrichten
    }

    @Test
    fun eventNotificationsRespectChildVisibility() = withFamily { c ->
        val start = c.services.clock.now() + 86_400_000
        val ev = EventData(
            "Zahnarzt", start, start + 3_600_000, memberIds = listOf(c.lena.memberId, c.max.memberId),
            childVisibility = ChildVisibility.BUSY_ONLY, childVisibilityOverrides = mapOf(c.max.memberId to ChildVisibility.HIDDEN),
        )
        c.push(c.parent.accessToken, RecordTypes.EVENT, EventData.serializer(), ev)
        val lena = c.inbox(c.lena.accessToken).items.single()
        assertEquals("Neuer Termin", lena.title)
        assertTrue(lena.text.startsWith("Termin von Papa"), lena.text)
        assertFalse(lena.text.contains("Zahnarzt"))
        assertTrue(c.inbox(c.max.accessToken).items.isEmpty())
    }

    @Test
    fun monitorWarnsAboutSilenceAndMissingArrivalOnce() = withFamily { c ->
        val tz = ZoneId.of("Europe/Berlin")
        val now = c.services.clock.now()
        val local = Instant.ofEpochMilli(now).atZone(tz)
        val minute = local.hour * 60 + local.minute
        // Zone mit Ankunftszeit „jetzt“; Lena ist woanders.
        c.push(
            c.parent.accessToken, RecordTypes.ZONE, ZoneData.serializer(),
            ZoneData("Schule", schoolLat, schoolLon, 200, rules = mapOf(c.lena.memberId to ZoneRule()), arriveByMinute = minute),
        )
        c.report(c.lena.accessToken, awayLat, awayLon)
        c.services.locations.monitor()
        c.services.locations.monitor()
        val notArrived = c.inbox(c.parent.accessToken).items.filter { it.kind == NotificationKind.NOT_ARRIVED }
        assertEquals(1, notArrived.size)
        assertEquals("Lena ist noch nicht in „Schule“ angekommen", notArrived.single().title)

        // 31 Minuten Funkstille → genau eine Warnung.
        c.services.clock.offsetMillis = 31 * 60_000L
        c.services.locations.monitor()
        c.services.locations.monitor()
        val silent = c.inbox(c.parent.accessToken).items.filter { it.title.startsWith("Keine Standortmeldung") }
        assertEquals(1, silent.size)
        assertEquals("Keine Standortmeldung von Lena", silent.single().title)
    }

    @Test
    fun batteryWarningOnlyOnceUntilRecharged() = withFamily { c ->
        c.report(c.lena.accessToken, awayLat, awayLon, battery = 14)
        c.report(c.lena.accessToken, awayLat, awayLon, battery = 12)
        assertEquals(1, c.inbox(c.parent.accessToken).items.count { it.kind == NotificationKind.BATTERY_LOW })
        c.report(c.lena.accessToken, awayLat, awayLon, battery = 60)
        c.report(c.lena.accessToken, awayLat, awayLon, battery = 10)
        assertEquals(2, c.inbox(c.parent.accessToken).items.count { it.kind == NotificationKind.BATTERY_LOW })
    }

    @Test
    fun parentsCanLockChildPreferences() = withFamily { c ->
        val path = "$base/notifications/prefs/${c.lena.memberId}"
        assertEquals(HttpStatusCode.OK, c.client.putJson(path, NotificationPrefs(quietFrom = 1260, quietTo = 420), c.lena.accessToken).status)
        // Kind kann sich selbst nicht sperren; Eltern schon.
        assertFalse(c.client.get(path) { bearerAuth(c.lena.accessToken) }.body<NotificationPrefs>().lockedByParent)
        c.client.putJson(path, NotificationPrefs(quietFrom = 1200, quietTo = 420, lockedByParent = true), c.parent.accessToken)
        assertEquals(HttpStatusCode.Forbidden, c.client.putJson(path, NotificationPrefs(), c.lena.accessToken).status)
        // Geschwister dürfen fremde Einstellungen nicht lesen.
        assertEquals(HttpStatusCode.Forbidden, c.client.get(path) { bearerAuth(c.max.accessToken) }.status)
    }

    @Test
    fun placeResultsAreShortAndReadable() {
        val reverse = """{"name":"","display_name":"12, Domplatz, Altstadt, Erfurt, Thüringen, 99084, Deutschland",
            "address":{"house_number":"12","road":"Domplatz","suburb":"Altstadt","city":"Erfurt"}}"""
        assertEquals("Domplatz 12, Erfurt", PlaceService.parseReverse(reverse, 50.97, 11.02)!!.label)
        val search = """[{"lat":"50.97","lon":"11.02","display_name":"Domplatz, Altstadt, Erfurt, Thüringen, Deutschland"}]"""
        assertEquals("Domplatz, Altstadt, Erfurt", PlaceService.parseSearch(search).single().label)
    }
}
