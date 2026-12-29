package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import io.ktor.client.plugins.websocket.webSocketSession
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
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlin.test.*
import org.jetbrains.exposed.sql.selectAll

/** Familienspiele: reihum ziehen, nur wer dran ist; Kinder dürfen mitspielen. */
class GameServerTest {
    private val base = ApiInfo.BASE_PATH

    private class Ctx(val client: HttpClient, val papa: TokenResponse, val mama: TokenResponse, val lena: TokenResponse, val services: Services)

    private fun withFamily(block: suspend ApplicationTestBuilder.(Ctx) -> Unit) {
        val services = Services(ServerConfig.forTest())
        try {
            testApplication {
                application { familyplanerModule(services) }
                val client = createClient { install(ContentNegotiation) { json(FamilyJson) } }
                val code = services.family.createSetupCode()!!
                val papa = client.postJson("$base/setup", SetupRequest(code, "F", "Papa", "p@x.de", "geheim-passwort-123", "x")).body<TokenResponse>()
                client.patch("$base/family") { contentType(ContentType.Application.Json); bearerAuth(papa.accessToken); setBody(UpdateFamilyRequest(requireApproval = false)) }
                suspend fun join(name: String, role: Role): TokenResponse {
                    val inv = client.postJson("$base/invites", InviteCreateRequest(role, 60), papa.accessToken).body<InviteDto>()
                    return client.postJson("$base/auth/join", JoinRequest(inv.code!!, name, "#B45309", "x")).body<JoinResponse>().tokens!!
                }
                block(Ctx(client, papa, join("Mama", Role.PARENT), join("Lena", Role.CHILD), services))
            }
        } finally {
            services.close()
        }
    }

    private suspend fun HttpClient.postJson(path: String, body: Any, token: String? = null): HttpResponse = post(path) {
        contentType(ContentType.Application.Json); token?.let { bearerAuth(it) }; setBody(body)
    }

    private suspend fun <T> Ctx.push(token: String, type: String, ser: KSerializer<T>, data: T, id: String): PushResult =
        client.postJson("$base/sync/push", PushRequest(listOf(PushChange(id, type, FamilyJson.encodeToJsonElement(ser, data)))), token)
            .body<PushResponse>().results.single()

    private suspend fun Ctx.pull(token: String, since: Long = 0): PullResponse =
        client.get("$base/sync/pull?since=$since&limit=1000") { bearerAuth(token) }.body()

    private suspend fun Ctx.visible(token: String, type: String): List<RecordDto> =
        pull(token).records.filter { it.type == type && !it.deleted && it.data != null }

    /** 0.22.0: Ein junges Tier geht nicht vorzeitig (z. B. bei verstellter Geräteuhr); auch der Abschied zählt erst, wenn es so weit ist. */
    @Test
    fun petFarewellNeedsRealAge() = withFamily { c ->
        val id = java.util.UUID.randomUUID().toString(); val lena = c.lena
        val pet = PetWorld.newPet("cat", "Minka", lena.memberId, 1_000L)   // angebliches Alter zählt nicht
        assertTrue(c.push(lena.accessToken, RecordTypes.PET, PetData.serializer(), pet, id).accepted)
        val stored = FamilyJson.decodeFromJsonElement(PetData.serializer(), c.visible(lena.accessToken, RecordTypes.PET).single().data!!)
        assertTrue(c.push(lena.accessToken, RecordTypes.PET, PetData.serializer(), stored.copy(goodbye = listOf(lena.memberId)), id).accepted)
        assertEquals(emptyList(), FamilyJson.decodeFromJsonElement(PetData.serializer(), c.visible(lena.accessToken, RecordTypes.PET).single().data!!).goodbye)
        suspend fun remove(token: String) = c.client.postJson("$base/sync/push", PushRequest(listOf(PushChange(id, RecordTypes.PET, null, true))), token).body<PushResponse>().results.single().accepted
        assertFalse(remove(lena.accessToken)); assertEquals(1, c.visible(lena.accessToken, RecordTypes.PET).size)
        assertTrue(remove(c.papa.accessToken))
    }

