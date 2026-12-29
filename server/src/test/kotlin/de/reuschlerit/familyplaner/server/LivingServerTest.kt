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

/** Version 0.10.0: Vorrat, Tagesablauf, Szenen, Server-Zustand, Müll-Wohnorte. */
class LivingServerTest {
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
    fun emptyPantryGoesToShoppingListAndBackWhenBought() = withFamily { c ->
        val id = UUID.randomUUID().toString()
        assertTrue(c.push(c.parent.accessToken, RecordTypes.PANTRY_ITEM, PantryItemData.serializer(), PantryItemData("Milch", quantity = 2, store = "Bäcker"), id).accepted)
        assertTrue(c.pulled(c.parent.accessToken, RecordTypes.SHOPPING_ITEM, ShoppingItemData.serializer()).isEmpty())
        // Leer → auf die Einkaufsliste (mit Laden)
        assertTrue(c.push(c.parent.accessToken, RecordTypes.PANTRY_ITEM, PantryItemData.serializer(), PantryItemData("Milch", quantity = 0, store = "Bäcker"), id).accepted)
        val (shopId, shop) = c.pulled(c.parent.accessToken, RecordTypes.SHOPPING_ITEM, ShoppingItemData.serializer()).entries.single().toPair()
        assertEquals("Milch", shop.name); assertEquals(id, shop.pantryId); assertEquals("Bäcker", shop.store)
        assertTrue(c.pulled(c.parent.accessToken, RecordTypes.PANTRY_ITEM, PantryItemData.serializer())[id]!!.onShoppingList)
        // Nicht doppelt
        assertTrue(c.push(c.parent.accessToken, RecordTypes.PANTRY_ITEM, PantryItemData.serializer(), PantryItemData("Milch", quantity = 0, onShoppingList = true), id).accepted)
        assertEquals(1, c.pulled(c.parent.accessToken, RecordTypes.SHOPPING_ITEM, ShoppingItemData.serializer()).size)
        // Im Laden abgehakt → wieder im Vorrat
        assertTrue(c.push(c.lena.accessToken, RecordTypes.SHOPPING_ITEM, ShoppingItemData.serializer(), shop.copy(checked = true), shopId).accepted)
        val after = c.pulled(c.parent.accessToken, RecordTypes.PANTRY_ITEM, PantryItemData.serializer())[id]!!
        assertEquals(1, after.quantity); assertFalse(after.onShoppingList)
    }

    @Test
    fun barcodeLookupUsesOwnPantryFirst() = withFamily { c ->
        var external = 0
        c.services.living.productLookup = { code -> external++; ProductInfo(code, "Haferflocken", "Marke", found = true) }
        val r = c.client.get("$base/pantry/lookup/4001234567890") { bearerAuth(c.parent.accessToken) }.body<ProductInfo>()
        assertEquals("Haferflocken", r.name); assertEquals(1, external)
        assertEquals(HttpStatusCode.BadRequest, c.client.get("$base/pantry/lookup/abc") { bearerAuth(c.parent.accessToken) }.status)
        assertTrue(c.push(c.parent.accessToken, RecordTypes.PANTRY_ITEM, PantryItemData.serializer(), PantryItemData("Unsere Nudeln", barcode = "4009876543210")).accepted)
        assertEquals("Unsere Nudeln", c.client.get("$base/pantry/lookup/4009876543210") { bearerAuth(c.parent.accessToken) }.body<ProductInfo>().name)
        assertEquals(1, external)
    }

    @Test
    fun childTicksOnlyOwnDayPlan() = withFamily { c ->
        val today = LocalDate.now(berlin)
        val steps = listOf(DayPlanStep("a", "Zähne putzen", "🪥"), DayPlanStep("b", "Anziehen", "👕"))
        val plan = DayPlanData(c.lena.memberId, "Morgens", steps = steps, days = (1..7).toList())
        val id = UUID.randomUUID().toString()
        // Nur Eltern legen Abläufe an
        assertFalse(c.push(c.lena.accessToken, RecordTypes.DAY_PLAN, DayPlanData.serializer(), plan).accepted)
        assertTrue(c.push(c.parent.accessToken, RecordTypes.DAY_PLAN, DayPlanData.serializer(), plan, id).accepted)
        // Lena hakt ab – und versucht, den Plan zu ändern
        val ticked = DayPlans.toggle(plan, today, "a").copy(title = "Nichts tun", steps = steps.take(1))
        assertTrue(c.push(c.lena.accessToken, RecordTypes.DAY_PLAN, DayPlanData.serializer(), ticked, id).accepted)
        val saved = c.pulled(c.parent.accessToken, RecordTypes.DAY_PLAN, DayPlanData.serializer())[id]!!
        assertEquals("Morgens", saved.title); assertEquals(2, saved.steps.size)
        assertEquals(setOf("a"), DayPlans.doneOn(saved, today))
        // Max darf Lenas Plan nicht abhaken
        assertFalse(c.push(c.max.accessToken, RecordTypes.DAY_PLAN, DayPlanData.serializer(), DayPlans.toggle(saved, today, "b"), id).accepted)
    }

