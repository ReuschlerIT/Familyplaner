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
import io.ktor.server.testing.testApplication
import kotlinx.serialization.KSerializer
import java.util.UUID
import kotlin.test.*

/** Version 0.28.0: mehrere benannte Einkaufslisten und Vorschläge aus oft eingegebenen Artikeln. */
class ShoppingListTest {
    private val base = ApiInfo.BASE_PATH

    private class Ctx(val services: Services, val client: HttpClient, val parent: TokenResponse, val kid: TokenResponse) {
        val family get() = parent.familyId
    }

    private fun withFamily(block: suspend (Ctx) -> Unit) {
        val services = Services(ServerConfig.forTest())
        try {
            testApplication {
                application { familyplanerModule(services) }
                val client = createClient { install(ContentNegotiation) { json(FamilyJson) } }
                suspend fun post(path: String, body: Any, token: String? = null): HttpResponse =
                    client.post(path) { contentType(ContentType.Application.Json); token?.let { bearerAuth(it) }; setBody(body) }
                val parent = post("$base/setup", SetupRequest(services.family.createSetupCode()!!, "F", "Papa", "p@x.de", "geheim-passwort-123", "x")).body<TokenResponse>()
                client.patch("$base/family") { contentType(ContentType.Application.Json); bearerAuth(parent.accessToken); setBody(UpdateFamilyRequest(requireApproval = false)) }
                val inv = post("$base/invites", InviteCreateRequest(Role.CHILD, 60), parent.accessToken).body<InviteDto>()
                val kid = post("$base/auth/join", JoinRequest(inv.code!!, "Lena", "#B45309", "x")).body<JoinResponse>().tokens!!
                block(Ctx(services, client, parent, kid))
            }
        } finally {
            services.close()
        }
    }

    private suspend fun Ctx.change(token: String, c: PushChange): PushResult = client.post("$base/sync/push") {
        contentType(ContentType.Application.Json); bearerAuth(token); setBody(PushRequest(listOf(c)))
    }.body<PushResponse>().results.single()

    private suspend fun <T> Ctx.push(token: String, type: String, ser: KSerializer<T>, data: T, id: String = UUID.randomUUID().toString()) =
        change(token, PushChange(id, type, FamilyJson.encodeToJsonElement(ser, data)))

    private suspend fun Ctx.item(name: String, listId: String? = null, id: String = UUID.randomUUID().toString()): String =
        id.also { assertTrue(push(parent.accessToken, RecordTypes.SHOPPING_ITEM, ShoppingItemData.serializer(), ShoppingItemData(name, listId = listId), id).accepted) }

    private suspend fun <T> Ctx.all(type: String, ser: KSerializer<T>, token: String = parent.accessToken): Map<String, T> =
        client.get("$base/sync/pull?since=0&limit=1000") { bearerAuth(token) }.body<PullResponse>().records
            .filter { it.type == type && !it.deleted && it.data != null }.associate { it.id to FamilyJson.decodeFromJsonElement(ser, it.data!!) }

    private suspend fun Ctx.terms() = all(RecordTypes.SHOPPING_TERM, ShoppingTermData.serializer()).values.toList()

    @Test
    fun milkOnTwoListsIsSuggestedEvenAfterDeletingAList() = withFamily { c ->
        val lists = listOf("Wocheneinkauf", " Geburtstag ").map { n ->
            UUID.randomUUID().toString().also { assertTrue(c.push(c.parent.accessToken, RecordTypes.SHOPPING_LIST, ShoppingListData.serializer(), ShoppingListData(n), it).accepted) }
        }
        assertEquals(setOf("Wocheneinkauf", "Geburtstag"), c.all(RecordTypes.SHOPPING_LIST, ShoppingListData.serializer()).values.map { it.name }.toSet())
        val first = c.item("Milch", lists[0]); c.item("2x milch", lists[1]); c.item("Kerzen", lists[1])
        // Liste mit Eintrag löschen
        assertTrue(c.change(c.parent.accessToken, PushChange(first, RecordTypes.SHOPPING_ITEM, null, deleted = true)).accepted)
        assertTrue(c.change(c.parent.accessToken, PushChange(lists[0], RecordTypes.SHOPPING_LIST, null, deleted = true)).accepted)
        val terms = c.terms()
        assertEquals(2, terms.single { it.name == "Milch" }.count)
        assertEquals(listOf("Milch"), ShoppingTerms.suggest(terms, "").map { it.name })
        // Abhaken und Umsortieren zählt nicht mit
        val id = c.item("Brot"); c.item("Brot", lists[1], id)
        assertEquals(1, c.terms().single { it.name == "Brot" }.count)
    }