    @Test
    fun onlyCurrentPlayerMoves() = withFamily { c ->
        val lena = c.lena.memberId; val mama = c.mama.memberId
        // Kind startet ein Spiel (Standardrecht für Familienspiele); Fremde als Mitspieler gehen nicht
        val kidGame = Games.new(GameKind.QUIZ, listOf(lena, mama), GameLevel.EASY, 1, lena)
        assertTrue(c.push(c.lena.accessToken, RecordTypes.GAME, GameData.serializer(), kidGame, java.util.UUID.randomUUID().toString()).accepted)
        assertFalse(c.push(c.lena.accessToken, RecordTypes.GAME, GameData.serializer(), kidGame.copy(players = listOf(lena, "fremd"), scores = emptyMap()),
            java.util.UUID.randomUUID().toString()).accepted)

        val id = java.util.UUID.randomUUID().toString()
        var g = Games.new(GameKind.WORDS, listOf(mama, lena), GameLevel.EASY, 2, mama)
        assertTrue(c.push(c.mama.accessToken, RecordTypes.GAME, GameData.serializer(), g, id).accepted)
        g = Words.startRound(g, mama, null, "Mama", 1)
        // Lena ist nicht dran
        assertFalse(c.push(c.lena.accessToken, RecordTypes.GAME, GameData.serializer(), g, id).accepted)
        assertTrue(c.push(c.mama.accessToken, RecordTypes.GAME, GameData.serializer(), g, id).accepted)
        // Alter Stand (gleicher Zugzähler) wird abgelehnt
        assertEquals("game_stale", c.push(c.mama.accessToken, RecordTypes.GAME, GameData.serializer(), g, id).error)
        assertEquals(2, c.visible(c.papa.accessToken, RecordTypes.GAME).size)
        // Nach Mamas Fehlversuch ist Lena dran und bekommt Bescheid (richtig geraten = weiter dran)
        g = Words.guess(g, mama, Words.LETTERS.first { it !in g.words!!.word }.toString(), "Mama")
        assertTrue(c.push(c.mama.accessToken, RecordTypes.GAME, GameData.serializer(), g, id).accepted)
        assertEquals(lena, g.current)
        val n = c.client.get("$base/notifications") { bearerAuth(c.lena.accessToken) }.body<NotificationList>()
        assertTrue(n.items.any { it.kind == NotificationKind.GAME_TURN && it.deepLink == "familyplaner://open/game/$id" })
        // Löschen nur durch Ersteller oder Eltern – Lena darf Mamas Spiel nicht löschen
        suspend fun delete(token: String) = c.client.postJson("$base/sync/push", PushRequest(listOf(PushChange(id, RecordTypes.GAME, deleted = true))), token).body<PushResponse>().results.single()
        assertFalse(delete(c.lena.accessToken).accepted)
        assertTrue(delete(c.mama.accessToken).accepted)
    }

