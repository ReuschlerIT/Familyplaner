package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.*
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.KSerializer
import kotlin.test.*

/** Familienspiele: reihum ziehen, nur wer dran ist; Kinder dürfen mitspielen. */
class GameServerTest {
    private val base = ApiInfo.BASE_PATH

    private class Ctx(val client: HttpClient, val papa: TokenResponse, val mama: TokenResponse, val lena: TokenResponse)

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
                block(Ctx(client, papa, join("Mama", Role.PARENT), join("Lena", Role.CHILD)))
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
        // Nach Mamas Zug ist Lena dran und bekommt Bescheid
        g = Words.guess(g, mama, "E", "Mama")
        assertTrue(c.push(c.mama.accessToken, RecordTypes.GAME, GameData.serializer(), g, id).accepted)
        assertEquals(lena, g.current)
        val n = c.client.get("$base/notifications") { bearerAuth(c.lena.accessToken) }.body<NotificationList>()
        assertTrue(n.items.any { it.kind == NotificationKind.GAME_TURN && it.deepLink == "familyplaner://open/game/$id" })
        // Löschen nur durch Ersteller oder Eltern – Lena darf Mamas Spiel nicht löschen
        suspend fun delete(token: String) = c.client.postJson("$base/sync/push", PushRequest(listOf(PushChange(id, RecordTypes.GAME, deleted = true))), token).body<PushResponse>().results.single()
        assertFalse(delete(c.lena.accessToken).accepted)
        assertTrue(delete(c.mama.accessToken).accepted)
    }
}