    @Test
    fun ownTermsCanBeAddedAndRemoved() = withFamily { c ->
        val f = c.family
        val ser = ShoppingTermData.serializer()
        suspend fun put(t: ShoppingTermData, id: String = ShoppingTermData.idFor(f, t.name), token: String = c.parent.accessToken) = c.push(token, RecordTypes.SHOPPING_TERM, ser, t, id).accepted
        // Zähler lassen sich nicht von außen setzen
        assertTrue(put(ShoppingTermData("Hafermilch", count = 99, own = true)))
        assertEquals(0, c.terms().single().count)
        assertEquals(listOf("Hafermilch"), ShoppingTerms.suggest(c.terms(), "").map { it.name })
        // Falsche ID, leerer Name und Kinder nur mit Leserecht: abgelehnt
        assertFalse(put(ShoppingTermData("Butter", own = true), UUID.randomUUID().toString()))
        assertFalse(put(ShoppingTermData("  ", own = true)))
        assertFalse(put(ShoppingTermData("Bonbons", own = true), token = c.kid.accessToken))
        assertFalse(c.push(c.kid.accessToken, RecordTypes.SHOPPING_LIST, ShoppingListData.serializer(), ShoppingListData("Meins")).accepted)
        // Entfernt bleibt entfernt, auch wenn weiter eingekauft wird
        assertTrue(put(ShoppingTermData("Hafermilch", own = true, hidden = true)))
        c.item("Hafermilch"); c.item("Hafermilch"); c.item("Hafermilch")
        assertTrue(ShoppingTerms.suggest(c.terms(), "").isEmpty())
        // Wieder hinzugefügt: der Zähler lief weiter
        assertTrue(put(ShoppingTermData("Hafermilch", own = true)))
        assertEquals(3, ShoppingTerms.suggest(c.terms(), "").single().count)
    }

    @Test
    fun olderAppsKeepTheListOfAnItem() = withFamily { c ->
        val list = UUID.randomUUID().toString()
        assertTrue(c.push(c.parent.accessToken, RecordTypes.SHOPPING_LIST, ShoppingListData.serializer(), ShoppingListData("Baumarkt"), list).accepted)
        val id = c.item("Farbe", list)
        val ser = ShoppingItemData.serializer()
        // Ältere App (ohne listId) hakt ab: einmal als Kind mit Leserecht, einmal als Elternteil
        assertTrue(c.push(c.kid.accessToken, RecordTypes.SHOPPING_ITEM, ser, ShoppingItemData("Farbe", checked = true), id).accepted)
        assertEquals(ShoppingItemData("Farbe", checked = true, listId = list), c.all(RecordTypes.SHOPPING_ITEM, ser)[id])
        assertTrue(c.push(c.parent.accessToken, RecordTypes.SHOPPING_ITEM, ser, ShoppingItemData("Farbe"), id).accepted)
        assertEquals(list, c.all(RecordTypes.SHOPPING_ITEM, ser)[id]!!.listId)
        // Verschieben auf die Hauptliste geht mit deren fester Kennung; Kinder mit Leserecht dürfen es nicht
        val main = ShoppingListData.defaultId(c.family)
        assertFalse(c.push(c.kid.accessToken, RecordTypes.SHOPPING_ITEM, ser, ShoppingItemData("Farbe", listId = main), id).accepted)
        c.item("Farbe", main, id)
        assertEquals(main, c.all(RecordTypes.SHOPPING_ITEM, ser)[id]!!.listId)
    }

    @Test
    fun existingItemsAreCountedOnceAfterTheUpdate() = withFamily { c ->
        // Stand vor dem Update: Einträge ohne Zählung (vom Server angelegt), einer davon schon gelöscht
        val ser = ShoppingItemData.serializer()
        val ids = listOf("Eier", "eier", "Eier").map { n ->
            UUID.randomUUID().toString().also { c.services.sync.systemUpsert(c.family, RecordTypes.SHOPPING_ITEM, it, "", FamilyJson.encodeToString(ser, ShoppingItemData(n))) }
        }
        c.services.sync.systemUpsert(c.family, RecordTypes.SHOPPING_ITEM, ids[0], "", null, deleted = true)
        c.services.living.monitor()
        assertEquals(ShoppingTermData("Eier", 3), c.terms().single())
        c.services.living.monitor()
        c.item("Eier")
        assertEquals(4, c.terms().single().count)
    }
}
