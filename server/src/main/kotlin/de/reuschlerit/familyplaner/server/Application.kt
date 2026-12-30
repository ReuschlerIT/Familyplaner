package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.withCharset
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.auth.jwt.*
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import io.ktor.websocket.close
import kotlinx.serialization.SerializationException
import org.slf4j.event.Level
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.launch

/** Alle Dienste des Servers an einem Ort. */
/** [admin] = Verwaltungsprogramm: keine Startaufgaben, die Abgleich-Nummern vergeben (das macht nur der Server). */
class Services(val config: ServerConfig, val clock: AppClock = AppClock(), val admin: Boolean = false) {
    init { DataCipher.init(config.dataKey) }
    val db = Db(config)
    val tokens = Tokens(config, clock)
    val rateLimiter = RateLimiter(clock)
    val family = FamilyService(db, tokens, config, clock)
    val sync = SyncService(db, family, clock)
    val ws = WsHub()
    /** 0.21.0: Zahlen-Rommé live auslegen. */
    val rummyLive = RummyLiveService(sync, ws)
    /** 0.25.0: Malen & Raten. */
    val draw = DrawService(sync, family, ws)
    val party = PartyService(sync, family, clock)
    /** 0.19.0: Schlangen-Party (Live-Spielfeld je Familie). */
    val snake = SnakeHub()
    /** 0.32.0: Babyfon (nur Weitergabe verschlüsselter Pakete). */
    val baby = BabyHub()
    val push = PushSender(config.pushRewrite)
    val media = MediaService(db, config, clock)
    var weather = WeatherService(clock)
    var places = PlaceService(clock, config.nominatimUrl)
    val notifications = NotificationService(db, family, clock, push, ws)
    val locations = LocationService(db, family, sync, notifications, clock, config.locationRetentionDays)
    val modules = ModulesService(db, family, sync, notifications, clock)
    val xp = XpService(db, family, sync, notifications, clock)
    val purge = MemberPurge(db, sync, clock)
    val former = FormerMembersService(db, family, sync)
    val calls = CallService(family, notifications, clock, config.turnSecret, config.turnUrls, config.stunUrls)
    val extras = ExtrasService(db, family, sync, notifications, clock, config.homeAssistantUrl, config.homeAssistantToken)
    val updates = UpdateService(config.dataDir)
    val appUpdateNotifier by lazy { AppUpdateNotifier(db, family, notifications, updates) }
    val living = LivingService(db, family, sync, notifications, extras, updates, config, clock).also { l ->
        val url = LivingService.repoInfoUrl(config.updateCheckUrl)
        if (url != null) l.latestInfo = { LivingService.fetchInfo(url) }
    }
    val guard = GuardService(family, sync, notifications, clock)
    val infoscreenWeb by lazy {
        InfoscreenWebService(family, sync, locations, { f -> weather.weather(f) }, config.mapStreetTiles, config.mapStreetAttribution, config.mapStyleLight, clock,
            smartHome = { c -> extras.status(c) },
            screenCommand = { c -> notifications.lastScreenCommand(c) },
            publicHolidays = { f, d -> holidays.holidays(f.bundesland, d, d.plusDays(2)).holidays.filter { it.type == HolidayType.PUBLIC }
                .flatMap { h -> generateSequence(java.time.LocalDate.parse(h.start)) { it.plusDays(1) }.takeWhile { it <= java.time.LocalDate.parse(h.end) }.toList() }.toSet() })
    }
    var recipes = RecipeService(media, family, clock)
    var holidays = HolidayService(config.holidaysUrl, config.dataDir, clock)
    val phase3 by lazy { Phase3Service(db, family, sync, notifications, holidays, clock) }
    val rules = NotificationRules(
        notifications, family,
        chatMembersOf = { f, c -> sync.chatMembersPublic(f, c) },
        chatOf = { f, c -> sync.chat(f, c) },
        messageOwner = { f, id -> sync.recordOwner(f, id) },
        petsOf = { f -> sync.recordsOfType(f, RecordTypes.PET, PetData.serializer()).toMap() },
    )

    /** Hintergrundprüfungen (Funkstille, Nicht-Ankunft, Aufräumen) – jede Minute. */
    fun startBackgroundJobs(scope: kotlinx.coroutines.CoroutineScope) = scope.launch {
        while (true) {
            kotlinx.coroutines.delay(60_000)
            runCatching { locations.monitor() }.onFailure { org.slf4j.LoggerFactory.getLogger("Monitor").warn("Prüfung fehlgeschlagen", it) }
            runCatching { modules.monitor() }.onFailure { org.slf4j.LoggerFactory.getLogger("Monitor").warn("Modul-Prüfung fehlgeschlagen", it) }
            runCatching { phase3.monitor() }.onFailure { org.slf4j.LoggerFactory.getLogger("Monitor").warn("Phase-3-Prüfung fehlgeschlagen", it) }
            runCatching { extras.monitor() }.onFailure { org.slf4j.LoggerFactory.getLogger("Monitor").warn("Prüfung 0.9.0 fehlgeschlagen", it) }
            runCatching { living.monitor() }.onFailure { org.slf4j.LoggerFactory.getLogger("Monitor").warn("Prüfung 0.10.0 fehlgeschlagen", it) }
            runCatching { purge.runPending() }
            runCatching { appUpdateNotifier.check() }.onFailure { org.slf4j.LoggerFactory.getLogger("Monitor").warn("Update-Meldung fehlgeschlagen", it) }
        }
    }