    /** 0.25.0: Malen & Raten – Aktionen rechnet der Server aus, auch wenn mehrere gleichzeitig raten. */
    @Test
    fun drawAndGuess() = withFamily { c ->
        val lena = c.lena; val mama = c.mama; val papa = c.papa
        val id = java.util.UUID.randomUUID().toString()
        val g = Games.new(GameKind.DRAW, listOf(lena.memberId, mama.memberId, papa.memberId), GameLevel.EASY, 1, lena.memberId)
        assertTrue(c.push(lena.accessToken, RecordTypes.GAME, GameData.serializer(), g, id).accepted)
        val key = Draw.turnKey(g); val word = g.draw!!.offer[0]; val pic = listOf(DrawStroke(1, 12, listOf(0, 0, 400, 400)))
        suspend fun act(t: TokenResponse, a: DrawAction) = c.client.postJson("$base/games/$id/draw", a, t.accessToken)
        suspend fun state() = FamilyJson.decodeFromJsonElement(GameData.serializer(), c.visible(papa.accessToken, RecordTypes.GAME).single().data!!)
        assertEquals(400, act(mama, DrawAction(DrawActionKind.CHOOSE, key, word)).status.value)
        assertEquals(200, act(lena, DrawAction(DrawActionKind.CHOOSE, key, word)).status.value)
        // Zwischenstand: nur von der malenden Person
        val url = "$base/games/$id/sketch"
        c.client.postJson(url, DrawLive(id, key, pic), mama.accessToken)
        assertEquals(204, c.client.get(url) { bearerAuth(mama.accessToken) }.status.value)
        c.client.postJson(url, DrawLive(id, key, pic), lena.accessToken)
        assertEquals(pic, c.client.get(url) { bearerAuth(mama.accessToken) }.body<DrawLive>().strokes)
        assertEquals(200, act(lena, DrawAction(DrawActionKind.FINISH, key, strokes = pic)).status.value)
        val n = c.client.get("$base/notifications") { bearerAuth(mama.accessToken) }.body<NotificationList>()
        assertTrue(n.items.any { it.kind == NotificationKind.GAME_TURN && "was ist das" in it.text })
        // Zehn falsche Versuche gleichzeitig: keiner geht verloren
        kotlinx.coroutines.coroutineScope { repeat(5) { i -> listOf(mama, papa).forEach { p -> launch { assertEquals(200, act(p, DrawAction(DrawActionKind.GUESS, key, "falsch $i")).status.value) } } } }
        assertEquals(10, state().draw!!.guesses.size)
        // Direkt gespeicherte Punkte werden abgelehnt
        assertFalse(c.push(mama.accessToken, RecordTypes.GAME, GameData.serializer(), state().let { it.copy(moves = it.moves + 1, scores = mapOf(mama.memberId to 99)) }, id).accepted)
        assertEquals(200, act(mama, DrawAction(DrawActionKind.GUESS, key, word)).status.value)
        assertEquals(200, act(papa, DrawAction(DrawActionKind.GIVE_UP, key)).status.value)
        val after = state()
        assertEquals(mama.memberId, after.current); assertEquals(word, after.draw!!.last!!.word); assertEquals(15, after.score(mama.memberId)); assertEquals(5, after.score(lena.memberId))
        assertEquals(400, act(papa, DrawAction(DrawActionKind.GUESS, key, word)).status.value)
        val tablet = Caller(mama.memberId, "f", "d", Role.PARENT, gamesOnly = true)
        assertTrue(tablet.mayCall("POST", "$base/games/$id/draw") && tablet.mayCall("GET", url)); assertFalse(tablet.mayCall("GET", "$base/games/$id/draw"))
    }

    /** 0.26.0: Rundenspiele – alle geben gleichzeitig ab, nichts geht verloren; Einsprüche, Benachrichtigung und XP. */
    @Test
    fun partyRounds() = withFamily { c ->
        val lena = c.lena; val mama = c.mama; val papa = c.papa; val all = listOf(lena, mama, papa)
        suspend fun act(id: String, t: TokenResponse, a: PartyAction) = c.client.postJson("$base/games/$id/party", a, t.accessToken).status.value
        suspend fun state(id: String) = FamilyJson.decodeFromJsonElement(GameData.serializer(), c.visible(papa.accessToken, RecordTypes.GAME).single { it.id == id }.data!!)
        val id = java.util.UUID.randomUUID().toString()
        val g = Games.new(GameKind.ESTIMATE, all.map { it.memberId }, GameLevel.EASY, 2, lena.memberId)
        assertTrue(c.push(lena.accessToken, RecordTypes.GAME, GameData.serializer(), g, id).accepted)
        val v = g.party!!.now.questions.single().value
        assertEquals(400, act(id, mama, PartyAction(PartyActionKind.SUBMIT, "9-0", listOf("1"))))
        kotlinx.coroutines.coroutineScope { all.forEachIndexed { i, p -> launch { assertEquals(200, act(id, p, PartyAction(PartyActionKind.SUBMIT, Party.key(g), listOf((v + i).toString())))) } } }
        val s = state(id)
        assertEquals(2, s.round); assertEquals(3, s.party!!.last!!.entries.size); assertEquals(listOf(15, 5, 3), all.map { s.score(it.memberId) })
        // Direkt gespeicherte Punkte werden abgelehnt, abschließen darf nur, wer gestartet hat, oder Eltern
        assertFalse(c.push(mama.accessToken, RecordTypes.GAME, GameData.serializer(), s.copy(moves = s.moves + 1, scores = mapOf(mama.memberId to 99)), id).accepted)
        assertEquals(200, act(id, lena, PartyAction(PartyActionKind.SUBMIT, Party.key(s), listOf("5"))))
        assertEquals(200, act(id, papa, PartyAction(PartyActionKind.NEXT, Party.key(s))))
        assertTrue(state(id).finished && state(id).party!!.over)
        val n = c.client.get("$base/notifications") { bearerAuth(lena.accessToken) }.body<NotificationList>()
        assertTrue(n.items.any { it.kind == NotificationKind.GAME_TURN || it.kind == NotificationKind.GAME_OVER })
        assertTrue(Caller(mama.memberId, "f", "d", Role.PARENT, gamesOnly = true).mayCall("POST", "$base/games/$id/party"))
    }

