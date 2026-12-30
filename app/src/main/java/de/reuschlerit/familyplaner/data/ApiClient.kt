package de.reuschlerit.familyplaner.data

import de.reuschlerit.familyplaner.shared.*
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.request.*
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.http.content.OutgoingContent
import io.ktor.http.content.TextContent
import io.ktor.http.content.ByteArrayContent
import io.ktor.client.statement.readRawBytes
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.plugins.timeout
import io.ktor.utils.io.readAvailable
import io.ktor.utils.io.writeFully
import kotlinx.serialization.encodeToString
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Fehler mit verständlicher Meldung für die Oberfläche. */
class ApiError(val code: String, override val message: String, val status: Int = 0) : Exception(message)

object ServerUrl {
    /** „familie.example.de“ → „https://familie.example.de“. http nur für Emulator/Entwicklung. */
    fun normalize(input: String): String {
        val t = input.trim().trimEnd('/')
        if (t.isEmpty()) return t
        return if (t.startsWith("http://") || t.startsWith("https://")) t else "https://$t"
    }
}

@Singleton
class ApiClient @Inject constructor(private val store: SessionStore) {
    val hasSession: Boolean get() = store.session.value != null

    /** Adresse der Browser-Ansicht des Infoscreens auf dem eigenen Server. */
    fun infoscreenWebUrl(): String? = store.session.value?.serverUrl?.trimEnd('/')?.let { "$it/infoscreen" }

