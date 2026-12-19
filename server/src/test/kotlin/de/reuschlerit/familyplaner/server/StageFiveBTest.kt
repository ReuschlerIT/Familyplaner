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
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import javax.imageio.ImageIO
import kotlin.test.*

/** Etappe 5b: Karten & Codes, Haushaltsbuch, Medikamente, Arzttermine, Galerie, Ferien, Urlaub, Videos. */
class StageFiveBTest {
    private val base = ApiInfo.BASE_PATH
    private val berlin = ZoneId.of("Europe/Berlin")

    private class Ctx(val services: Services, val client: HttpClient, val papa: TokenResponse, val mama: TokenResponse, val lena: TokenResponse, val max: TokenResponse)

    /** Feste Ferienliste statt Internet. */
    private class FakeHolidays(clock: AppClock, dir: java.io.File, var school: String?, var public: String?) : HolidayService("https://fake", dir, clock) {
        var calls = 0
        override fun fetch(url: String): String? { calls++; return if (url.contains("SchoolHolidays")) school else public }
    }

    private fun withFamily(prep: (Services) -> Unit = {}, block: suspend ApplicationTestBuilder.(Ctx) -> Unit) {
        val services = Services(ServerConfig.forTest())
        prep(services)
        try {
            testApplication {
                application { familyplanerModule(services) }
                val client = createClient { install(ContentNegotiation) { json(FamilyJson) } }
                val code = services.family.createSetupCode()!!
                val papa = client.postJson("$base/setup", SetupRequest(code, "F", "Papa", "p@x.de", "geheim-passwort-123", "x")).body<TokenResponse>()
                client.patch("$base/family") { contentType(ContentType.Application.Json); bearerAuth(papa.accessToken); setBody(UpdateFamilyRequest(requireApproval = false, bundesland = "Thüringen")) }
                suspend fun join(name: String, role: Role): TokenResponse {
                    val inv = client.postJson("$base/invites", InviteCreateRequest(role, 60), papa.accessToken).body<InviteDto>()
                    return client.postJson("$base/auth/join", JoinRequest(inv.code!!, name, "#B45309", "x")).body<JoinResponse>().tokens!!
                }
                block(Ctx(services, client, papa, join("Mama", Role.PARENT), join("Lena", Role.CHILD), join("Max", Role.CHILD)))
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

    private fun Ctx.setTime(t: ZonedDateTime) {
        services.clock.offsetMillis = t.toInstant().toEpochMilli() - System.currentTimeMillis()
    }

    private fun png(): ByteArray = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()

    private suspend fun Ctx.upload(token: String, bytes: ByteArray, mime: String): MediaDto = client.post("$base/media") {
        bearerAuth(token); contentType(ContentType.parse(mime)); setBody(bytes)
    }.body()

    @Test
    fun codesAreEncryptedAndSharedPerEntry() = withFamily { c ->
        val id = UUID.randomUUID().toString()
        val wifi = CodeData(CodeKind.WIFI, "WLAN Zuhause", "supergeheim", ssid = "Heimnetz", sharedWith = listOf(c.lena.memberId))
        assertTrue(c.push(c.papa.accessToken, RecordTypes.CODE, CodeData.serializer(), wifi, id).accepted)
        // In der Datenbank verschlüsselt
        val raw = c.services.db.tx { Records.selectAll().where { Records.id eq id }.single()[Records.data] }!!
        assertTrue(raw.startsWith("enc1:"))
        assertFalse(raw.contains("supergeheim"))
        // Lena (freigegeben) sieht ihn, Mama und Max nicht
        assertEquals("supergeheim", c.pulled(c.lena.accessToken, RecordTypes.CODE, CodeData.serializer())[id]!!.value)
        assertNull(c.pulled(c.mama.accessToken, RecordTypes.CODE, CodeData.serializer())[id])
        assertNull(c.pulled(c.max.accessToken, RecordTypes.CODE, CodeData.serializer())[id])
        // Lena (nur Leserecht) und Mama (nicht Ersteller) dürfen nicht ändern
        assertFalse(c.push(c.lena.accessToken, RecordTypes.CODE, CodeData.serializer(), wifi.copy(value = "x"), id).accepted)
        assertFalse(c.push(c.mama.accessToken, RecordTypes.CODE, CodeData.serializer(), wifi.copy(value = "x"), id).accepted)
        // Freigabe entziehen → Lena bekommt einen Löschhinweis
        assertTrue(c.push(c.papa.accessToken, RecordTypes.CODE, CodeData.serializer(), wifi.copy(sharedWith = emptyList()), id).accepted)
        assertTrue(c.pull(c.lena.accessToken).single { it.id == id }.deleted)
        // WLAN-QR im Standardformat
        assertEquals("WIFI:T:WPA;S:Heimnetz;P:a\\;b;;", Codes.wifiQr(wifi.copy(value = "a;b")))
        // Altdaten (z. B. Notfall-Infos aus 0.4.0) werden beim Start nachträglich verschlüsselt
        c.services.db.tx {
            Records.insert { r ->
                r[Records.id] = EmergencyInfoData.idFor(c.lena.memberId); r[familyId] = c.papa.familyId; r[type] = RecordTypes.EMERGENCY_INFO
                r[module] = Module.EMERGENCY.name; r[ownerId] = c.papa.memberId; r[data] = """{"memberId":"${c.lena.memberId}","allergies":"Nüsse"}"""
                r[deleted] = false; r[seq] = 999_999; r[updatedAt] = 0; r[updatedBy] = c.papa.memberId
            }
        }
        assertEquals(1, c.services.sync.sealExisting())
        assertEquals("Nüsse", c.pulled(c.papa.accessToken, RecordTypes.EMERGENCY_INFO, EmergencyInfoData.serializer()).values.single().allergies)
    }

    @Test
    fun householdIsParentOnlyAndStandingOrdersBookOnce() = withFamily { c ->
        c.setTime(ZonedDateTime.of(LocalDate.of(2027, 3, 10), LocalTime.of(10, 0), berlin))
        val entry = BookEntryData(5000, false, "Lebensmittel", "2027-03-10", "Wocheneinkauf")
        assertFalse(c.push(c.lena.accessToken, RecordTypes.BOOK_ENTRY, BookEntryData.serializer(), entry).accepted)
        assertTrue(c.push(c.papa.accessToken, RecordTypes.BOOK_ENTRY, BookEntryData.serializer(), entry).accepted)
        assertTrue(c.pulled(c.lena.accessToken, RecordTypes.BOOK_ENTRY, BookEntryData.serializer()).isEmpty())
        assertFalse(c.push(c.papa.accessToken, RecordTypes.BOOK_ENTRY, BookEntryData.serializer(), entry.copy(amountCents = -1)).accepted)

        // Dauerauftrag ab Januar: keine rückwirkenden Buchungen
        val orderId = UUID.randomUUID().toString()
        val rent = StandingOrderData(80000, false, "Wohnen", "Miete", startDate = "2027-01-15")
        assertTrue(c.push(c.papa.accessToken, RecordTypes.STANDING_ORDER, StandingOrderData.serializer(), rent, orderId).accepted)
        c.services.phase3.monitor()
        assertEquals(1, c.pulled(c.papa.accessToken, RecordTypes.BOOK_ENTRY, BookEntryData.serializer()).size)
        // Am 15. März wird gebucht – genau einmal
        c.setTime(ZonedDateTime.of(LocalDate.of(2027, 3, 15), LocalTime.of(6, 0), berlin))
        c.services.phase3.monitor(); c.services.phase3.monitor()
        val booked = c.pulled(c.papa.accessToken, RecordTypes.BOOK_ENTRY, BookEntryData.serializer()).values.filter { it.standingId == orderId }
        assertEquals(listOf("2027-03-15"), booked.map { it.date })
        assertEquals("2027-03-15", c.pulled(c.papa.accessToken, RecordTypes.STANDING_ORDER, StandingOrderData.serializer())[orderId]!!.lastBookedOn)
        assertTrue(c.inbox(c.mama.accessToken).items.none { it.kind == NotificationKind.STANDING_ORDER }) // standardmäßig aus

        // Budget: Warnung bei 90 %
        assertTrue(c.push(c.papa.accessToken, RecordTypes.BUDGET, BudgetData.serializer(), BudgetData("Lebensmittel", 10000), BudgetData.idFor("Lebensmittel")).accepted)
        assertFalse(c.push(c.papa.accessToken, RecordTypes.BUDGET, BudgetData.serializer(), BudgetData("Lebensmittel", 10000)).accepted) // falsche ID
        assertTrue(c.push(c.mama.accessToken, RecordTypes.BOOK_ENTRY, BookEntryData.serializer(), entry.copy(amountCents = 4500, date = "2027-03-15")).accepted)
        val warn = c.inbox(c.papa.accessToken).items.filter { it.kind == NotificationKind.BUDGET }
        assertEquals(1, warn.size)
        assertTrue(warn.single().title.contains("90 %"))
        assertTrue(c.inbox(c.lena.accessToken).items.none { it.kind == NotificationKind.BUDGET })
    }

    @Test
    fun medicationRemindersAndMissedIntake() = withFamily { c ->
        val day = LocalDate.of(2027, 5, 3)
        c.setTime(ZonedDateTime.of(day, LocalTime.of(7, 0), berlin))
        val medId = UUID.randomUUID().toString()
        val med = MedicationData(c.lena.memberId, "Antibiotikum", "5 ml", listOf("08:00", "20:00"), day.toString(), day.plusDays(6).toString())
        assertFalse(c.push(c.lena.accessToken, RecordTypes.MEDICATION, MedicationData.serializer(), med).accepted) // Kind: nur lesen
        assertFalse(c.push(c.papa.accessToken, RecordTypes.MEDICATION, MedicationData.serializer(), med.copy(times = listOf("8 Uhr"))).accepted)
        assertTrue(c.push(c.papa.accessToken, RecordTypes.MEDICATION, MedicationData.serializer(), med, medId).accepted)
        // Max sieht Lenas Medikament nicht, Lena schon
        assertTrue(c.pulled(c.max.accessToken, RecordTypes.MEDICATION, MedicationData.serializer()).isEmpty())
        assertEquals(1, c.pulled(c.lena.accessToken, RecordTypes.MEDICATION, MedicationData.serializer()).size)
        // Raw verschlüsselt
        assertTrue(c.services.db.tx { Records.selectAll().where { Records.id eq medId }.single()[Records.data] }!!.startsWith("enc1:"))

        c.setTime(ZonedDateTime.of(day, LocalTime.of(8, 2), berlin)); c.services.phase3.monitor()
        assertEquals(1, c.inbox(c.lena.accessToken).items.count { it.kind == NotificationKind.MED_REMINDER })
        c.setTime(ZonedDateTime.of(day, LocalTime.of(8, 35), berlin)); c.services.phase3.monitor(); c.services.phase3.monitor()
        assertEquals(1, c.inbox(c.papa.accessToken).items.count { it.kind == NotificationKind.MED_MISSED })

        // Abends: Lena hakt selbst ab → keine Meldung an die Eltern
        c.setTime(ZonedDateTime.of(day, LocalTime.of(20, 1), berlin)); c.services.phase3.monitor()
        val intake = MedIntakeData(medId, c.lena.memberId, day.toString(), "20:00", 0)
        val intakeId = MedIntakeData.idFor(medId, day.toString(), "20:00")
        assertFalse(c.push(c.max.accessToken, RecordTypes.MED_INTAKE, MedIntakeData.serializer(), intake, intakeId).accepted)
        assertFalse(c.push(c.lena.accessToken, RecordTypes.MED_INTAKE, MedIntakeData.serializer(), intake).accepted) // falsche ID
        assertTrue(c.push(c.lena.accessToken, RecordTypes.MED_INTAKE, MedIntakeData.serializer(), intake, intakeId).accepted)
        assertEquals(c.lena.memberId, c.pulled(c.papa.accessToken, RecordTypes.MED_INTAKE, MedIntakeData.serializer())[intakeId]!!.takenBy)
        c.setTime(ZonedDateTime.of(day, LocalTime.of(20, 45), berlin)); c.services.phase3.monitor()
        assertEquals(1, c.inbox(c.papa.accessToken).items.count { it.kind == NotificationKind.MED_MISSED })
    }

    @Test
    fun appointmentRemindersEveningBeforeAndTwoHours() = withFamily { c ->
        val day = LocalDate.of(2027, 6, 8)
        val at = ZonedDateTime.of(day, LocalTime.of(10, 30), berlin).toInstant().toEpochMilli()
        c.setTime(ZonedDateTime.of(day.minusDays(1), LocalTime.of(12, 0), berlin))
        assertTrue(c.push(c.mama.accessToken, RecordTypes.APPOINTMENT, AppointmentData.serializer(),
            AppointmentData(c.max.memberId, AppointmentKind.CHECKUP, "U9", at, "Dr. Sommer")).accepted)
        c.services.phase3.monitor()
        assertTrue(c.inbox(c.max.accessToken).items.none { it.kind == NotificationKind.APPOINTMENT })
        c.setTime(ZonedDateTime.of(day.minusDays(1), LocalTime.of(18, 5), berlin)); c.services.phase3.monitor(); c.services.phase3.monitor()
        assertEquals(1, c.inbox(c.max.accessToken).items.count { it.kind == NotificationKind.APPOINTMENT })
        assertEquals(1, c.inbox(c.papa.accessToken).items.count { it.kind == NotificationKind.APPOINTMENT })
        assertTrue(c.inbox(c.lena.accessToken).items.none { it.kind == NotificationKind.APPOINTMENT })
        c.setTime(ZonedDateTime.of(day, LocalTime.of(8, 45), berlin)); c.services.phase3.monitor()
        assertEquals(2, c.inbox(c.max.accessToken).items.count { it.kind == NotificationKind.APPOINTMENT })
    }

    @Test
    fun galleryAlbumsCanBeHiddenAndReactionsAreOwn() = withFamily { c ->
        val albumId = UUID.randomUUID().toString()
        assertTrue(c.push(c.papa.accessToken, RecordTypes.ALBUM, AlbumData.serializer(), AlbumData("Ostsee 2027", visibleTo = listOf(c.lena.memberId)), albumId).accepted)
        val media = c.upload(c.lena.accessToken, png(), "image/png")
        val photoId = UUID.randomUUID().toString()
        assertTrue(c.push(c.lena.accessToken, RecordTypes.PHOTO, PhotoData.serializer(), PhotoData(albumId, media.id), photoId).accepted)
        // Max sieht weder Album noch Foto und darf nichts hinzufügen
        assertTrue(c.pulled(c.max.accessToken, RecordTypes.ALBUM, AlbumData.serializer()).isEmpty())
        assertTrue(c.pulled(c.max.accessToken, RecordTypes.PHOTO, PhotoData.serializer()).isEmpty())
        val maxMedia = c.upload(c.max.accessToken, png(), "image/png")
        assertFalse(c.push(c.max.accessToken, RecordTypes.PHOTO, PhotoData.serializer(), PhotoData(albumId, maxMedia.id)).accepted)
        // Fremde Datei-ID wird abgelehnt
        assertFalse(c.push(c.lena.accessToken, RecordTypes.PHOTO, PhotoData.serializer(), PhotoData(albumId, UUID.randomUUID().toString())).accepted)
        // Reaktionen: Papa reagiert; Lena kann Papas Reaktion nicht entfernen, aber eigene setzen
        assertTrue(c.push(c.papa.accessToken, RecordTypes.PHOTO, PhotoData.serializer(), PhotoData(albumId, media.id, reactions = mapOf(c.papa.memberId to "❤️")), photoId).accepted)
        assertTrue(c.push(c.mama.accessToken, RecordTypes.PHOTO, PhotoData.serializer(), PhotoData(albumId, media.id, caption = "Gekapert", reactions = mapOf(c.mama.memberId to "😂")), photoId).accepted)
        val p = c.pulled(c.papa.accessToken, RecordTypes.PHOTO, PhotoData.serializer())[photoId]!!
        assertEquals(setOf(c.papa.memberId, c.mama.memberId), p.reactions.keys)
        assertEquals("Gekapert", p.caption) // Eltern dürfen bearbeiten
        // Kommentar
        assertTrue(c.push(c.lena.accessToken, RecordTypes.PHOTO_COMMENT, PhotoCommentData.serializer(), PhotoCommentData(photoId, albumId, "Schön!", 0)).accepted)
        assertFalse(c.push(c.max.accessToken, RecordTypes.PHOTO_COMMENT, PhotoCommentData.serializer(), PhotoCommentData(photoId, albumId, "Ich auch", 0)).accepted)
        // Meldung über neue Fotos: Papa bekommt sie, Max nicht
        assertEquals(1, c.inbox(c.papa.accessToken).items.count { it.kind == NotificationKind.GALLERY })
        assertTrue(c.inbox(c.max.accessToken).items.none { it.kind == NotificationKind.GALLERY })
        // Album für alle freigeben → Max sieht es
        assertTrue(c.push(c.papa.accessToken, RecordTypes.ALBUM, AlbumData.serializer(), AlbumData("Ostsee 2027"), albumId).accepted)
        assertEquals(1, c.pulled(c.max.accessToken, RecordTypes.PHOTO, PhotoData.serializer()).size)
    }

    @Test
    fun videoUploadAndPhoneMadeThumbnail() = withFamily { c ->
        val video = c.upload(c.lena.accessToken, ByteArray(300_000) { (it % 251).toByte() }, "video/mp4")
        assertFalse(video.hasThumb)
        val other = c.client.put("$base/media/${video.id}/thumb") { bearerAuth(c.max.accessToken); setBody(png()) }
        assertEquals(HttpStatusCode.Forbidden, other.status)
        val ok = c.client.put("$base/media/${video.id}/thumb") { bearerAuth(c.lena.accessToken); setBody(png()) }
        assertEquals(HttpStatusCode.NoContent, ok.status)
        val thumb = c.client.get("$base/media/${video.id}?size=thumb") { bearerAuth(c.papa.accessToken) }
        assertEquals(ContentType.Image.JPEG, thumb.headers["Content-Type"]?.let { ContentType.parse(it) })
        val full = c.client.get("$base/media/${video.id}") { bearerAuth(c.papa.accessToken) }
        assertEquals(300_000, full.body<ByteArray>().size)
        // Bild-Thumbnail-Route nur für Videos
        val img = c.upload(c.lena.accessToken, png(), "image/png")
        assertEquals(HttpStatusCode.BadRequest, c.client.put("$base/media/${img.id}/thumb") { bearerAuth(c.lena.accessToken); setBody(png()) }.status)
    }

    @Test
    fun videoCompatVersionFromPhone() = withFamily { c ->
        val video = c.upload(c.lena.accessToken, ByteArray(300_000) { (it % 251).toByte() }, "video/mp4")
        // noch keine Fassung
        assertEquals(HttpStatusCode.NotFound, c.client.get("$base/media/${video.id}?size=compat") { bearerAuth(c.papa.accessToken) }.status)
        val missing = c.client.post("$base/media/compat/missing") { bearerAuth(c.papa.accessToken); contentType(ContentType.Application.Json); setBody("[\"${video.id}\",\"nope\"]") }
        assertEquals(listOf(video.id, "nope"), missing.body<List<String>>())
        val mp4 = ByteArray(5000).also { "\u0000\u0000\u0000\u0018ftypisom".toByteArray(Charsets.ISO_8859_1).copyInto(it) }
        // fremdes Kind darf nicht, keine MP4 wird abgelehnt, Elternteil darf
        assertEquals(HttpStatusCode.Forbidden, c.client.put("$base/media/${video.id}/compat") { bearerAuth(c.max.accessToken); setBody(mp4) }.status)
        assertEquals(HttpStatusCode.BadRequest, c.client.put("$base/media/${video.id}/compat") { bearerAuth(c.papa.accessToken); setBody(png()) }.status)
        assertEquals(HttpStatusCode.NoContent, c.client.put("$base/media/${video.id}/compat") { bearerAuth(c.papa.accessToken); setBody(mp4) }.status)
        val got = c.client.get("$base/media/${video.id}?size=compat") { bearerAuth(c.max.accessToken) }
        assertEquals(5000, got.body<ByteArray>().size)
        assertEquals(ContentType.Video.MP4, got.headers["Content-Type"]?.let { ContentType.parse(it) })
        val again = c.client.post("$base/media/compat/missing") { bearerAuth(c.papa.accessToken); contentType(ContentType.Application.Json); setBody("[\"${video.id}\"]") }
        assertEquals(emptyList(), again.body<List<String>>())
        // Bilder haben keine Videofassung
        val img = c.upload(c.lena.accessToken, png(), "image/png")
        assertEquals(HttpStatusCode.BadRequest, c.client.put("$base/media/${img.id}/compat") { bearerAuth(c.lena.accessToken); setBody(mp4) }.status)
    }

    private val schoolJson = """[{"id":"a","startDate":"2027-07-10","endDate":"2027-08-20","type":"School","name":[{"language":"EN","text":"Summer"},{"language":"DE","text":"Sommerferien"}]}]"""
    private val publicJson = """[{"id":"b","startDate":"2027-10-31","endDate":"2027-10-31","type":"Public","name":[{"language":"DE","text":"Reformationstag"}]}]"""

    @Test
    fun holidaysFromApiWithCacheAndOfflineFallback() {
        var fake: FakeHolidays? = null
        withFamily(prep = { s -> fake = FakeHolidays(s.clock, s.config.dataDir, schoolJson, publicJson).also { s.holidays = it } }) { c ->
            val list = c.client.get("$base/holidays?from=2027-01-01&to=2027-12-31") { bearerAuth(c.lena.accessToken) }.body<HolidayList>()
            assertEquals("DE-TH", list.subdivision)
            assertEquals(listOf("Sommerferien", "Reformationstag"), list.holidays.map { it.name })
            val calls = fake!!.calls
            c.client.get("$base/holidays?from=2027-01-01&to=2027-12-31") { bearerAuth(c.lena.accessToken) }
            assertEquals(calls, fake!!.calls) // aus dem Zwischenspeicher
            // API weg, kein Zwischenspeicher → offline berechnete Feiertage
            fake!!.school = null
            val offline = c.client.get("$base/holidays?from=2031-01-01&to=2031-12-31") { bearerAuth(c.lena.accessToken) }.body<HolidayList>()
            assertEquals("offline", offline.source)
            assertTrue(offline.holidays.any { it.name == "Weltkindertag" && it.start == "2031-09-20" })
            assertEquals(HttpStatusCode.BadRequest, c.client.get("$base/holidays?from=2027-01-01&to=2035-01-01") { bearerAuth(c.lena.accessToken) }.status)
        }
    }

    @Test
    fun careGapWarningBeforeHolidays() = withFamily(prep = { s -> s.holidays = FakeHolidays(s.clock, s.config.dataDir, schoolJson, publicJson) }) { c ->
        c.setTime(ZonedDateTime.of(LocalDate.of(2027, 6, 20), LocalTime.of(9, 30), berlin))
        // Oma betreut die erste Woche, Papa hat Urlaub in der zweiten – Rest offen
        assertTrue(c.push(c.papa.accessToken, RecordTypes.CARE_PLAN, CarePlanData.serializer(), CarePlanData("2027-07-12", "2027-07-16", CareKind.CARE, personName = "Oma")).accepted)
        assertTrue(c.push(c.papa.accessToken, RecordTypes.CARE_PLAN, CarePlanData.serializer(), CarePlanData("2027-07-19", "2027-07-23", CareKind.OFF, memberId = c.papa.memberId)).accepted)
        assertFalse(c.push(c.lena.accessToken, RecordTypes.CARE_PLAN, CarePlanData.serializer(), CarePlanData("2027-07-19", "2027-07-23", CareKind.OFF, memberId = c.lena.memberId)).accepted)
        c.services.phase3.monitor(); c.services.phase3.monitor()
        val gap = c.inbox(c.mama.accessToken).items.filter { it.kind == NotificationKind.CARE_GAP }
        assertEquals(1, gap.size)
        assertTrue(gap.single().title.startsWith("Sommerferien: 20 Tag(e)"), gap.single().title)
    }

    @Test
    fun childrenPackOwnItemsOnly() = withFamily { c ->
        val tripId = UUID.randomUUID().toString()
        assertFalse(c.push(c.lena.accessToken, RecordTypes.TRIP, TripData.serializer(), TripData("Ostsee", "Usedom", from = "2027-07-12", to = "2027-07-26")).accepted)
        assertTrue(c.push(c.papa.accessToken, RecordTypes.TRIP, TripData.serializer(), TripData("Ostsee", "Usedom", from = "2027-07-12", to = "2027-07-26"), tripId).accepted)
        assertFalse(c.push(c.papa.accessToken, RecordTypes.TRIP, TripData.serializer(), TripData("Falsch", "X", from = "2027-07-12", to = "2027-07-01")).accepted)
        val itemId = UUID.randomUUID().toString()
        assertTrue(c.push(c.lena.accessToken, RecordTypes.PACK_ITEM, PackItemData.serializer(), PackItemData(tripId, c.lena.memberId, "Kuscheltier"), itemId).accepted)
        assertTrue(c.push(c.lena.accessToken, RecordTypes.PACK_ITEM, PackItemData.serializer(), PackItemData(tripId, c.lena.memberId, "Kuscheltier", packed = true), itemId).accepted)
        assertFalse(c.push(c.lena.accessToken, RecordTypes.PACK_ITEM, PackItemData.serializer(), PackItemData(tripId, c.max.memberId, "Ball")).accepted)
        // Fremden Eintrag (für Max) umschreiben ist nicht erlaubt
        val maxItem = UUID.randomUUID().toString()
        assertTrue(c.push(c.papa.accessToken, RecordTypes.PACK_ITEM, PackItemData.serializer(), PackItemData(tripId, c.max.memberId, "Ball"), maxItem).accepted)
        assertFalse(c.push(c.lena.accessToken, RecordTypes.PACK_ITEM, PackItemData.serializer(), PackItemData(tripId, c.lena.memberId, "Ball"), maxItem).accepted)
        assertTrue(c.pulled(c.papa.accessToken, RecordTypes.PACK_ITEM, PackItemData.serializer())[itemId]!!.packed)
    }
}