    /** 0.25.0: Familien-Paare mit Fotos nur aus Alben, die alle Mitspielenden sehen dürfen. */
    @Test
    fun pairsUseOnlySharedPhotos() = withFamily { c ->
        fun uid() = java.util.UUID.randomUUID().toString()
        val png = java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(java.awt.image.BufferedImage(20, 20, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()
        suspend fun photos(album: String) = List(6) {
            val m = c.client.post("$base/media") { bearerAuth(c.papa.accessToken); contentType(ContentType.Image.PNG); setBody(png) }.body<MediaDto>().id
            assertTrue(c.push(c.papa.accessToken, RecordTypes.PHOTO, PhotoData.serializer(), PhotoData(album, m), uid()).accepted); m
        }
        val open = uid(); val secret = uid()
        assertTrue(c.push(c.papa.accessToken, RecordTypes.ALBUM, AlbumData.serializer(), AlbumData("Urlaub"), open).accepted)
        assertTrue(c.push(c.papa.accessToken, RecordTypes.ALBUM, AlbumData.serializer(), AlbumData("Geschenke", visibleTo = listOf(c.mama.memberId)), secret).accepted)
        val shared = photos(open); val hidden = photos(secret)
        suspend fun start(motifs: List<String>, with: TokenResponse): Pair<String, PushResult> { val id = uid()
            return id to c.push(c.papa.accessToken, RecordTypes.GAME, GameData.serializer(), Games.new(GameKind.PAIRS, listOf(c.papa.memberId, with.memberId), GameLevel.EASY, 1, c.papa.memberId, pairs = PairsSetup(motifs, true)), id) }
        assertTrue(start(shared, c.lena).second.accepted)
        assertEquals("bad_photos", start(hidden, c.lena).second.error)
        assertTrue(start(hidden, c.mama).second.accepted)
        assertEquals("bad_photos", start(List(6) { uid() }, c.mama).second.error)
        // Spiele-Tablet: nur Motive aus eigenen Spielen
        val tablet = Caller(c.lena.memberId, c.client.get("$base/family") { bearerAuth(c.papa.accessToken) }.body<FamilyDto>().id, "d", Role.CHILD, gamesOnly = true)
        assertNotNull(c.services.media.file(tablet, shared[0], true))
        assertFailsWith<ApiException> { c.services.media.file(tablet, hidden[0], true) }
        // 0.31.0: Foto-Rätsel nach denselben Regeln
        suspend fun riddle(photos: List<String>, with: TokenResponse) = c.push(c.papa.accessToken, RecordTypes.GAME, GameData.serializer(),
            Games.new(GameKind.PHOTO, listOf(c.papa.memberId, with.memberId), GameLevel.EASY, 1, c.papa.memberId, photos = photos), uid())
        assertEquals("bad_photos", riddle(hidden, c.lena).error)
        val more = photos(open)
        assertFailsWith<ApiException> { c.services.media.file(tablet, more[0], false) }
        assertTrue(riddle(more, c.lena).accepted)
        assertNotNull(c.services.media.file(tablet, more[0], false))
    }

    /** 0.31.0: Geheimwort – zu Beginn schauen alle ihr Wort an, danach bekommt nur die nächste Person Bescheid. Kartenstapel zählt nur echte Züge. */
    @Test
    fun secretWordAndCards() = withFamily { c ->
        val all = listOf(c.papa, c.mama, c.lena); val id = java.util.UUID.randomUUID().toString()
        suspend fun turns(t: TokenResponse) = c.client.get("$base/notifications") { bearerAuth(t.accessToken) }.body<NotificationList>().items.filter { it.kind == NotificationKind.GAME_TURN }
        var g = Games.new(GameKind.SECRET, all.map { it.memberId }, GameLevel.EASY, 1, c.papa.memberId)
        assertTrue(c.push(c.papa.accessToken, RecordTypes.GAME, GameData.serializer(), g, id).accepted)
        assertTrue(turns(c.lena).any { "Wort" in it.text } && turns(c.mama).any { "Wort" in it.text })
        assertEquals(400, c.client.postJson("$base/games/$id/party", PartyAction(PartyActionKind.SUBMIT, Party.key(g), listOf("x")), c.lena.accessToken).status.value)
        assertEquals(200, c.client.postJson("$base/games/$id/party", PartyAction(PartyActionKind.SUBMIT, Party.key(g), listOf("weich")), c.papa.accessToken).status.value)
        assertTrue(turns(c.mama).any { "Hinweis dran" in it.text } && turns(c.lena).none { "Hinweis dran" in it.text })
        val k = java.util.UUID.randomUUID().toString()
        g = Games.new(GameKind.CARDS, listOf(c.lena.memberId, Board.CPU), GameLevel.EASY, 1, c.lena.memberId)
        assertTrue(c.push(c.lena.accessToken, RecordTypes.GAME, GameData.serializer(), g, k).accepted)
        assertFalse(c.push(c.lena.accessToken, RecordTypes.GAME, GameData.serializer(), g.copy(moves = 1, scores = mapOf(c.lena.memberId to 90)), k).accepted)
        assertTrue(c.push(c.lena.accessToken, RecordTypes.GAME, GameData.serializer(), Cards.act(g, CardStep(0))!!, k).accepted)
    }

    /** 0.31.0: Zahlenschieber bringt nach jedem Spiel XP, die anderen Arcade-Spiele nicht. */
    @Test
    fun sliderGivesXp() = withFamily { c ->
        val me = c.lena.memberId
        suspend fun play(game: String, old: ArcadeScoreData?, score: Long): ArcadeScoreData { val s = Arcade.record(old, me, game, score, 5)
            assertTrue(c.push(c.lena.accessToken, RecordTypes.ARCADE_SCORE, ArcadeScoreData.serializer(), s, Arcade.idFor(game, me)).accepted); return s }
        suspend fun xp() = c.visible(c.lena.accessToken, RecordTypes.XP_ENTRY).map { FamilyJson.decodeFromJsonElement(XpEntryData.serializer(), it.data!!).xp }
        play("stack", null, 5000); assertEquals(emptyList(), xp())
        val a = play("slider", null, 3400); assertEquals(listOf(4), xp())
        play("slider", a, 100); assertEquals(1, xp().size)
        play("puzzle", null, 566); assertEquals(listOf(3, 4), xp().sorted())
    }

    /** 0.21.0: Zahlen-Rommé live – Zwischenstand nur für Mitspielende, nur von der Person am Zug. */
    @Test
    fun rummyLive() = withFamily { c ->
        val lena = c.lena.memberId; val mama = c.mama.memberId
        val id = java.util.UUID.randomUUID().toString()
        val g = Games.new(GameKind.RUMMY, listOf(lena, mama), GameLevel.EASY, 1, lena)
        assertTrue(c.push(c.lena.accessToken, RecordTypes.GAME, GameData.serializer(), g, id).accepted)
        val url = "$base/games/$id/live"
        assertEquals(204, c.client.get(url) { bearerAuth(c.mama.accessToken) }.status.value)
        val ws = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }
        val session = ws.webSocketSession("$base/ws?token=${c.mama.accessToken}")
        val mine = g.rummy!!.racks[0]
        // Die Anmeldung der Verbindung läuft nebenher: senden, bis sie steht
        val got = kotlinx.coroutines.withTimeout(10_000) {
            var ev: WsEvent? = null
            while (ev?.type != "rummy") {
                assertEquals(204, c.client.postJson(url, RummyLive(id, 0, listOf(mine.take(3))), c.lena.accessToken).status.value)
                kotlinx.coroutines.withTimeoutOrNull(300) { (session.incoming.receive() as? io.ktor.websocket.Frame.Text)?.let { ev = FamilyJson.decodeFromString(WsEvent.serializer(), String(it.data)) } }
            }
            ev!!.rummy!!
        }
        assertEquals(RummyLive(id, 0, listOf(mine.take(3)), rack = 11), got)
        assertEquals(got, c.client.get(url) { bearerAuth(c.mama.accessToken) }.body<RummyLive>())
        // Mama ist nicht dran: wird übergangen; Papa spielt nicht mit
        c.client.postJson(url, RummyLive(id, 0, emptyList()), c.mama.accessToken)
        assertEquals(got, c.client.get(url) { bearerAuth(c.mama.accessToken) }.body<RummyLive>())
        assertEquals(404, c.client.get(url) { bearerAuth(c.papa.accessToken) }.status.value)
        // Spiele-Tablets dürfen das auch, sonst aber nichts Neues
        val tablet = Caller(mama, "f", "d", Role.PARENT, gamesOnly = true)
        assertTrue(tablet.mayCall("GET", url) && tablet.mayCall("POST", url))
        assertFalse(tablet.mayCall("POST", "$base/games/$id/live/x"))
        // Nach dem Zug ist der Zwischenstand vorbei
        assertTrue(c.push(c.lena.accessToken, RecordTypes.GAME, GameData.serializer(), Rummy.draw(g)!!, id).accepted)
        assertEquals(204, c.client.get(url) { bearerAuth(c.mama.accessToken) }.status.value)
    }

    @Test
    fun boardGamesAndXp() = withFamily { c ->
        val lena = c.lena.memberId; val mama = c.mama.memberId
        val id = java.util.UUID.randomUUID().toString()
        var g = Games.new(GameKind.TICTACTOE, listOf(lena, mama), GameLevel.EASY, 1, lena)
        assertTrue(c.push(c.lena.accessToken, RecordTypes.GAME, GameData.serializer(), g, id).accepted)
        // Lena: 0, 1, 2 – Mama: 3, 4
        for (cell in listOf(0, 3, 1, 4)) {
            val who = if (g.current == lena) c.lena else c.mama
            g = Board.play(g, cell, null)!!
            assertTrue(c.push(who.accessToken, RecordTypes.GAME, GameData.serializer(), g, id).accepted, "Zug $cell")
        }
        // Mogeln: zwei Steine auf einmal oder Sieg ohne Reihe geht nicht
        val cheat = g.copy(moves = g.moves + 1, finished = true, scores = mapOf(lena to 0, mama to 1))
        assertFalse(c.push(c.lena.accessToken, RecordTypes.GAME, GameData.serializer(), cheat, id).accepted)
        g = Board.play(g, 2, null)!!
        assertTrue(c.push(c.lena.accessToken, RecordTypes.GAME, GameData.serializer(), g, id).accepted)
        assertTrue(g.finished)

        val xp = c.visible(c.papa.accessToken, RecordTypes.XP_ENTRY).map { FamilyJson.decodeFromJsonElement(XpEntryData.serializer(), it.data!!) }
        assertEquals(30, xp.single { it.memberId == lena }.xp)
        assertEquals(10, xp.single { it.memberId == mama }.xp)
        // XP darf kein Handy selbst schreiben
        assertFalse(c.push(c.lena.accessToken, RecordTypes.XP_ENTRY, XpEntryData.serializer(), XpEntryData(lena, 999, "x", XpKind.BONUS), "xp-fake").accepted)
        assertFalse(c.push(c.papa.accessToken, RecordTypes.XP_ENTRY, XpEntryData.serializer(), XpEntryData(lena, 999, "x", XpKind.BONUS), "xp-fake").accepted)

        // Aufgabe erledigt: 10 + 2 × 5 = 20 XP → Lena erreicht Level 2 und bekommt Bescheid
        val taskId = java.util.UUID.randomUUID().toString()
        val task = TaskData("Zimmer aufräumen", assigneeId = lena, points = 2)
        assertTrue(c.push(c.papa.accessToken, RecordTypes.TASK, TaskData.serializer(), task, taskId).accepted)
        assertTrue(c.push(c.papa.accessToken, RecordTypes.TASK, TaskData.serializer(), task.copy(doneAt = 1L, doneBy = lena), taskId).accepted)
        val mine = c.visible(c.lena.accessToken, RecordTypes.XP_ENTRY).map { FamilyJson.decodeFromJsonElement(XpEntryData.serializer(), it.data!!) }.filter { it.memberId == lena }
        assertEquals(50, mine.sumOf { it.xp })
        assertEquals(2, Levels.of(50).level)
        val n = c.client.get("$base/notifications") { bearerAuth(c.lena.accessToken) }.body<NotificationList>()
        assertTrue(n.items.any { it.kind == NotificationKind.LEVEL_UP })
        // Wieder geöffnet: XP der Aufgabe verschwinden
        assertTrue(c.push(c.papa.accessToken, RecordTypes.TASK, TaskData.serializer(), task, taskId).accepted)
        assertEquals(30, c.visible(c.lena.accessToken, RecordTypes.XP_ENTRY).map { FamilyJson.decodeFromJsonElement(XpEntryData.serializer(), it.data!!) }.filter { it.memberId == lena }.sumOf { it.xp })

        // Gegen den Computer
        val cpuId = java.util.UUID.randomUUID().toString()
        var cg = Games.new(GameKind.CONNECT4, listOf(lena, Board.CPU), GameLevel.HARD, 1, lena)
        assertTrue(c.push(c.lena.accessToken, RecordTypes.GAME, GameData.serializer(), cg, cpuId).accepted)
        val mid = Board.dropCell(cg.board!!, 3)!!
        val after = Board.place(cg.kind, cg.board!!, mid, 0)
        cg = Board.play(cg, mid, Board.cpuMove(cg.kind, after, 1, GameLevel.HARD))!!
        assertTrue(c.push(c.lena.accessToken, RecordTypes.GAME, GameData.serializer(), cg, cpuId).accepted)
        assertEquals(0, cg.turn)
    }

    @Test
    fun callPermissionAndPurge() = withFamily { c ->
        val lena = c.lena.memberId; val papa = c.papa.memberId
        // Anrufen: Kind erst nach Freigabe, Eltern immer
        assertEquals(403, c.client.postJson("$base/calls", StartCallRequest(papa), c.lena.accessToken).status.value)
        assertEquals(200, c.client.postJson("$base/calls", StartCallRequest(lena), c.papa.accessToken).status.value)
        val perms = c.client.get("$base/members/$lena/permissions") { bearerAuth(c.papa.accessToken) }.body<PermissionsDto>()
        assertEquals(PermissionLevel.NONE, perms.levels[Module.CALLS])
        c.client.put("$base/members/$lena/permissions") {
            contentType(ContentType.Application.Json); bearerAuth(c.papa.accessToken)
            setBody(PermissionsDto(lena, perms.levels + (Module.CALLS to PermissionLevel.WRITE)))
        }
        assertEquals(200, c.client.postJson("$base/calls", StartCallRequest(papa), c.lena.accessToken).status.value)

        // Lena hat Daten: Wunsch, XP aus Aufgabe, Chat mit Nachricht
        val wishId = java.util.UUID.randomUUID().toString()
        assertTrue(c.push(c.lena.accessToken, RecordTypes.WISH, WishData.serializer(), WishData(lena, "Fahrrad"), wishId).accepted)
        val taskId = java.util.UUID.randomUUID().toString()
        assertTrue(c.push(c.papa.accessToken, RecordTypes.TASK, TaskData.serializer(), TaskData("Müll", assigneeId = lena, doneAt = 1L, doneBy = lena), taskId).accepted)
        val chatId = java.util.UUID.randomUUID().toString()
        assertTrue(c.push(c.lena.accessToken, RecordTypes.CHAT, ChatData.serializer(), ChatData(memberIds = listOf(lena, papa), direct = true), chatId).accepted)
        val msgId = java.util.UUID.randomUUID().toString()
        assertTrue(c.push(c.lena.accessToken, RecordTypes.CHAT_MESSAGE, ChatMessageData.serializer(), ChatMessageData(chatId, "Hallo Papa"), msgId).accepted)
        assertTrue(c.visible(c.papa.accessToken, RecordTypes.XP_ENTRY).isNotEmpty())
        val before = c.pull(c.papa.accessToken).latestSeq

        // Letzter Elternteil? Nein (Mama ist da) – Papa ließe sich löschen, wir löschen aber Lena
        assertNull(c.services.purge.request(lena))
        // Sofort gesperrt
        assertEquals(401, c.client.get("$base/me") { bearerAuth(c.lena.accessToken) }.status.value)
        val res = c.services.purge.runPending()
        assertEquals(1, res.size)
        assertFalse(c.services.purge.exists(lena))

        // Handys bekommen die Löschungen beim Abgleich; Inhalte sind weg
        val changes = c.pull(c.papa.accessToken, before).records
        assertTrue(changes.any { it.id == wishId && it.deleted && it.data == null })
        assertTrue(changes.any { it.type == RecordTypes.XP_ENTRY && it.deleted })
        assertTrue(c.visible(c.papa.accessToken, RecordTypes.WISH).isEmpty())
        assertTrue(c.visible(c.papa.accessToken, RecordTypes.XP_ENTRY).none { FamilyJson.decodeFromJsonElement(XpEntryData.serializer(), it.data!!).memberId == lena })
        // Chat und Nachricht bleiben, die Aufgabe (gehört Papa) auch
        assertTrue(c.visible(c.papa.accessToken, RecordTypes.CHAT_MESSAGE).any { it.id == msgId })
        assertTrue(c.visible(c.papa.accessToken, RecordTypes.TASK).any { it.id == taskId })
        // Mitglied ist aus der Familie verschwunden
        assertTrue(c.client.get("$base/members") { bearerAuth(c.papa.accessToken) }.body<List<MemberDto>>().none { it.id == lena })
        assertEquals(0L, c.services.db.tx { Devices.selectAll().where { Devices.memberId eq lena }.count() })
        // Letzten Elternteil nicht löschbar
        assertNull(c.services.purge.request(c.mama.memberId))
        c.services.purge.runPending()
        assertNotNull(c.services.purge.request(papa))
    }

    @Test
    fun homeLayoutOnlyByParents() = withFamily { c ->
        val lena = c.lena.memberId
        val id = HomeLayoutData.idFor(lena)
        val layout = HomeLayoutData(lena, order = listOf("tasks", "calendar", "kid:tasks"), hidden = listOf("chat", " "), hiddenWidgets = listOf("weather"))
        // Kind darf seine Startseite nicht selbst festlegen
        assertFalse(c.push(c.lena.accessToken, RecordTypes.HOME_LAYOUT, HomeLayoutData.serializer(), layout, id).accepted)
        // Falsche ID wird abgelehnt
        assertFalse(c.push(c.papa.accessToken, RecordTypes.HOME_LAYOUT, HomeLayoutData.serializer(), layout, java.util.UUID.randomUUID().toString()).accepted)
        assertTrue(c.push(c.papa.accessToken, RecordTypes.HOME_LAYOUT, HomeLayoutData.serializer(), layout, id).accepted)
        // Das Kind bekommt die Vorgabe beim Abgleich (leere Einträge entfernt)
        val got = c.visible(c.lena.accessToken, RecordTypes.HOME_LAYOUT).single()
        val l = FamilyJson.decodeFromJsonElement(HomeLayoutData.serializer(), got.data!!)
        assertEquals(listOf("chat"), l.hidden)
        assertEquals(listOf("tasks", "calendar"), HomeLayouts.kidCards(l).take(0) + l.order.take(2))
        assertEquals("tasks", HomeLayouts.kidCards(l).first())
        assertTrue(l.locked)
    }

    @Test
    fun pushStatusForParents() = withFamily { c ->
        // Kinder sehen den Push-Status nicht
        assertEquals(HttpStatusCode.Forbidden, c.client.get("$base/members/push-status") { bearerAuth(c.lena.accessToken) }.status)
        val before = c.client.get("$base/members/push-status") { bearerAuth(c.papa.accessToken) }.body<PushStatusDto>()
        assertEquals(false, before.ready[c.lena.memberId])
        // Lenas Handy meldet eine Push-Adresse (ntfy eingerichtet)
        c.client.put("$base/devices/me/push") { contentType(ContentType.Application.Json); bearerAuth(c.lena.accessToken); setBody(PushEndpointRequest("https://ntfy.example.de/upTEST")) }
        val after = c.client.get("$base/members/push-status") { bearerAuth(c.papa.accessToken) }.body<PushStatusDto>()
        assertEquals(true, after.ready[c.lena.memberId])
        assertEquals(false, after.ready[c.mama.memberId])
    }
}
