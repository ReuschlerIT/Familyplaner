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
import java.net.InetAddress
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import kotlin.test.*

/** Etappe 5a: Wunschzettel, Geschenkideen, Taschengeld, Fahrdienst, Geburtstage, Essensplan, Rezept-Import. */
class StageFiveTest {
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

    private suspend fun Ctx.delete(token: String, type: String, id: String): PushResult =
        client.postJson("$base/sync/push", PushRequest(listOf(PushChange(id, type, deleted = true))), token).body<PushResponse>().results.single()

    private suspend fun Ctx.pull(token: String): List<RecordDto> = client.get("$base/sync/pull?since=0&limit=1000") { bearerAuth(token) }.body<PullResponse>().records

    private suspend fun <T> Ctx.pulled(token: String, type: String, ser: KSerializer<T>): Map<String, T> =
        pull(token).filter { it.type == type && !it.deleted && it.data != null }.associate { it.id to FamilyJson.decodeFromJsonElement(ser, it.data!!) }

    private suspend fun Ctx.inbox(token: String): NotificationList = client.get("$base/notifications") { bearerAuth(token) }.body()

    /** Uhr auf eine bestimmte Ortszeit (Europe/Berlin) stellen. */
    private fun Ctx.setTime(t: ZonedDateTime) {
        services.clock.offsetMillis = t.toInstant().toEpochMilli() - System.currentTimeMillis()
    }

    @Test
    fun wishReservationsStaySecretFromTheWisher() = withFamily { c ->
        val wishId = UUID.randomUUID().toString()
        assertTrue(c.push(c.lena.accessToken, RecordTypes.WISH, WishData.serializer(), WishData(c.lena.memberId, "Fahrrad"), wishId).accepted)
        // Max darf keinen Wunsch für Lena anlegen
        assertFalse(c.push(c.max.accessToken, RecordTypes.WISH, WishData.serializer(), WishData(c.lena.memberId, "Puppe")).accepted)
        // Papa reserviert
        assertTrue(c.push(c.parent.accessToken, RecordTypes.WISH, WishData.serializer(), WishData(c.lena.memberId, "Fahrrad", reservedBy = c.parent.memberId), wishId).accepted)
        // Lena sieht nicht, dass reserviert ist; Max schon
        assertNull(c.pulled(c.lena.accessToken, RecordTypes.WISH, WishData.serializer())[wishId]!!.reservedBy)
        assertEquals(c.parent.memberId, c.pulled(c.max.accessToken, RecordTypes.WISH, WishData.serializer())[wishId]!!.reservedBy)
        // Max kann nicht doppelt reservieren
        assertFalse(c.push(c.max.accessToken, RecordTypes.WISH, WishData.serializer(), WishData(c.lena.memberId, "Fahrrad", reservedBy = c.max.memberId), wishId).accepted)
        // Lena ändert den Titel – die Reservierung bleibt erhalten
        assertTrue(c.push(c.lena.accessToken, RecordTypes.WISH, WishData.serializer(), WishData(c.lena.memberId, "Rotes Fahrrad", reservedBy = c.lena.memberId), wishId).accepted)
        val seenByMax = c.pulled(c.max.accessToken, RecordTypes.WISH, WishData.serializer())[wishId]!!
        assertEquals("Rotes Fahrrad", seenByMax.title)
        assertEquals(c.parent.memberId, seenByMax.reservedBy)
    }

    @Test
    fun giftIdeasAreHiddenFromThePerson() = withFamily { c ->
        val id = UUID.randomUUID().toString()
        assertTrue(c.push(c.parent.accessToken, RecordTypes.GIFT_IDEA, GiftIdeaData.serializer(), GiftIdeaData(c.lena.memberId, "Lego"), id).accepted)
        assertTrue(c.pulled(c.lena.accessToken, RecordTypes.GIFT_IDEA, GiftIdeaData.serializer()).isEmpty())
        assertTrue(c.pull(c.lena.accessToken).none { it.id == id && it.data != null })
        assertEquals("Lego", c.pulled(c.parent.accessToken, RecordTypes.GIFT_IDEA, GiftIdeaData.serializer())[id]!!.text)
    }