    @Test
    fun scenesSwitchSeveralDevicesAndKidsOnlyWhenAllowed() = withFamily { c ->
        val calls = mutableListOf<String>()
        c.services.extras.haCall = { method, path, body -> calls += "$method $path ${body ?: ""}"; 200 to "[]" }
        val scene = SmartSceneData("Gute Nacht", "🌙", listOf(SmartAction("light.*", "off"), SmartAction("switch.tv", "off")))
        val id = UUID.randomUUID().toString()
        assertFalse(c.push(c.lena.accessToken, RecordTypes.SMART_SCENE, SmartSceneData.serializer(), scene).accepted)
        assertFalse(c.push(c.parent.accessToken, RecordTypes.SMART_SCENE, SmartSceneData.serializer(), scene.copy(actions = listOf(SmartAction("lock.*", "off")))).accepted)
        assertTrue(c.push(c.parent.accessToken, RecordTypes.SMART_SCENE, SmartSceneData.serializer(), scene, id).accepted)
        assertEquals(0, c.client.post("$base/smarthome/scenes/$id/run") { bearerAuth(c.parent.accessToken) }.body<SceneRunResult>().failed)
        assertTrue(calls.any { "light/turn_off" in it && "\"all\"" in it }, calls.toString())
        assertTrue(calls.any { "switch/turn_off" in it && "switch.tv" in it }, calls.toString())
        // Kinder nur, wenn freigegeben
        assertEquals(HttpStatusCode.Forbidden, c.client.post("$base/smarthome/scenes/$id/run") { bearerAuth(c.lena.accessToken) }.status)
    }

    @Test
    fun serverHealthOnlyForParents() = withFamily { c ->
        c.services.living.latestInfo = { AppUpdateInfo(versionCode = 999, versionName = "9.9.9") }
        assertEquals(HttpStatusCode.Forbidden, c.client.get("$base/admin/health") { bearerAuth(c.lena.accessToken) }.status)
        val h = c.client.get("$base/admin/health") { bearerAuth(c.parent.accessToken) }.body<ServerHealth>()
        assertEquals(ApiInfo.VERSION_NAME, h.version)
        assertTrue(h.updateAvailable)
        assertTrue(h.warnings.any { "Sicherung" in it }, h.warnings.toString())
    }

    /** 0.30.2: „Aktualisieren“ sucht sofort nach einer neuen Version, das regelmäßige Auffrischen nutzt den gemerkten Stand. */
    @Test
    fun healthChecksForNewVersionOnDemand() = withFamily { c ->
        suspend fun health(q: String = "") = c.client.get("$base/admin/health$q") { bearerAuth(c.parent.accessToken) }.body<ServerHealth>()
        c.services.living.latestInfo = null
        health("?check=1").let { assertEquals(VersionCheck.OFF, it.versionCheck); assertFalse(it.updateAvailable); assertEquals(null, it.latestCheckedAt) }
        var calls = 0
        var answer: AppUpdateInfo? = AppUpdateInfo(versionCode = 1, versionName = ApiInfo.VERSION_NAME)
        c.services.living.latestInfo = { calls++; answer }
        val first = health()
        assertEquals(VersionCheck.OK, first.versionCheck); assertFalse(first.updateAvailable); assertTrue(first.latestCheckedAt != null)
        answer = AppUpdateInfo(versionCode = 999, versionName = "9.9.9")
        assertFalse(health().updateAvailable); assertEquals(1, calls)
        assertTrue(health("?check=1").updateAvailable); assertEquals(2, calls)
        assertTrue(health().updateAvailable); assertEquals(2, calls)
        // Nicht erreichbar: gemeldet, die bekannte neue Version bleibt stehen
        answer = null
        health("?check=1").let { assertEquals(VersionCheck.FAILED, it.versionCheck); assertTrue(it.updateAvailable); assertEquals("9.9.9", it.latestVersion) }
        assertEquals(HttpStatusCode.Forbidden, c.client.get("$base/admin/health?check=1") { bearerAuth(c.lena.accessToken) }.status)
    }