    init {
        sync.onRecordChanged = { caller, type, id, old, new, deleted ->
            rules.onChange(caller, type, id, old, new, deleted)
            modules.onChange(caller, type, id, old, new, deleted)
            phase3.onChange(caller, type, id, old, new, deleted)
            xp.onChange(caller, type, id, old, new, deleted)
            extras.onChange(caller, type, id, old, new, deleted)
            living.onChange(caller, type, id, old, new, deleted)
            guard.onChange(caller, type, id, old, new, deleted)
        }
        locations.onZoneChange = { f, m, r, zid, z, inside, at, others -> living.onZoneChange(f, m, r, zid, z, inside, at, others) }
        if (!admin) {
            runCatching { xp.backfill() }.onSuccess { if (it > 0) org.slf4j.LoggerFactory.getLogger("Xp").info("$it erledigte Aufgaben nachträglich mit XP gutgeschrieben") }
            runCatching { sync.sealExisting() }.onSuccess { if (it > 0) org.slf4j.LoggerFactory.getLogger("Crypto").info("$it sensible Datensätze nachträglich verschlüsselt") }
            runCatching { purge.runPending() }
        }
        family.onJoinRequest = { familyId, memberId, name -> rules.joinRequest(familyId, memberId, name) }
        sync.onChanged = { familyId, seq, sourceDevice ->
            ws.notifyChanged(familyId, seq, sourceDevice)
            // Nur Geräte ohne offene Verbindung per Push wecken.
            val online = ws.connectedDevices(familyId)
            val endpoints = family.pushEndpoints(familyId, sourceDevice).filterKeys { it !in online }.values
            if (endpoints.isNotEmpty()) push.wake(endpoints, seq)
        }
    }

    fun close() = db.close()
}