    @Test
    fun allowancePaysOnceAndOnlyTheChildSeesIt() = withFamily { c ->
        val today = ZonedDateTime.now(berlin).withHour(10)
        c.setTime(today)
        val acc = AllowanceAccountData(c.lena.memberId, 500, AllowanceInterval.WEEKLY, today.dayOfWeek.value, active = true, centsPerPoint = 10)
        assertTrue(c.push(c.parent.accessToken, RecordTypes.ALLOWANCE_ACCOUNT, AllowanceAccountData.serializer(), acc, AllowanceAccountData.idFor(c.lena.memberId)).accepted)
        // Kinder buchen nicht selbst
        assertFalse(c.push(c.lena.accessToken, RecordTypes.ALLOWANCE_TX, AllowanceTxData.serializer(), AllowanceTxData(c.lena.memberId, 10_000, "Ich", 0)).accepted)

        c.services.modules.monitor()
        c.services.modules.monitor()
        val txs = c.pulled(c.lena.accessToken, RecordTypes.ALLOWANCE_TX, AllowanceTxData.serializer()).values
        assertEquals(1, txs.count { it.kind == AllowanceTxKind.AUTO }, "genau eine Gutschrift")
        assertEquals(500L, txs.sumOf { it.amountCents })
        assertTrue(c.inbox(c.lena.accessToken).items.any { it.kind == NotificationKind.ALLOWANCE })
        // Max sieht Lenas Konto nicht
        assertTrue(c.pulled(c.max.accessToken, RecordTypes.ALLOWANCE_TX, AllowanceTxData.serializer()).isEmpty())
        assertTrue(c.pulled(c.max.accessToken, RecordTypes.ALLOWANCE_ACCOUNT, AllowanceAccountData.serializer()).isEmpty())

        // Bonus für eine erledigte Aufgabe (3 Punkte × 10 Cent), beim Zurücknehmen wieder weg
        val taskId = UUID.randomUUID().toString()
        val task = TaskData("Zimmer aufräumen", assigneeId = c.lena.memberId, points = 3)
        assertTrue(c.push(c.parent.accessToken, RecordTypes.TASK, TaskData.serializer(), task, taskId).accepted)
        assertTrue(c.push(c.lena.accessToken, RecordTypes.TASK, TaskData.serializer(), task.copy(doneAt = c.services.clock.now()), taskId).accepted)
        val bonus = c.pulled(c.lena.accessToken, RecordTypes.ALLOWANCE_TX, AllowanceTxData.serializer())[AllowanceTxData.bonusIdFor(taskId)]
        assertEquals(30L, bonus?.amountCents)
        assertTrue(c.push(c.lena.accessToken, RecordTypes.TASK, TaskData.serializer(), task.copy(doneAt = null), taskId).accepted)
        assertNull(c.pulled(c.lena.accessToken, RecordTypes.ALLOWANCE_TX, AllowanceTxData.serializer())[AllowanceTxData.bonusIdFor(taskId)])
    }

    @Test
    fun weeklyRidesCreateInstancesAndNotify() = withFamily { c ->
        val tomorrow = LocalDate.now(berlin).plusDays(1)
        val at = tomorrow.atTime(15, 30).atZone(berlin)
        c.setTime(LocalDate.now(berlin).atTime(18, 30).atZone(berlin))
        val templateId = UUID.randomUUID().toString()
        val template = RideData(listOf(c.lena.memberId), "Schwimmen", at = at.toInstant().toEpochMilli(), weekly = true)
        assertTrue(c.push(c.parent.accessToken, RecordTypes.RIDE, RideData.serializer(), template, templateId).accepted)
        // Kinder dürfen keine Fahrten anlegen
        assertFalse(c.push(c.max.accessToken, RecordTypes.RIDE, RideData.serializer(), template.copy(weekly = false)).accepted)

        c.services.modules.monitor()
        val instanceId = RideData.instanceIdFor(templateId, tomorrow.toString())
        val rides = c.pulled(c.parent.accessToken, RecordTypes.RIDE, RideData.serializer())
        assertEquals(2, rides.count { it.value.templateId == templateId }, "morgen und in einer Woche")
        // Vorabend 18 Uhr: niemand eingetragen → Eltern werden erinnert
        assertTrue(c.inbox(c.parent.accessToken).items.any { it.kind == NotificationKind.RIDE_OPEN })

        // „Ich fahre“ → Lena erfährt es
        val instance = rides[instanceId]!!
        assertTrue(c.push(c.parent.accessToken, RecordTypes.RIDE, RideData.serializer(), instance.copy(driverId = c.parent.memberId), instanceId).accepted)
        val lenaInbox = c.inbox(c.lena.accessToken).items
        assertTrue(lenaInbox.any { it.kind == NotificationKind.RIDE_TAKEN && it.title.startsWith("Papa fährt Lena") }, lenaInbox.toString())

        // 20 Minuten vorher: Erinnerung an den Fahrer, nur einmal
        c.setTime(at.minusMinutes(20))
        c.services.modules.monitor()
        c.services.modules.monitor()
        assertEquals(1, c.inbox(c.parent.accessToken).items.count { it.kind == NotificationKind.RIDE_REMINDER })
    }