    @Test
    fun wastePlacesImportSeparately() = withFamily { c ->
        val tomorrow = LocalDate.now(berlin).plusDays(1)
        val d = tomorrow.toString().replace("-", "")
        val ics = "BEGIN:VCALENDAR\nBEGIN:VEVENT\nDTSTART;VALUE=DATE:$d\nSUMMARY:Restmüll\nEND:VEVENT\nEND:VCALENDAR\n"
        val s = Waste.withPlace(WasteSettingsData(), WastePlace("oma", "Oma", memberIds = listOf(c.lena.memberId), responsible = mapOf(WasteKind.REST to c.lena.memberId)))
        assertTrue(c.push(c.parent.accessToken, RecordTypes.WASTE_SETTINGS, WasteSettingsData.serializer(), s, WasteSettingsData.ID).accepted)
        assertFalse(c.push(c.parent.accessToken, RecordTypes.WASTE_SETTINGS, WasteSettingsData.serializer(),
            Waste.withPlace(s, WastePlace("x", "X", "file:///etc/passwd")), WasteSettingsData.ID).accepted)
        assertEquals(1, c.client.post("$base/waste/import?place=oma") { bearerAuth(c.parent.accessToken); setBody(ics) }.body<WasteImportResult>().count)
        assertEquals(1, c.client.post("$base/waste/import") { bearerAuth(c.parent.accessToken); setBody(ics) }.body<WasteImportResult>().count)
        val pickups = c.pulled(c.parent.accessToken, RecordTypes.WASTE_PICKUP, WastePickupData.serializer()).values
        assertEquals(setOf(null, "oma"), pickups.map { it.placeId?.ifEmpty { null } }.toSet())

        c.setTime(tomorrow.minusDays(1).atTime(18, 30).atZone(berlin))
        runBlocking { c.services.extras.monitor(); c.services.extras.monitor() }
        val lenaN = c.inbox(c.lena.accessToken).items.filter { it.kind == NotificationKind.WASTE }
        assertTrue(lenaN.any { "Oma" in it.title || "Oma" in it.text }, lenaN.toString())
        assertFalse(c.inbox(c.max.accessToken).items.any { it.kind == NotificationKind.WASTE && ("Oma" in it.title || "Oma" in it.text) })
    }

    @Test
    fun ticketsForChildVisibleAndRemind() = withFamily { c ->
        val today = LocalDate.now(berlin)
        val id = UUID.randomUUID().toString()
        val (f, _) = Tickets.month(today)
        val t = CodeData(CodeKind.TICKET, "Deutschlandticket", "AQID", CodeFormat.AZTEC, holderId = c.lena.memberId, ticketType = "Deutschlandticket",
            validFrom = f, validTo = today.plusDays(1).toString(), binary = true, sharedWith = listOf("fremd"))
        assertTrue(c.push(c.parent.accessToken, RecordTypes.CODE, CodeData.serializer(), t, id).accepted)
        // Lena (Inhaberin) sieht ihr Ticket, Max nicht; fremde IDs werden entfernt
        val lenas = c.pulled(c.lena.accessToken, RecordTypes.CODE, CodeData.serializer())[id]!!
        assertEquals("AQID", lenas.value); assertTrue(lenas.binary); assertTrue(lenas.sharedWith.isEmpty())
        assertNull(c.pulled(c.max.accessToken, RecordTypes.CODE, CodeData.serializer())[id])
        // Lena darf es nicht ändern
        assertFalse(c.push(c.lena.accessToken, RecordTypes.CODE, CodeData.serializer(), t.copy(title = "x"), id).accepted)
        // Erinnerung am Vortag um 18 Uhr an Papa und Lena, nicht an Max – nur einmal
        c.setTime(today.atTime(18, 30).atZone(berlin))
        c.services.living.monitor(); c.services.living.monitor()
        assertEquals(1, c.inbox(c.lena.accessToken).items.count { it.kind == NotificationKind.TICKET })
        assertEquals(1, c.inbox(c.parent.accessToken).items.count { it.kind == NotificationKind.TICKET })
        assertFalse(c.inbox(c.max.accessToken).items.any { it.kind == NotificationKind.TICKET })
        // Bei anderen Arten werden Ticket-Felder verworfen
        val cardId = UUID.randomUUID().toString()
        assertTrue(c.push(c.parent.accessToken, RecordTypes.CODE, CodeData.serializer(), CodeData(CodeKind.CARD, "dm", "123", holderId = c.lena.memberId), cardId).accepted)
        assertNull(c.pulled(c.lena.accessToken, RecordTypes.CODE, CodeData.serializer())[cardId])
    }
}