fun Application.familyplanerModule(services: Services) {
    val config = services.config

    install(ContentNegotiation) { json(FamilyJson) }
    install(CallLogging) {
        level = Level.INFO
        // Keine Tokens oder Codes ins Log schreiben: nur Methode, Pfad, Status.
        format { call -> "${call.request.httpMethod.value} ${call.request.path()} -> ${call.response.status()?.value}" }
    }
    install(WebSockets) {
        pingPeriod = 30.seconds
        timeout = 60.seconds
    }
    install(StatusPages) {
        exception<ApiException> { call, e -> call.respond(e.status, ErrorResponse(e.code, e.message)) }
        exception<BadRequestException> { call, _ -> call.respond(HttpStatusCode.BadRequest, ErrorResponse("bad_request", "Ungültige Anfrage")) }
        exception<SerializationException> { call, _ -> call.respond(HttpStatusCode.BadRequest, ErrorResponse("bad_request", "Ungültige Daten")) }
        exception<IllegalArgumentException> { call, _ -> call.respond(HttpStatusCode.BadRequest, ErrorResponse("bad_request", "Ungültige Daten")) }
        exception<Throwable> { call, e ->
            call.application.environment.log.error("Unerwarteter Fehler", e)
            call.respond(HttpStatusCode.InternalServerError, ErrorResponse("internal", "Interner Fehler"))
        }
        status(HttpStatusCode.Unauthorized) { call, _ ->
            call.respond(HttpStatusCode.Unauthorized, ErrorResponse("unauthorized", "Bitte anmelden"))
        }
    }
    install(Authentication) {
        jwt("device") {
            verifier(services.tokens.verifier)
            validate { cred -> JWTPrincipal(cred.payload) }
            challenge { _, _ -> call.respond(HttpStatusCode.Unauthorized, ErrorResponse("unauthorized", "Bitte anmelden")) }
        }
    }

    fun ApplicationCall.clientIp(): String =
        if (config.trustProxy) request.headers["X-Forwarded-For"]?.substringBefore(',')?.trim() ?: request.local.remoteHost
        else request.local.remoteHost

    fun ApplicationCall.caller(): Caller {
        val p = principal<JWTPrincipal>() ?: throw ApiException(HttpStatusCode.Unauthorized, "unauthorized", "Bitte anmelden")
        val caller = Caller(
            memberId = p.payload.subject,
            familyId = p.payload.getClaim("fam").asString(),
            deviceId = p.payload.getClaim("dev").asString(),
            role = Role.valueOf(p.payload.getClaim("role").asString()),
            gamesOnly = p.payload.getClaim("games").asBoolean() ?: false,
        )
        services.family.checkCaller(caller)
        if (!caller.mayCall(request.httpMethod.value, request.path())) throw forbidden("Dieses Tablet ist nur für die Familienspiele freigegeben.")
        return caller
    }

    routing {
        get("/") { call.respondText("Familyplaner-Server läuft. API unter ${ApiInfo.BASE_PATH}") }

        // Infoscreen im Browser (Windows, Linux, Mac): statische Seite, Anmeldung mit einem Infoscreen-Code
        get("/infoscreen") { call.respondWebAsset("infoscreen.html", ContentType.Text.Html) }
        get("/infoscreen/") { call.respondWebAsset("infoscreen.html", ContentType.Text.Html) }
        get("/infoscreen/app.js") { call.respondWebAsset("infoscreen.js", ContentType.Text.JavaScript) }
        get("/infoscreen/app.css") { call.respondWebAsset("infoscreen.css", ContentType.Text.CSS) }
        // Karte wie in der App (MapLibre, CSP-taugliche Ausgabe aus der WebJar)
        get("/infoscreen/maplibre.js") { call.respondWebAsset("maplibre-gl-csp.js", ContentType.Text.JavaScript, MAPLIBRE) }
        get("/infoscreen/maplibre-worker.js") { call.respondWebAsset("maplibre-gl-csp-worker.js", ContentType.Text.JavaScript, MAPLIBRE) }
        get("/infoscreen/maplibre.css") { call.respondWebAsset("maplibre-gl.css", ContentType.Text.CSS, MAPLIBRE) }

        route(ApiInfo.BASE_PATH) {
            get("/health") {
                call.respond(HealthResponse("ok", ApiInfo.VERSION_NAME, ApiInfo.API_VERSION, services.family.isSetupDone()))
            }

            // ---------- ohne Anmeldung ----------
            post("/setup") {
                services.rateLimiter.check("setup:" + call.clientIp(), config.joinAttemptsPerMinute)
                call.respond(services.family.setup(call.receive()))
            }
            post("/auth/login") {
                services.rateLimiter.check("login:" + call.clientIp(), config.loginAttemptsPerMinute)
                call.respond(services.family.login(call.receive()))
            }
            post("/auth/refresh") {
                call.respond(services.family.refresh(call.receive<RefreshRequest>().refreshToken))
            }
            post("/auth/join") {
                services.rateLimiter.check("join:" + call.clientIp(), config.joinAttemptsPerMinute)
                call.respond(services.family.join(call.receive()))
            }
            post("/auth/join/poll") {
                services.rateLimiter.check("poll:" + call.clientIp(), 30)
                call.respond(services.family.pollJoin(call.receive<JoinPollRequest>().pollToken))
            }

            // Echtzeit-Hinweise. Token als Parameter, weil Browser/OkHttp-WebSockets keine eigenen Header beim Aufbau brauchen sollen.
            webSocket("/ws") {
                val token = call.request.queryParameters["token"]
                val caller = token?.let { services.tokens.parse(it) }
                val valid = caller != null && runCatching { services.family.checkCaller(caller) }.isSuccess
                if (!valid) {
                    close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "unauthorized"))
                    return@webSocket
                }
                val unregister = services.ws.register(caller!!.familyId, caller.deviceId, if (caller.gamesOnly) "" else caller.memberId, this, player = caller.memberId) // Spiele-Tablet: keine Meldungen und Anrufe
                try {
                    for (frame in incoming) { /* Die App sendet nichts außer Pings. */ }
                } finally {
                    unregister()
                    runCatching { services.family.touch(caller.deviceId) } // 0.20.0: „Zuletzt gesehen“ = Ende der Verbindung
                }
            }

            // 0.19.0: Schlangen-Party – Lenkbefehle hin, Spielstand zurück (Token wie bei /ws)
            webSocket("/ws/snake") {
                val token = call.request.queryParameters["token"]
                val caller = token?.let { services.tokens.parse(it) }
                val me = caller?.let { c -> runCatching { services.family.checkCaller(c); services.family.me(c) }.getOrNull() }
                if (caller == null || me == null || caller.role == Role.DEVICE || me.permissions[Module.GAMES] != PermissionLevel.WRITE) {
                    close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "unauthorized"))
                    return@webSocket
                }
                val (onText, leave) = services.snake.connect(caller.familyId, caller.memberId, me.member.name, me.member.color, this)
                try {
                    for (frame in incoming) if (frame is Frame.Text) onText(frame.readText())
                } finally {
                    leave()
                }
            }

            // 0.32.0: Babyfon – nur Geräte von Eltern; der Raum steht im QR-Code am Babygerät
            webSocket("/ws/babyfon") {
                val q = call.request.queryParameters
                val room = q["room"]
                val baby = q["as"] == "baby"
                // 0.32.1: Babygerät ohne Anmeldung – mit dem Zugang, den ihm ein Elterngerät gegeben hat
                val caller = q["token"]?.let { services.tokens.parse(it) } ?: q["ticket"]?.takeIf { baby }?.let { services.tokens.parseBabyTicket(it, room) }
                val valid = caller != null && caller.isParent && runCatching { services.family.checkCaller(caller) }.isSuccess
                if (!valid || !BabyPairing.validRoom(room)) {
                    close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "unauthorized"))
                    return@webSocket
                }
                services.baby.serve(caller!!.familyId, room!!, baby, this)
            }

            // ---------- mit Anmeldung ----------
            authenticate("device") {
                get("/me") {
                    val me = services.family.me(call.caller())
                    call.respond(me.copy(permissions = Permissions.forApp(me.permissions, call.appVersion())))
                }

                get("/family") { call.respond(services.family.family(call.caller())) }
                patch("/family") { call.respond(services.family.updateFamily(call.caller(), call.receive())) }

                get("/members") {
                    // Apps vor 0.8.6 (versionCode 14) kennen Infoscreens nicht und würden an der Liste scheitern
                    val app = call.request.headers["X-Fp-App"]?.toIntOrNull() ?: 0
                    call.respond(services.family.members(call.caller(), includeDevices = app >= 14))
                }
                get("/members/push-status") { call.respond(services.family.pushStatus(call.caller())) }
                // App-Update über den eigenen Server
                get("/app/update") {
                    val info = services.updates.info() ?: return@get call.respond(HttpStatusCode.NoContent)
                    call.respond(info)
                }
                get("/app/update/apk") {
                    if (services.updates.info() == null) return@get call.respond(HttpStatusCode.NotFound)
                    call.response.header(HttpHeaders.ContentDisposition, "attachment; filename=\"Familyplaner.apk\"")
                    call.respond(io.ktor.server.http.content.LocalFileContent(services.updates.apkFile, ContentType.parse("application/vnd.android.package-archive")))
                }
                patch("/members/{id}") {
                    call.respond(services.family.updateMember(call.caller(), call.parameters["id"]!!, call.receive()))
                }
                // 0.13.1: Daten ehemaliger Mitglieder behalten und neu zuweisen
                get("/members/former") { call.respond(services.former.list(call.caller())) }
                post("/members/former/{id}/transfer") {
                    call.respond(services.former.transfer(call.caller(), call.parameters["id"]!!, call.receive<MemberTransferRequest>()))
                }
                delete("/members/former/{id}") {
                    services.former.forget(call.caller(), call.parameters["id"]!!)
                    call.respond(HttpStatusCode.NoContent)
                }
                delete("/members/{id}") {
                    services.family.removeMember(call.caller(), call.parameters["id"]!!)
                    call.respond(HttpStatusCode.NoContent)
                }
                // Ältere Apps kennen die Bereiche ab 0.15.0 nicht (Einlesen würde scheitern)
                fun PermissionsDto.forApp(v: Int) = copy(levels = Permissions.forApp(levels, v))
                get("/members/{id}/permissions") {
                    call.respond(services.family.permissions(call.caller(), call.parameters["id"]!!).forApp(call.appVersion()))
                }
                put("/members/{id}/permissions") {
                    val body = call.receive<PermissionsDto>()
                    call.respond(services.family.setPermissions(call.caller(), call.parameters["id"]!!, body.levels).forApp(call.appVersion()))
                }
                post("/members/{id}/permissions/template") {
                    val body = call.receive<ApplyTemplateRequest>()
                    call.respond(services.family.applyTemplate(call.caller(), call.parameters["id"]!!, body.template).forApp(call.appVersion()))
                }

                post("/babyfon/ticket") {
                    val caller = call.caller()
                    if (!caller.isParent) throw forbidden()
                    val room = call.receive<BabyTicketRequest>().room
                    if (!BabyPairing.validRoom(room)) throw badRequest("bad_room", "Ungültiges Babyfon.")
                    call.respond(BabyTicket(services.tokens.babyTicket(caller, room)))
                }

                post("/invites") { call.respond(services.family.createInvite(call.caller(), call.receive())) }
                get("/invites") { call.respond(services.family.activeInvites(call.caller())) }
                delete("/invites/{id}") {
                    services.family.revokeInvite(call.caller(), call.parameters["id"]!!)
                    call.respond(HttpStatusCode.NoContent)
                }

                get("/join-requests") { call.respond(services.family.joinRequests(call.caller())) }
                post("/join-requests/{id}/approve") {
                    services.family.decideJoin(call.caller(), call.parameters["id"]!!, approve = true)
                    call.respond(HttpStatusCode.NoContent)
                }
                post("/join-requests/{id}/reject") {
                    services.family.decideJoin(call.caller(), call.parameters["id"]!!, approve = false)
                    call.respond(HttpStatusCode.NoContent)
                }

                get("/devices") { call.respond(services.family.devices(call.caller())) }
                delete("/devices/{id}") {
                    services.family.revokeDevice(call.caller(), call.parameters["id"]!!)
                    call.respond(HttpStatusCode.NoContent)
                }
                put("/devices/me/status") {
                    services.family.reportStatus(call.caller(), call.receive())
                    call.respond(HttpStatusCode.NoContent)
                }
                get("/infoscreens/status") {
                    val caller = call.caller()
                    call.respond(services.family.infoscreenStatus(caller, services.ws.connectedDevices(caller.familyId)))
                }
                put("/devices/me/push") {
                    services.family.setPushEndpoint(call.caller(), call.receive<PushEndpointRequest>().endpoint)
                    call.respond(HttpStatusCode.NoContent)
                }

                get("/sync/pull") {
                    val since = call.request.queryParameters["since"]?.toLongOrNull() ?: 0L
                    val limit = call.request.queryParameters["limit"]?.toIntOrNull() ?: 500
                    call.respond(services.sync.pull(call.caller(), since, limit))
                }
                post("/sync/push") { call.respond(services.sync.push(call.caller(), call.receive())) }

                // ---------- Medien ----------
                post("/media") {
                    val caller = call.caller()
                    services.rateLimiter.check("media:" + caller.memberId, 600)
                    val length = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
                    if (length != null && length > MediaService.MAX_VIDEO_BYTES) throw ApiException(HttpStatusCode.PayloadTooLarge, "too_large", "Die Datei ist größer als 100 MB.")
                    val bytes = call.receiveChannel().readRemaining(MediaService.MAX_VIDEO_BYTES + 1).readByteArray()
                    val mime = call.request.contentType().withoutParameters().toString()
                    call.respond(services.media.store(caller, mime, bytes))
                }
                get("/media/{id}") {
                    val size = call.request.queryParameters["size"]
                    val (info, file) = services.media.file(call.caller(), call.parameters["id"]!!, size == "thumb", size == "compat")
                    call.response.header(HttpHeaders.CacheControl, "private, max-age=31536000, immutable")
                    call.respond(io.ktor.server.http.content.LocalFileContent(file, ContentType.parse(info.mime)))
                }
                put("/media/{id}/thumb") {
                    val caller = call.caller()
                    val bytes = call.receiveChannel().readRemaining(5L * 1024 * 1024 + 1).readByteArray()
                    services.media.setThumb(caller, call.parameters["id"]!!, bytes)
                    call.respond(HttpStatusCode.NoContent)
                }
                put("/media/{id}/compat") {
                    val caller = call.caller()
                    services.rateLimiter.check("media:" + caller.memberId, 600)
                    val length = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
                    if (length != null && length > MediaService.MAX_VIDEO_BYTES) throw ApiException(HttpStatusCode.PayloadTooLarge, "too_large", "Die Datei ist größer als 100 MB.")
                    val bytes = call.receiveChannel().readRemaining(MediaService.MAX_VIDEO_BYTES + 1).readByteArray()
                    services.media.setCompat(caller, call.parameters["id"]!!, bytes)
                    call.respond(HttpStatusCode.NoContent)
                }
                /** Welche dieser Videos haben schon eine abspielbare Fassung? (Liste von IDs, höchstens 500) */
                post("/media/compat/missing") {
                    val caller = call.caller()
                    val ids = call.receive<List<String>>().take(500)
                    call.respond(ids.filter { !services.media.hasCompat(caller, it) })
                }
                get("/holidays") {
                    val caller = call.caller()
                    val perms = services.family.permissionsOf(caller.memberId, caller.role)
                    if ((perms[Module.HOLIDAYS] ?: PermissionLevel.NONE) == PermissionLevel.NONE && (perms[Module.COUNTDOWNS] ?: PermissionLevel.NONE) == PermissionLevel.NONE) throw forbidden()
                    val from = call.request.queryParameters["from"]?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: java.time.LocalDate.now()
                    val to = call.request.queryParameters["to"]?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: from.plusYears(1)
                    if (to.isBefore(from) || to.isAfter(from.plusYears(3))) throw badRequest("bad_range", "Zeitraum zu groß.")
                    call.respond(services.holidays.holidays(services.family.family(caller).bundesland, from, to))
                }
                put("/members/{id}/avatar") {
                    val body = call.receive<SetAvatarRequest>()
                    val caller = call.caller()
                    val result = services.family.setAvatar(caller, call.parameters["id"]!!, body.mediaId, services.media)
                    services.ws.notifyChanged(caller.familyId, services.sync.latestSeq(), null)
                    call.respond(result)
                }

                // ---------- Wetter ----------
                get("/infoscreen/view") { call.respond(services.infoscreenWeb.view(call.caller())) }

                // ---------- Müllabfuhr (0.9.0) ----------
                post("/waste/refresh") {
                    val caller = call.caller()
                    if (!caller.isParent) throw forbidden("Nur Eltern.")
                    services.rateLimiter.check("waste:" + caller.familyId, 10)
                    call.respond(WasteImportResult(services.extras.refreshWaste(caller.familyId, call.request.queryParameters["place"])))
                }
                post("/waste/import") {
                    val caller = call.caller()
                    if (!caller.isParent) throw forbidden("Nur Eltern.")
                    services.rateLimiter.check("waste:" + caller.familyId, 10)
                    call.respond(WasteImportResult(services.extras.importWaste(caller.familyId, call.receiveText(), call.request.queryParameters["place"])))
                }

                // ---------- Smart-Home über Home Assistant (0.9.0) ----------
                get("/smarthome") { call.respond(services.extras.status(call.caller())) }
                get("/smarthome/entities") { call.respond(services.extras.entities(call.caller())) }
                post("/smarthome/{entity}/{action}") {
                    val caller = call.caller()
                    services.rateLimiter.check("smart:" + caller.memberId, 60)
                    val action = call.parameters["action"]!!.takeIf { it in setOf("toggle", "on", "off") } ?: throw badRequest("bad_action", "Unbekannte Aktion.")
                    call.respond(services.extras.switch(caller, call.parameters["entity"]!!, action))
                }
                // ---------- Kindergeräte (0.13.0) ----------
                post("/guard/unlock") {
                    val caller = call.caller()
                    services.rateLimiter.check("guardpin:" + caller.memberId, 10)
                    call.respond(services.guard.unlock(caller, call.receive<GuardUnlockRequest>()))
                }
                post("/guard/live") {
                    val caller = call.caller()
                    services.rateLimiter.check("guardlive:" + caller.memberId, 10)
                    call.respond(services.guard.startLive(caller, call.receive<LiveStartRequest>()))
                }
                get("/guard/live/{id}") { call.respond(services.guard.info(call.caller(), call.parameters["id"]!!)) }
                post("/guard/live/{id}/state") { call.respond(services.guard.setState(call.caller(), call.parameters["id"]!!, call.receive<LiveStateUpdate>())) }
                put("/guard/live/{id}/frame") {
                    val caller = call.caller()
                    val bytes = call.receiveChannel().readRemaining(Guard.MAX_FRAME_BYTES.toLong() + 1).readByteArray()
                    call.respond(services.guard.putFrame(caller, call.parameters["id"]!!, bytes))
                }
                get("/guard/live/{id}/frame") {
                    val bytes = services.guard.frame(call.caller(), call.parameters["id"]!!)
                    call.response.header(HttpHeaders.CacheControl, "no-store")
                    if (bytes == null) call.respond(HttpStatusCode.NoContent) else call.respondBytes(bytes, ContentType.Image.JPEG)
                }

                // ---------- 0.10.0 ----------
                post("/smarthome/scenes/{id}/run") {
                    val caller = call.caller()
                    services.rateLimiter.check("smart:" + caller.memberId, 60)
                    call.respond(SceneRunResult(services.living.runScene(caller, call.parameters["id"]!!)))
                }
                get("/smarthome/motion-sensors") { call.respond(services.extras.motionSensors(call.caller())) }
                get("/infoscreen/motion") { call.respond(services.living.motion(call.caller())) }
                get("/pantry/lookup/{code}") {
                    val caller = call.caller()
                    services.rateLimiter.check("pantry:" + caller.memberId, 60)
                    call.respond(services.living.lookup(caller, call.parameters["code"]!!))
                }
                get("/admin/health") {
                    val caller = call.caller()
                    val check = call.request.queryParameters["check"] == "1"
                    if (check) services.rateLimiter.check("vercheck:" + caller.memberId, 10)
                    call.respond(services.living.health(caller, check))
                }
                get("/admin/update") {
                    val s = services.living.updateState(call.caller())
                    if (s == null) call.respond(HttpStatusCode.NoContent) else call.respond(s)
                }
                post("/admin/update") {
                    val caller = call.caller()
                    services.rateLimiter.check("srvupdate:" + caller.memberId, 5)
                    val s = services.living.requestUpdate(caller, call.receive())
                    if (s == null) call.respond(HttpStatusCode.NoContent) else call.respond(s)
                }
                post("/infoscreen/dayplan/{id}/{step}") {
                    val caller = call.caller()
                    services.rateLimiter.check("infoact:" + caller.memberId, 120)
                    services.infoscreenWeb.toggleDayPlan(caller, call.parameters["id"]!!, call.parameters["step"]!!)
                    services.ws.notifyChanged(caller.familyId, services.sync.latestSeq(), null)
                    call.respond(HttpStatusCode.NoContent)
                }
                post("/infoscreen/tasks/{id}/check") {
                    val caller = call.caller()
                    services.rateLimiter.check("infoact:" + caller.memberId, 120)
                    services.infoscreenWeb.checkTask(caller, call.parameters["id"]!!)
                    services.ws.notifyChanged(caller.familyId, services.sync.latestSeq(), null)
                    call.respond(HttpStatusCode.NoContent)
                }
                post("/infoscreen/shopping/{id}/check") {
                    val caller = call.caller()
                    services.rateLimiter.check("infoact:" + caller.memberId, 120)
                    services.infoscreenWeb.checkShopping(caller, call.parameters["id"]!!)
                    services.ws.notifyChanged(caller.familyId, services.sync.latestSeq(), null)
                    call.respond(HttpStatusCode.NoContent)
                }
                post("/infoscreen/shopping") {
                    val caller = call.caller()
                    services.rateLimiter.check("infoact:" + caller.memberId, 120)
                    services.infoscreenWeb.addShopping(caller, call.receive<WebAddShopping>().name)
                    services.ws.notifyChanged(caller.familyId, services.sync.latestSeq(), null)
                    call.respond(HttpStatusCode.NoContent)
                }
                get("/weather") {
                    val caller = call.caller()
                    call.respond(services.weather.weather(services.family.family(caller)))
                }
                // ---------- Benachrichtigungen (Abschnitt 11) ----------
                get("/notifications") {
                    val since = call.request.queryParameters["since"]?.toLongOrNull() ?: 0L
                    call.respond(services.notifications.list(call.caller(), since))
                }
                post("/notifications/read") {
                    services.notifications.markRead(call.caller(), call.receive())
                    call.respond(HttpStatusCode.NoContent)
                }
                post("/notifications/clear") {
                    services.notifications.clear(call.caller())
                    call.respond(HttpStatusCode.NoContent)
                }
                post("/notifications/test") {
                    val caller = call.caller()
                    services.rateLimiter.check("test:" + caller.memberId, 5)
                    services.notifications.test(caller)
                    call.respond(HttpStatusCode.NoContent)
                }
                get("/notifications/prefs/{member}") {
                    call.respond(services.notifications.prefs(call.caller(), call.parameters["member"]!!))
                }
                put("/notifications/prefs/{member}") {
                    call.respond(services.notifications.setPrefs(call.caller(), call.parameters["member"]!!, call.receive()))
                }

                // ---------- Standort, Karte, SOS (Abschnitt 3.7) ----------
                get("/map/config") { call.caller(); call.respond(MapConfig(config.mapStyleLight, config.mapStyleDark, config.mapSatellite, config.mapSatelliteAttribution.takeIf { config.mapSatellite != null }, config.mapStreetTiles, config.mapStreetAttribution)) }
                post("/location") {
                    val caller = call.caller()
                    services.rateLimiter.check("loc:" + caller.memberId, 30)
                    call.respond(services.locations.report(caller, call.receive()))
                }
                get("/location/latest") { call.respond(services.locations.latest(call.caller())) }
                get("/location/history/{member}") {
                    val q = call.request.queryParameters
                    val from = q["from"]?.toLongOrNull() ?: throw badRequest("bad_range", "from fehlt")
                    val to = q["to"]?.toLongOrNull() ?: throw badRequest("bad_range", "to fehlt")
                    call.respond(services.locations.history(call.caller(), call.parameters["member"]!!, from, to))
                }
                get("/location/settings") { call.respond(services.locations.settings(call.caller())) }
                put("/location/settings/{member}") {
                    call.respond(services.locations.updateSettings(call.caller(), call.parameters["member"]!!, call.receive()))
                }
                post("/sos") {
                    val caller = call.caller()
                    services.rateLimiter.check("sos:" + caller.memberId, 10)
                    call.respond(services.locations.sos(caller, call.receive()))
                }
                // ---------- Zahlen-Rommé: live auslegen (0.21.0) ----------
                post("/games/{id}/live") {
                    val caller = call.caller()
                    services.rateLimiter.check("rummy:" + caller.memberId, 400)
                    services.rummyLive.update(caller, call.parameters["id"]!!, call.receive())
                    call.respond(HttpStatusCode.NoContent)
                }
                get("/games/{id}/live") {
                    val live = services.rummyLive.current(call.caller(), call.parameters["id"]!!)
                    if (live == null) call.respond(HttpStatusCode.NoContent) else call.respond(live)
                }
                // ---------- Malen & Raten (0.25.0) ----------
                // 0.26.0: Rundenspiele für alle gleichzeitig (Stadt, Land, Fluss usw.)
                post("/games/{id}/party") {
                    val caller = call.caller()
                    services.rateLimiter.check("party:" + caller.memberId, 120)
                    call.respond(services.party.act(caller, call.parameters["id"]!!, call.receive()))
                }
                post("/games/{id}/draw") {
                    val caller = call.caller()
                    services.rateLimiter.check("draw:" + caller.memberId, 120)
                    call.respond(services.draw.act(caller, call.parameters["id"]!!, call.receive()))
                }
                post("/games/{id}/sketch") {
                    val caller = call.caller()
                    services.rateLimiter.check("sketch:" + caller.memberId, 400)
                    services.draw.live(caller, call.parameters["id"]!!, call.receive())
                    call.respond(HttpStatusCode.NoContent)
                }
                get("/games/{id}/sketch") {
                    val live = services.draw.current(call.caller(), call.parameters["id"]!!)
                    if (live == null) call.respond(HttpStatusCode.NoContent) else call.respond(live)
                }
                // ---------- App-Anrufe (WebRTC-Vermittlung) ----------
                post("/calls") {
                    val caller = call.caller()
                    services.rateLimiter.check("call:" + caller.memberId, 20)
                    call.respond(services.calls.start(caller, call.receive<StartCallRequest>().to))
                }
                get("/calls/{id}") {
                    call.respond(services.calls.info(call.caller(), call.parameters["id"]!!))
                }
                post("/calls/{id}/signal") {
                    val caller = call.caller()
                    services.rateLimiter.check("callsig:" + caller.memberId, 120)
                    services.calls.signal(caller, call.parameters["id"]!!, call.receive())
                    call.respond(HttpStatusCode.NoContent)
                }
                get("/calls/{id}/events") {
                    val after = call.request.queryParameters["after"]?.toIntOrNull() ?: 0
                    call.respond(services.calls.waitEvents(call.caller(), call.parameters["id"]!!, after))
                }
                post("/find-phone/{member}") {
                    val caller = call.caller()
                    services.rateLimiter.check("find:" + caller.memberId, 20)
                    call.respond(services.locations.findPhone(caller, call.parameters["member"]!!))
                }
                post("/devices/{member}/{action}") {
                    val caller = call.caller()
                    services.rateLimiter.check("device:" + caller.memberId, 30)
                    call.respond(services.locations.deviceCommand(caller, call.parameters["member"]!!, call.parameters["action"]!!))
                }
                get("/places/search") {
                    val caller = call.caller()
                    services.rateLimiter.check("places:" + caller.memberId, 30)
                    val q = call.request.queryParameters
                    call.respond(services.places.search(q["q"] ?: "", q["lat"]?.toDoubleOrNull(), q["lon"]?.toDoubleOrNull()))
                }
                get("/places/reverse") {
                    val caller = call.caller()
                    services.rateLimiter.check("places:" + caller.memberId, 30)
                    val q = call.request.queryParameters
                    val r = services.places.reverse(q["lat"]?.toDoubleOrNull() ?: throw badRequest("bad_point", "lat fehlt"), q["lon"]?.toDoubleOrNull() ?: throw badRequest("bad_point", "lon fehlt"))
                    if (r == null) call.respond(HttpStatusCode.NoContent) else call.respond(r)
                }

                // Ausführliches Wetter für die Wetter-Seite; ohne lat/lon für den Wohnort der Familie
                get("/weather/details") {
                    val caller = call.caller()
                    services.rateLimiter.check("weather:" + caller.memberId, 30)
                    val q = call.request.queryParameters
                    val fam = services.family.family(caller)
                    val lat = q["lat"]?.toDoubleOrNull() ?: fam.latitude
                    val lon = q["lon"]?.toDoubleOrNull() ?: fam.longitude
                    if (lat == null || lon == null) throw ApiException(HttpStatusCode.Conflict, "no_location", "Bitte zuerst den Wohnort unter „Mehr → Familie“ festlegen.")
                    call.respond(services.weather.details(lat, lon, q["name"]?.take(60) ?: fam.placeName ?: "Zuhause", fam.timezone))
                }

                get("/weather/at") {
                    val caller = call.caller()
                    services.rateLimiter.check("weather:" + caller.memberId, 30)
                    val q = call.request.queryParameters
                    val fam = services.family.family(caller)
                    call.respond(services.weather.weatherAt(
                        q["lat"]?.toDoubleOrNull() ?: throw badRequest("bad_point", "lat fehlt"),
                        q["lon"]?.toDoubleOrNull() ?: throw badRequest("bad_point", "lon fehlt"),
                        q["name"]?.take(60) ?: "Ort", fam.timezone,
                    ))
                }

                // ---------- Essensplan: Rezept-Import per Link, Bildsuche (Abschnitt 3.9) ----------
                post("/recipes/import") {
                    val caller = call.caller()
                    services.rateLimiter.check("import:" + caller.memberId, 10)
                    call.respond(services.recipes.import(caller, call.receive<RecipeImportRequest>().url))
                }
                get("/recipes/suggest") {
                    val caller = call.caller()
                    services.rateLimiter.check("suggest:" + caller.memberId, 30)
                    call.respond(services.recipes.suggest(caller, call.request.queryParameters["q"] ?: "", call.request.queryParameters["source"]))
                }
                get("/images/search") {
                    val caller = call.caller()
                    services.rateLimiter.check("imgsearch:" + caller.memberId, 20)
                    call.respond(services.recipes.searchImages(caller, call.request.queryParameters["q"] ?: ""))
                }
                get("/images/preview/{id}") {
                    val caller = call.caller()
                    services.rateLimiter.check("imgpreview:" + caller.memberId, 200)
                    val (bytes, mime) = services.recipes.preview(caller, call.parameters["id"]!!)
                    call.response.header(HttpHeaders.CacheControl, "private, max-age=3600")
                    call.respondBytes(bytes, runCatching { ContentType.parse(mime) }.getOrDefault(ContentType.Image.JPEG))
                }
                post("/images/import") {
                    val caller = call.caller()
                    services.rateLimiter.check("imgimport:" + caller.memberId, 20)
                    call.respond(services.recipes.importImage(caller, call.receive<ImageImportRequest>().id))
                }

                get("/geocode") {
                    val caller = call.caller()
                    services.rateLimiter.check("geo:" + caller.memberId, 20)
                    call.respond(services.weather.geocode(call.request.queryParameters["q"] ?: ""))
                }
            }
        }
    }
}