    @Test
    fun birthdayRemindersSkipTheBirthdayChild() = withFamily { c ->
        // Festes Datum: Mit „heute“ fiel Lenas Test-Geburtstag am 17.12. auf Omas 24.12., und Lena bekam
        // (zu Recht) Omas Erinnerung – der Test hing so vom Kalendertag ab.
        val today = LocalDate.of(2026, 3, 10)
        val bday = today.plusDays(7).withYear(2018)
        c.client.patch("$base/members/${c.lena.memberId}") {
            contentType(ContentType.Application.Json); bearerAuth(c.parent.accessToken); setBody(UpdateMemberRequest(birthday = bday.toString()))
        }
        // Oma hat am selben Tag Geburtstag: beide Erinnerungen müssen kommen
        assertTrue(c.push(c.parent.accessToken, RecordTypes.BIRTHDAY_PERSON, BirthdayPersonData.serializer(),
            BirthdayPersonData("Oma", "%02d.%02d.1956".format(bday.dayOfMonth, bday.monthValue))).accepted)
        assertFalse(c.push(c.parent.accessToken, RecordTypes.BIRTHDAY_PERSON, BirthdayPersonData.serializer(), BirthdayPersonData("X", "31.13.")).accepted)
        c.setTime(today.atTime(9, 0).atZone(berlin))
        c.services.modules.monitor()
        c.services.modules.monitor()
        val papa = c.inbox(c.parent.accessToken).items.filter { it.kind == NotificationKind.BIRTHDAY }
        assertEquals(1, papa.count { it.title.contains("Lena") }, papa.toString())
        assertEquals(1, papa.count { it.title.contains("Oma") }, papa.toString())
        assertTrue(papa.single { it.title.contains("Lena") }.title.contains("Lena wird ${today.plusDays(7).year - 2018}"))
        assertTrue(c.inbox(c.max.accessToken).items.any { it.kind == NotificationKind.BIRTHDAY && it.title.contains("Lena") })
        // Lena erfährt von Omas Geburtstag, aber nicht von ihrem eigenen
        val lena = c.inbox(c.lena.accessToken).items.filter { it.kind == NotificationKind.BIRTHDAY }
        assertTrue(lena.none { it.title.contains("Lena") }, lena.toString())
        assertTrue(lena.any { it.title.contains("Oma") }, lena.toString())
    }

    @Test
    fun childrenRateMealsButDoNotEditThem() = withFamily { c ->
        val id = UUID.randomUUID().toString()
        val meal = MealData(LocalDate.now().toString(), MealSlot.LUNCH, "Spaghetti")
        assertTrue(c.push(c.parent.accessToken, RecordTypes.MEAL, MealData.serializer(), meal, id).accepted)
        assertTrue(c.push(c.lena.accessToken, RecordTypes.MEAL, MealData.serializer(), meal.copy(title = "Pizza", ratings = mapOf(c.lena.memberId to 1, c.max.memberId to -1)), id).accepted)
        assertTrue(c.push(c.max.accessToken, RecordTypes.MEAL, MealData.serializer(), meal.copy(ratings = mapOf(c.max.memberId to -1)), id).accepted)
        val stored = c.pulled(c.parent.accessToken, RecordTypes.MEAL, MealData.serializer())[id]!!
        assertEquals("Spaghetti", stored.title)
        assertEquals(mapOf(c.lena.memberId to 1, c.max.memberId to -1), stored.ratings)
        // Wunsch eines Kindes geht an die Eltern
        assertTrue(c.push(c.lena.accessToken, RecordTypes.MEAL_WISH, MealWishData.serializer(), MealWishData(c.lena.memberId, "Pfannkuchen")).accepted)
        assertFalse(c.push(c.lena.accessToken, RecordTypes.MEAL_WISH, MealWishData.serializer(), MealWishData(c.max.memberId, "Brokkoli")).accepted)
        assertTrue(c.inbox(c.parent.accessToken).items.any { it.kind == NotificationKind.MEAL_WISH && "Pfannkuchen" in it.title })
    }

    @Test
    fun timetableOnlyForOwnChildUnlessParent() = withFamily { c ->
        val t = TimetableData(c.lena.memberId, lessons = listOf(Lesson(1, 0, "Mathe")))
        // Kinder unter 10 haben nur Leserechte
        assertFalse(c.push(c.lena.accessToken, RecordTypes.TIMETABLE, TimetableData.serializer(), t, TimetableData.idFor(c.lena.memberId)).accepted)
        assertFalse(c.push(c.parent.accessToken, RecordTypes.TIMETABLE, TimetableData.serializer(), t, UUID.randomUUID().toString()).accepted, "falsche ID")
        assertTrue(c.push(c.parent.accessToken, RecordTypes.TIMETABLE, TimetableData.serializer(), t, TimetableData.idFor(c.lena.memberId)).accepted)
    }