    val http = HttpClient(OkHttp) {
        expectSuccess = false
        // App-Version mitschicken: der Server liefert neue Inhalte (z. B. Infoscreens) nur an Apps, die sie kennen
        install(io.ktor.client.plugins.DefaultRequest) { headers.append("X-Fp-App", de.reuschlerit.familyplaner.BuildConfig.VERSION_CODE.toString()) }
        install(ContentNegotiation) { json(FamilyJson) }
        // Ping alle 25 s: tote Verbindungen (Funkloch, WLAN-Wechsel) fallen schnell auf und werden neu aufgebaut
        install(WebSockets) { pingIntervalMillis = 25_000 }
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            requestTimeoutMillis = 30_000
        }
    }
    private val refreshMutex = Mutex()

    // ---------------- ohne Anmeldung ----------------

    suspend fun health(server: String): HealthResponse = open { http.get("$server${ApiInfo.BASE_PATH}/health") }
    suspend fun setup(server: String, req: SetupRequest): TokenResponse = open { http.postJson("$server${ApiInfo.BASE_PATH}/setup", req) }
    suspend fun login(server: String, req: LoginRequest): TokenResponse = open { http.postJson("$server${ApiInfo.BASE_PATH}/auth/login", req) }
    suspend fun join(server: String, req: JoinRequest): JoinResponse = open { http.postJson("$server${ApiInfo.BASE_PATH}/auth/join", req) }
    suspend fun pollJoin(server: String, pollToken: String): JoinResponse =
        open { http.postJson("$server${ApiInfo.BASE_PATH}/auth/join/poll", JoinPollRequest(pollToken)) }

    // ---------------- mit Anmeldung ----------------

    suspend fun me(): MeResponse = authed(HttpMethod.Get, "/me")
    suspend fun members(): List<MemberDto> = authed(HttpMethod.Get, "/members")
    suspend fun pushStatus(): PushStatusDto = authed(HttpMethod.Get, "/members/push-status")
    suspend fun updateMember(id: String, req: UpdateMemberRequest): MemberDto = authedBody(HttpMethod.Patch, "/members/$id", req)
    suspend fun removeMember(id: String): Unit = authed(HttpMethod.Delete, "/members/$id")
    // 0.13.1: Daten ehemaliger Mitglieder
    suspend fun formerMembers(): List<FormerMemberDto> = authed(HttpMethod.Get, "/members/former")
    suspend fun transferMember(id: String, req: MemberTransferRequest): MemberTransferResult = authedBody(HttpMethod.Post, "/members/former/$id/transfer", req)
    suspend fun forgetMember(id: String): Unit = authed(HttpMethod.Delete, "/members/former/$id")
    suspend fun updateFamily(req: UpdateFamilyRequest): FamilyDto = authedBody(HttpMethod.Patch, "/family", req)

    suspend fun babyTicket(room: String): String = authedBody<BabyTicket, BabyTicketRequest>(HttpMethod.Post, "/babyfon/ticket", BabyTicketRequest(room)).ticket
    suspend fun createInvite(req: InviteCreateRequest): InviteDto = authedBody(HttpMethod.Post, "/invites", req)
    suspend fun invites(): List<InviteDto> = authed(HttpMethod.Get, "/invites")
    suspend fun revokeInvite(id: String): Unit = authed(HttpMethod.Delete, "/invites/$id")

    suspend fun joinRequests(): List<JoinRequestDto> = authed(HttpMethod.Get, "/join-requests")
    suspend fun approve(memberId: String): Unit = authed(HttpMethod.Post, "/join-requests/$memberId/approve")
    suspend fun reject(memberId: String): Unit = authed(HttpMethod.Post, "/join-requests/$memberId/reject")

    suspend fun permissions(memberId: String): PermissionsDto = authed(HttpMethod.Get, "/members/$memberId/permissions")
    suspend fun setPermissions(dto: PermissionsDto): PermissionsDto = authedBody(HttpMethod.Put, "/members/${dto.memberId}/permissions", dto)
    suspend fun applyTemplate(memberId: String, t: PermissionTemplate): PermissionsDto =
        authedBody(HttpMethod.Post, "/members/$memberId/permissions/template", ApplyTemplateRequest(t))

    suspend fun devices(): List<DeviceDto> = authed(HttpMethod.Get, "/devices")
    suspend fun revokeDevice(id: String): Unit = authed(HttpMethod.Delete, "/devices/$id")

    suspend fun pull(since: Long): PullResponse = authed(HttpMethod.Get, "/sync/pull?since=$since&limit=500")
    suspend fun push(req: PushRequest): PushResponse = authedBody(HttpMethod.Post, "/sync/push", req)

    // ---------------- Medien, Profilbild, Wetter ----------------

    suspend fun uploadMedia(bytes: ByteArray, mime: String): MediaDto =
        parse(rawAuthed(HttpMethod.Post, "/media", ByteArrayContent(bytes, ContentType.parse(mime))))

    suspend fun downloadMedia(id: String): ByteArray {
        val res = rawAuthed(HttpMethod.Get, "/media/$id", null)
        if (!res.status.isSuccess()) throw ApiError("download", "Datei konnte nicht geladen werden (${res.status.value}).")
        return res.readRawBytes()
    }

    /** Adresse eines Bildes (für Coil; das Token setzt der Bild-Lader). */
    fun mediaUrl(id: String, thumb: Boolean): String? =
        store.session.value?.let { it.serverUrl + ApiInfo.BASE_PATH + "/media/" + id + if (thumb) "?size=thumb" else "" }

    suspend fun setAvatar(memberId: String, mediaId: String?): MemberDto = authedBody(HttpMethod.Put, "/members/$memberId/avatar", SetAvatarRequest(mediaId))
    suspend fun family(): FamilyDto = authed(HttpMethod.Get, "/family")
    suspend fun weather(): WeatherResponse = authed(HttpMethod.Get, "/weather")
    suspend fun geocode(query: String): List<GeoPlace> = authed(HttpMethod.Get, "/geocode?q=" + java.net.URLEncoder.encode(query, "UTF-8"))

    // ---------------- Push & Benachrichtigungen (Etappe 4) ----------------

    suspend fun setPushEndpoint(endpoint: String?): Unit = authedBody(HttpMethod.Put, "/devices/me/push", PushEndpointRequest(endpoint))
    suspend fun notifications(since: Long = 0): NotificationList = authed(HttpMethod.Get, "/notifications?since=$since")
    suspend fun markNotificationsRead(req: MarkReadRequest): Unit = authedBody(HttpMethod.Post, "/notifications/read", req)
    suspend fun startCall(memberId: String): CallStart = authedBody(HttpMethod.Post, "/calls", StartCallRequest(memberId))
    suspend fun callInfo(id: String): CallInfo = authed(HttpMethod.Get, "/calls/$id")
    suspend fun callSignal(id: String, signal: CallSignal): Unit = authedBody(HttpMethod.Post, "/calls/$id/signal", signal)
    suspend fun callEvents(id: String, after: Int): CallEvents = authed(HttpMethod.Get, "/calls/$id/events?after=$after")
    suspend fun clearNotifications(): Unit = authed(HttpMethod.Post, "/notifications/clear")
    suspend fun testNotification(): Unit = authed(HttpMethod.Post, "/notifications/test")
    suspend fun notificationPrefs(memberId: String): NotificationPrefs = authed(HttpMethod.Get, "/notifications/prefs/$memberId")
    suspend fun setNotificationPrefs(memberId: String, prefs: NotificationPrefs): NotificationPrefs =
        authedBody(HttpMethod.Put, "/notifications/prefs/$memberId", prefs)

    // ---------------- Standort, Karte, SOS ----------------

    suspend fun mapConfig(): MapConfig = authed(HttpMethod.Get, "/map/config")
    suspend fun reportLocation(points: List<LocationPoint>): LocationReportResponse = authedBody(HttpMethod.Post, "/location", LocationReport(points))
    suspend fun latestLocations(): List<MemberLocation> = authed(HttpMethod.Get, "/location/latest")
    suspend fun locationHistory(memberId: String, from: Long, to: Long): LocationHistory =
        authed(HttpMethod.Get, "/location/history/$memberId?from=$from&to=$to")
    suspend fun locationSettings(): List<LocationSettingsDto> = authed(HttpMethod.Get, "/location/settings")
    suspend fun updateLocationSettings(memberId: String, req: UpdateLocationSettings): LocationSettingsDto =
        authedBody(HttpMethod.Put, "/location/settings/$memberId", req)
    suspend fun sos(req: SosRequest): SosResponse = authedBody(HttpMethod.Post, "/sos", req)
    /** 0.21.0: Zahlen-Rommé – Zwischenstand beim Auslegen senden bzw. abholen (null = keiner). */
    suspend fun sendRummyLive(live: RummyLive): Unit = authedBody(HttpMethod.Post, "/games/${live.gameId}/live", live)
    suspend fun rummyLive(gameId: String): RummyLive? {
        val res = rawAuthed(HttpMethod.Get, "/games/$gameId/live", null)
        return if (res.status == HttpStatusCode.NoContent) null else parse(res)
    }
    /** 0.25.0: Malen & Raten – entstehendes Bild senden bzw. abholen; Aktionen rechnet der Server aus. */
    suspend fun sendSketch(live: DrawLive): Unit = authedBody(HttpMethod.Post, "/games/${live.gameId}/sketch", live)
    suspend fun sketch(gameId: String): DrawLive? {
        val res = rawAuthed(HttpMethod.Get, "/games/$gameId/sketch", null)
        return if (res.status == HttpStatusCode.NoContent) null else parse(res)
    }
    /** 0.26.0: Rundenspiele – auch hier rechnet der Server. */
    suspend fun partyAct(gameId: String, action: PartyAction): GameData = authedBody(HttpMethod.Post, "/games/$gameId/party", action)
    suspend fun drawAct(gameId: String, action: DrawAction): GameData = authedBody(HttpMethod.Post, "/games/$gameId/draw", action)
    suspend fun findPhone(memberId: String): FindPhoneResponse = authed(HttpMethod.Post, "/find-phone/$memberId")
    /** 0.16.2: Infoscreen fernsteuern ([DeviceCommands]). */
    /** 0.20.0: Status der Infoscreens (nur Eltern) bzw. eigene Adresse melden (nur Infoscreen). */
    suspend fun infoscreenStatus(): List<InfoscreenStatus> = authed(HttpMethod.Get, "/infoscreens/status")
    suspend fun reportStatus(r: DeviceStatusReport): Unit = authedBody(HttpMethod.Put, "/devices/me/status", r)
    suspend fun deviceCommand(memberId: String, action: String): FindPhoneResponse = authed(HttpMethod.Post, "/devices/$memberId/${action.lowercase()}")
    suspend fun searchPlaces(query: String, lat: Double?, lon: Double?): List<AddressResult> =
        authed(HttpMethod.Get, "/places/search?q=" + java.net.URLEncoder.encode(query, "UTF-8") + (if (lat != null && lon != null) "&lat=$lat&lon=$lon" else ""))
    suspend fun reverse(lat: Double, lon: Double): AddressResult? {
        val res = rawAuthed(HttpMethod.Get, "/places/reverse?lat=$lat&lon=$lon", null)
        return if (res.status == HttpStatusCode.NoContent) null else parse(res)
    }

    // ---------------- Etappe 5b ----------------

    /** Große Datei (z. B. Video) direkt aus einem Stream hochladen, ohne sie ganz in den Speicher zu laden. */
    suspend fun uploadStream(open: () -> java.io.InputStream, mime: String, length: Long?): MediaDto =
        parse(rawAuthed(HttpMethod.Post, "/media", object : io.ktor.http.content.OutgoingContent.WriteChannelContent() {
            override val contentType = ContentType.parse(mime)
            override val contentLength = length
            override suspend fun writeTo(channel: io.ktor.utils.io.ByteWriteChannel) {
                open().use { input ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { input.read(buf) }
                        if (n < 0) break
                        channel.writeFully(buf, 0, n)
                    }
                }
            }
        }))

    suspend fun setMediaThumb(id: String, jpeg: ByteArray) {
        val res = rawAuthed(HttpMethod.Put, "/media/$id/thumb", ByteArrayContent(jpeg, ContentType.Image.JPEG))
        if (!res.status.isSuccess()) throw ApiError("thumb", "Vorschaubild konnte nicht gespeichert werden.")
    }

    /** App-Update, das der eigene Server anbietet (null = keins hinterlegt). */
    suspend fun appUpdate(): AppUpdateInfo? {
        val res = rawAuthed(HttpMethod.Get, "/app/update", null)
        if (res.status == HttpStatusCode.NoContent) return null
        return parse(res)
    }

    /** Update-APK in eine Datei laden; [progress] bekommt 0..1. */
    suspend fun downloadAppUpdate(target: java.io.File, total: Long, progress: (Float) -> Unit) =
        streamToFile("/app/update/apk", target, total, "Update", progress = progress)

    /** Datei direkt in eine Datei schreiben (große Videos). */
    suspend fun downloadMediaTo(id: String, target: java.io.File) = streamToFile("/media/$id", target, 0, "Datei") {}

    /** 0.16.3: H.264-Fassung eines Videos laden; false, wenn es (noch) keine gibt. */
    suspend fun downloadMediaCompatTo(id: String, target: java.io.File): Boolean =
        try { streamToFile("/media/$id?size=compat", target, 0, "Datei", notFound = true) {}; true } catch (_: MediaNotFound) { false }

    /** 0.16.3: Umgewandelte Fassung (H.264, MP4) hochladen. */
    suspend fun setMediaCompat(id: String, file: java.io.File) {
        val res = rawAuthed(HttpMethod.Put, "/media/$id/compat", ByteArrayContent(file.readBytes(), ContentType.Video.MP4))
        if (!res.status.isSuccess()) throw ApiError("compat", "Video konnte nicht gespeichert werden (${res.status.value}).", res.status.value)
    }

    /** 0.16.3: Welche dieser Videos haben noch keine abspielbare Fassung? */
    suspend fun compatMissing(ids: List<String>): List<String> = authedBody(HttpMethod.Post, "/media/compat/missing", ids)

    class MediaNotFound : Exception()

    /**
     * Große Downloads direkt auf den Speicher schreiben. Wichtig: nicht über [rawAuthed], denn dort liest Ktor
     * die ganze Antwort erst in den Arbeitsspeicher – bei ~90 MB läuft der Speicher voll und OkHttp meldet
     * das als Verbindungsfehler („Server nicht erreichbar“).
     */
    private suspend fun streamToFile(path: String, target: java.io.File, total: Long, what: String, notFound: Boolean = false, progress: (Float) -> Unit) {
        var force = false
        repeat(2) {
            val s = ensureFresh(force)
            val unauthorized = try {
                http.prepareRequest(s.serverUrl + ApiInfo.BASE_PATH + path) {
                    method = HttpMethod.Get
                    bearerAuth(s.accessToken)
                    timeout { requestTimeoutMillis = 60 * 60_000L; socketTimeoutMillis = 120_000L }
                }.execute { res ->
                    if (res.status == HttpStatusCode.Unauthorized) return@execute true
                    if (notFound && res.status == HttpStatusCode.NotFound) throw MediaNotFound()
                    if (!res.status.isSuccess()) throw ApiError("download", "$what konnte nicht geladen werden (Fehler ${res.status.value}).")
                    val channel = res.bodyAsChannel()
                    var done = 0L
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        target.outputStream().buffered(256 * 1024).use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val n = channel.readAvailable(buf, 0, buf.size)
                                if (n < 0) break
                                if (n > 0) {
                                    out.write(buf, 0, n)
                                    done += n
                                    if (total > 0) progress((done.toFloat() / total).coerceIn(0f, 1f))
                                } else if (channel.isClosedForRead) break
                            }
                        }
                    }
                    false
                }
            } catch (e: ApiError) {
                throw e
            } catch (e: io.ktor.client.plugins.HttpRequestTimeoutException) {
                throw ApiError("timeout", "$what: Download hat zu lange gedauert. Bitte im WLAN nochmal versuchen.")
            } catch (e: IOException) {
                throw ApiError("download", "$what-Download abgebrochen (${e.message ?: e.javaClass.simpleName}). Bitte nochmal versuchen.")
            }
            if (!unauthorized) return
            force = true
        }
        throw ApiError("session_invalid", "Sitzung ungültig. Bitte neu verbinden.", 401)
    }


    suspend fun holidays(from: String, to: String): HolidayList = authed(HttpMethod.Get, "/holidays?from=$from&to=$to")

    // ---------------- Etappe 5a: Rezepte, Bildsuche, Wetter für Orte ----------------

    suspend fun importRecipe(text: String): RecipeImportResponse = authedBody(HttpMethod.Post, "/recipes/import", RecipeImportRequest(text))
    suspend fun suggestRecipes(query: String, source: String): RecipeSuggestions =
        authed(HttpMethod.Get, "/recipes/suggest?q=" + java.net.URLEncoder.encode(query, "UTF-8") + "&source=" + java.net.URLEncoder.encode(source, "UTF-8"))
    suspend fun searchImages(query: String): List<ImageResult> = authed(HttpMethod.Get, "/images/search?q=" + java.net.URLEncoder.encode(query, "UTF-8"))
    suspend fun importImage(id: String): ImageImportResponse = authedBody(HttpMethod.Post, "/images/import", ImageImportRequest(id))
    fun imagePreviewUrl(id: String): String? = store.session.value?.let { it.serverUrl + ApiInfo.BASE_PATH + "/images/preview/" + java.net.URLEncoder.encode(id, "UTF-8") }
    suspend fun weatherDetails(lat: Double? = null, lon: Double? = null, name: String? = null): WeatherDetails =
        authed(HttpMethod.Get, "/weather/details" + if (lat != null && lon != null) "?lat=$lat&lon=$lon&name=" + java.net.URLEncoder.encode(name ?: "Ort", "UTF-8") else "")

    suspend fun weatherAt(lat: Double, lon: Double, name: String): WeatherResponse =
        authed(HttpMethod.Get, "/weather/at?lat=$lat&lon=$lon&name=" + java.net.URLEncoder.encode(name, "UTF-8"))

    // ---------------- 0.9.0: Müllabfuhr, Smart-Home ----------------

    suspend fun wasteRefresh(place: String? = null): WasteImportResult =
        authed(HttpMethod.Post, "/waste/refresh" + (place?.let { "?place=" + java.net.URLEncoder.encode(it, "UTF-8") } ?: ""))
    suspend fun wasteImport(ics: String, place: String? = null): WasteImportResult =
        parse(rawAuthed(HttpMethod.Post, "/waste/import" + (place?.let { "?place=" + java.net.URLEncoder.encode(it, "UTF-8") } ?: ""), TextContent(ics, ContentType.Text.Plain)))

    // 0.10.0
    suspend fun runScene(id: String): SceneRunResult = authed(HttpMethod.Post, "/smarthome/scenes/$id/run")
    suspend fun motionSensors(): List<SmartEntityDto> = authed(HttpMethod.Get, "/smarthome/motion-sensors")
    suspend fun motion(): MotionState = authed(HttpMethod.Get, "/infoscreen/motion")
    suspend fun productLookup(code: String): ProductInfo = authed(HttpMethod.Get, "/pantry/lookup/$code")

    // ---------------- Kindergeräte (0.13.0) ----------------

    suspend fun guardUnlock(req: GuardUnlockRequest): GuardUnlockResult = authedBody(HttpMethod.Post, "/guard/unlock", req)
    suspend fun guardLiveStart(req: LiveStartRequest): LiveInfo = authedBody(HttpMethod.Post, "/guard/live", req)
    suspend fun guardLiveInfo(id: String): LiveInfo = authed(HttpMethod.Get, "/guard/live/$id")
    suspend fun guardLiveState(id: String, u: LiveStateUpdate): LiveInfo = authedBody(HttpMethod.Post, "/guard/live/$id/state", u)
    suspend fun guardLivePutFrame(id: String, jpeg: ByteArray): LiveInfo =
        parse(rawAuthed(HttpMethod.Put, "/guard/live/$id/frame", ByteArrayContent(jpeg, ContentType.Image.JPEG)))
    /** Neuestes Bild der Live-Ansicht oder null (noch keins). */
    suspend fun guardLiveFrame(id: String): ByteArray? {
        val res = rawAuthed(HttpMethod.Get, "/guard/live/$id/frame", null)
        if (res.status == HttpStatusCode.NoContent) return null
        if (!res.status.isSuccess()) throw ApiError("live", "Bild konnte nicht geladen werden (${res.status.value}).")
        return res.readRawBytes()
    }
    /** [check] = der Server sucht jetzt nach einer neuen Version (0.30.2), sonst höchstens stündlich. */
    suspend fun serverHealth(check: Boolean = false): ServerHealth = authed(HttpMethod.Get, "/admin/health" + if (check) "?check=1" else "")
    /** 0.19.0: Server-Update aus der App (null = auf dem Server nicht eingerichtet). */
    suspend fun serverUpdateState(): ServerUpdateState? {
        val res = rawAuthed(HttpMethod.Get, "/admin/update", null)
        return if (res.status == HttpStatusCode.NoContent) null else parse(res)
    }
    suspend fun requestServerUpdate(media: Boolean): ServerUpdateState? {
        val res = rawAuthed(HttpMethod.Post, "/admin/update", TextContent(FamilyJson.encodeToString(ServerUpdateRequest(media)), ContentType.Application.Json))
        return if (res.status == HttpStatusCode.NoContent) null else parse(res)
    }
    suspend fun smartHome(): SmartHomeStatus = authed(HttpMethod.Get, "/smarthome")
    suspend fun smartEntities(): List<SmartEntityDto> = authed(HttpMethod.Get, "/smarthome/entities")
    suspend fun smartSwitch(entityId: String, action: String): SmartEntityDto = authed(HttpMethod.Post, "/smarthome/$entityId/$action")

    /** Gültiges Zugriffstoken, bei Bedarf erneuert (für den WebSocket). */
    suspend fun freshAccessToken(): String = ensureFresh(force = false).accessToken

    // ---------------- intern ----------------

    private suspend inline fun <reified B : Any> HttpClient.postJson(url: String, body: B): HttpResponse = post(url) {
        setBody(TextContent(FamilyJson.encodeToString(body), ContentType.Application.Json))
    }

    private suspend inline fun <reified T> open(block: () -> HttpResponse): T {
        val res = try {
            block()
        } catch (e: IOException) {
            throw ApiError("offline", "Server nicht erreichbar. Adresse und Internetverbindung prüfen.")
        } catch (e: Exception) {
            if (e is ApiError) throw e
            throw ApiError("offline", "Server nicht erreichbar: ${e.message ?: e.javaClass.simpleName}")
        }
        return parse(res)
    }

    private suspend inline fun <reified T> parse(res: HttpResponse): T {
        if (!res.status.isSuccess()) {
            val err = runCatching { res.body<ErrorResponse>() }.getOrNull()
            throw ApiError(err?.code ?: "http_${res.status.value}", err?.message ?: "Fehler ${res.status.value}", res.status.value)
        }
        if (T::class == Unit::class) return Unit as T
        return res.body()
    }

    private suspend inline fun <reified T> authed(method: HttpMethod, path: String): T =
        parse(rawAuthed(method, path, null))

    private suspend inline fun <reified T, reified B : Any> authedBody(method: HttpMethod, path: String, body: B): T =
        parse(rawAuthed(method, path, TextContent(FamilyJson.encodeToString(body), ContentType.Application.Json)))

    private suspend fun send(s: Session, method: HttpMethod, path: String, body: OutgoingContent?): HttpResponse = try {
        http.request(s.serverUrl + ApiInfo.BASE_PATH + path) {
            this.method = method
            bearerAuth(s.accessToken)
            // Fotos und Videos (bis 100 MB) brauchen länger als normale Anfragen
            if (path.startsWith("/media") || path.startsWith("/app/update/apk")) timeout { requestTimeoutMillis = 30 * 60_000L; socketTimeoutMillis = 120_000L }
            // Bildsuche und Rezept-Import warten auf fremde Seiten (z. B. Openverse) – länger Zeit geben
            if (path.startsWith("/images") || path.startsWith("/recipes/import") || path.startsWith("/recipes/suggest") || path.contains("/events?")) timeout { requestTimeoutMillis = 75_000L; socketTimeoutMillis = 75_000L }
            if (body != null) setBody(body)
        }
    } catch (e: io.ktor.client.plugins.HttpRequestTimeoutException) {
        throw ApiError("timeout", "Der Server hat zu lange gebraucht. Bitte nochmal versuchen.")
    } catch (e: IOException) {
        throw ApiError("offline", "Server nicht erreichbar. Änderungen werden später übertragen.")
    }

    /** Anfrage mit Token; bei 401 einmal erneuern und wiederholen. */
    private suspend fun rawAuthed(method: HttpMethod, path: String, body: OutgoingContent?): HttpResponse {
        var res = send(ensureFresh(force = false), method, path, body)
        if (res.status == HttpStatusCode.Unauthorized) {
            res = send(ensureFresh(force = true), method, path, body)
            if (res.status == HttpStatusCode.Unauthorized) {
                // Nur abmelden, wenn unser Server das eindeutig sagt – nicht bei einer 401 von einem Proxy o. Ä.
                val code = runCatching { res.body<ErrorResponse>().code }.getOrNull()
                if (code in LOGOUT_CODES) store.clear()
                throw ApiError(code ?: "session_invalid", "Sitzung ungültig. Bitte neu verbinden.", 401)
            }
        }
        return res
    }

    private companion object {
        /** Antworten des eigenen Servers, nach denen die Anmeldung wirklich ungültig ist. */
        val LOGOUT_CODES = setOf("bad_refresh", "session_invalid", "member_inactive")
    }

    private suspend fun ensureFresh(force: Boolean): Session = refreshMutex.withLock {
        val s = store.session.value ?: throw ApiError("no_session", "Nicht angemeldet")
        if (!force && s.accessExpiresAt - System.currentTimeMillis() > 60_000) return s
        val res = try {
            http.postJson("${s.serverUrl}${ApiInfo.BASE_PATH}/auth/refresh", RefreshRequest(s.refreshToken))
        } catch (e: IOException) {
            throw ApiError("offline", "Server nicht erreichbar")
        }
        if (res.status == HttpStatusCode.Unauthorized) {
            // Gerät wurde abgemeldet oder Mitglied entfernt – aber nur, wenn unser Server es eindeutig sagt.
            val code = runCatching { res.body<ErrorResponse>().code }.getOrNull()
            if (code in LOGOUT_CODES) store.clear()
            throw ApiError(code ?: "session_invalid", "Sitzung abgelaufen. Bitte neu verbinden.", 401)
        }
        if (!res.status.isSuccess()) throw ApiError("offline", "Server nicht erreichbar")
        val tokens = parse<TokenResponse>(res)
        store.save(s.serverUrl, tokens)
        store.session.value!!
    }
}