/** Dateien der Browser-Ansicht aus den Ressourcen; strenge Sicherheitsregeln (nur eigene Skripte, Kartenbilder per https). */
private const val MAPLIBRE = "/META-INF/resources/webjars/maplibre-gl/4.7.1/dist"

private suspend fun ApplicationCall.respondWebAsset(name: String, type: ContentType, dir: String = "/web") {
    val bytes = Services::class.java.getResourceAsStream("$dir/$name")?.use { it.readBytes() }
        ?: return respond(HttpStatusCode.NotFound)
    // Nur eigene Skripte; Kartenstil, Kartenkacheln und Schriften dürfen vom Kartendienst kommen (https).
    response.header("Content-Security-Policy",
        "default-src 'self'; script-src 'self'; worker-src 'self' blob:; style-src 'self'; img-src 'self' blob: data: https:; " +
            "connect-src 'self' ws: wss: https:; media-src 'self' blob:; frame-ancestors 'self'; base-uri 'none'; form-action 'none'")
    response.header("Permissions-Policy", "microphone=(self), camera=(), geolocation=()")
    response.header("X-Content-Type-Options", "nosniff")
    response.header("Referrer-Policy", "no-referrer")
    response.header(HttpHeaders.CacheControl, if (dir == "/web") "no-cache" else "public, max-age=604800")
    respondBytes(bytes, type.withCharset(Charsets.UTF_8))
}

/** versionCode der App (Header X-Fp-App); 0 bei sehr alten Apps und Browsern. */
fun io.ktor.server.application.ApplicationCall.appVersion(): Int = request.headers["X-Fp-App"]?.toIntOrNull() ?: 0