    @Test
    fun recipeImportReadsSchemaOrgAndStoresImage() = withFamily { c ->
        val png = java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(java.awt.image.BufferedImage(40, 30, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()
        val fake = object : WebFetcher() {
            override suspend fun fetch(url: String, maxBytes: Int, accept: String): Fetched = when {
                url.endsWith(".png") -> Fetched(png, "image/png", url)
                else -> Fetched(RECIPE_HTML.toByteArray(), "text/html; charset=utf-8", url)
            }
        }
        c.services.recipes = RecipeService(c.services.media, c.services.family, c.services.clock, fake)
        val res = c.client.postJson("$base/recipes/import", RecipeImportRequest("Schau mal: https://rezepte.example/lasagne ist lecker"), c.parent.accessToken)
        assertEquals(HttpStatusCode.OK, res.status)
        val r = res.body<RecipeImportResponse>().recipe
        assertEquals("Lasagne „Oma Art“", r.title)
        assertEquals(6, r.servings)
        assertEquals(90, r.totalMinutes)
        assertEquals(Ingredient("Mehl", 200.0, "g"), r.ingredients.first())
        assertEquals(listOf("Soße kochen.", "Schichten und backen."), r.steps)
        assertNotNull(r.imageMediaId)
        // Kinder dürfen nicht importieren
        assertEquals(HttpStatusCode.Forbidden, c.client.postJson("$base/recipes/import", RecipeImportRequest("https://rezepte.example/x"), c.lena.accessToken).status)
    }

    @Test
    fun webFetcherBlocksInternalAddresses() {
        listOf("127.0.0.1", "10.1.2.3", "192.168.178.1", "172.16.0.5", "169.254.1.1", "100.64.0.1", "::1", "fc00::1", "fe80::1", "::ffff:192.168.0.1", "0.0.0.0")
            .forEach { assertTrue(WebFetcher.isInternal(InetAddress.getByName(it)), it) }
        listOf("8.8.8.8", "1.1.1.1", "2606:4700:4700::1111").forEach { assertFalse(WebFetcher.isInternal(InetAddress.getByName(it)), it) }
        listOf("file:///etc/passwd", "http://localhost/", "http://127.0.0.1/", "ftp://example.org/", "http://example.org:22/")
            .forEach { assertFailsWith<ApiException>(it) { WebFetcher.checkUrl(it) } }
    }

    @Test
    fun recipeParserHandlesGraphAndFallback() {
        val r = RecipeParser.parse(RECIPE_HTML, "https://rezepte.example/lasagne")!!
        assertTrue(r.structured)
        assertEquals("https://rezepte.example/img/lasagne.png", r.imageUrl)
        val og = RecipeParser.parse("<html><head><meta property=\"og:title\" content=\"Kartoffelsuppe &amp; Würstchen\"><meta property=\"og:image\" content=\"/a.jpg\"></head></html>", "https://x.example/r/1")!!
        assertFalse(og.structured)
        assertEquals("Kartoffelsuppe & Würstchen", og.title)
        assertEquals("https://x.example/a.jpg", og.imageUrl)
        assertEquals(45, RecipeParser.isoMinutes("PT45M"))
        val hits = RecipeService.parseOpenverse("""{"results":[{"id":"a1","title":"Pizza","creator":"Anna","license":"by","license_version":"4.0","url":"https://img.example/p.jpg","thumbnail":"https://api.openverse.org/v1/images/a1/thumb/"}]}""")
        assertEquals("BY 4.0", hits.single().first.license)
    }

    private companion object {
        val RECIPE_HTML = """
            <html><head><title>Lasagne</title>
            <script type="application/ld+json">
            {"@context":"https://schema.org","@graph":[{"@type":"WebSite","name":"Rezepte"},
             {"@type":["Recipe"],"name":"Lasagne &#8222;Oma Art&#8220;","image":[{"@type":"ImageObject","url":"/img/lasagne.png"}],
              "recipeYield":["6","6 Portionen"],"totalTime":"PT1H30M",
              "recipeIngredient":["200 g Mehl","1/2 TL Salz","2 Eier"],
              "recipeInstructions":[{"@type":"HowToSection","name":"Teil 1","itemListElement":[{"@type":"HowToStep","text":"Soße kochen."}]},{"@type":"HowToStep","text":"Schichten und <b>backen</b>."}]}]}
            </script></head><body></body></html>
        """.trimIndent()
    }
}
