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

/** Mehrere benannte Einkaufslisten (0.28.0) und Vorschläge je Liste (0.28.1). */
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

    private suspend fun Ctx.terms() = all(RecordTypes.SHOPPING_SUGGESTION, ShoppingTermData.serializer()).values.toList()

    @Test
    fun suggestionsBelongToOneListAndSurviveClearing() = withFamily { c ->
        val (week, party) = listOf("Wocheneinkauf", " Geburtstag ").map { n ->
            UUID.randomUUID().toString().also { assertTrue(c.push(c.parent.accessToken, RecordTypes.SHOPPING_LIST, ShoppingListData.serializer(), ShoppingListData(n), it).accepted) }
        }
        assertEquals(setOf("Wocheneinkauf", "Geburtstag"), c.all(RecordTypes.SHOPPING_LIST, ShoppingListData.serializer()).values.map { it.name }.toSet())
        suspend fun hints(list: String) = ShoppingTerms.suggest(c.terms().filter { it.listId == list }, "").map { it.name to it.count }
        suspend fun remove(type: String, id: String) = assertTrue(c.change(c.parent.accessToken, PushChange(id, type, null, deleted = true)).accepted)
        val items = listOf(c.item("Brot", week), c.item("Milch", week)); c.item("Kerzen", party); c.item("Sekt")
        assertEquals(listOf("Brot" to 1, "Milch" to 1), hints(week))
        // Liste leeren: Vorschläge bleiben, der Zähler läuft beim nächsten Einkauf weiter
        items.forEach { remove(RecordTypes.SHOPPING_ITEM, it) }
        val milk = c.item("2x milch", week)
        assertEquals(listOf("Milch" to 2, "Brot" to 1), hints(week))
        assertEquals(listOf("Kerzen" to 1), hints(party))
        assertEquals(listOf("Sekt" to 1), hints(ShoppingListData.defaultId(c.family)))
        // Verschieben zählt nicht als neue Eingabe
        c.item("2x milch", party, milk)
        assertEquals(listOf("Kerzen" to 1), hints(party))
        // Liste gelöscht: ihre Vorschläge auch, die der anderen bleiben
        remove(RecordTypes.SHOPPING_LIST, party)
        assertTrue(hints(party).isEmpty())
        assertEquals(2, hints(week).size)
    }

    @Test
    fun ownTermsCanBeAddedAndRemoved() = withFamily { c ->
        val f = c.family
        val main = ShoppingListData.defaultId(f)
        val ser = ShoppingTermData.serializer()
        suspend fun put(t: ShoppingTermData, id: String = ShoppingTermData.idFor(f, t.listId, t.name), token: String = c.parent.accessToken) = c.push(token, RecordTypes.SHOPPING_SUGGESTION, ser, t, id).accepted
        // Zähler lassen sich nicht von außen setzen
        assertTrue(put(ShoppingTermData("Hafermilch", count = 99, own = true, listId = main)))
        assertEquals(0, c.terms().single().count)
        assertEquals(listOf("Hafermilch"), ShoppingTerms.suggest(c.terms(), "").map { it.name })
        // Falsche ID, leerer Name und Kinder nur mit Leserecht: abgelehnt
        assertFalse(put(ShoppingTermData("Butter", own = true, listId = main), UUID.randomUUID().toString()))
        assertFalse(put(ShoppingTermData("  ", own = true, listId = main)))
        assertFalse(put(ShoppingTermData("Bonbons", own = true, listId = main), token = c.kid.accessToken))
        assertFalse(c.push(c.kid.accessToken, RecordTypes.SHOPPING_LIST, ShoppingListData.serializer(), ShoppingListData("Meins")).accepted)
        // Ohne Liste und im Format von 0.28.0: abgelehnt
        assertFalse(put(ShoppingTermData("Butter", own = true)))
        assertFalse(c.push(c.parent.accessToken, RecordTypes.SHOPPING_TERM, ser, ShoppingTermData("Butter", own = true, listId = main)).accepted)
        // Entfernt bleibt entfernt, auch wenn weiter eingekauft wird
        assertTrue(put(ShoppingTermData("Hafermilch", own = true, hidden = true, listId = main)))
        c.item("Hafermilch"); c.item("Hafermilch"); c.item("Hafermilch")
        assertTrue(ShoppingTerms.suggest(c.terms(), "").isEmpty())
        // Wieder hinzugefügt: der Zähler lief weiter
        assertTrue(put(ShoppingTermData("Hafermilch", own = true, listId = main)))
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
        // Gemeinsame Vorschläge aus 0.28.0: eigene kommen auf die Hauptliste, entfernte bleiben entfernt
        val main = ShoppingListData.defaultId(c.family)
        val shop = UUID.randomUUID().toString()
        c.services.sync.systemUpsert(c.family, RecordTypes.SHOPPING_LIST, shop, "", FamilyJson.encodeToString(ShoppingListData.serializer(), ShoppingListData("Baumarkt")))
        listOf("Farbe", "Eier").forEach { n ->
            c.services.sync.systemUpsert(c.family, RecordTypes.SHOPPING_ITEM, UUID.randomUUID().toString(), "", FamilyJson.encodeToString(ser, ShoppingItemData(n, listId = shop)))
        }
        listOf(ShoppingTermData("Eier", 4), ShoppingTermData("Hefe", own = true), ShoppingTermData("Farbe", 1, hidden = true)).forEach {
            c.services.sync.systemUpsert(c.family, RecordTypes.SHOPPING_TERM, UUID.randomUUID().toString(), "", FamilyJson.encodeToString(ShoppingTermData.serializer(), it))
        }
        c.services.living.monitor()
        assertEquals(setOf(ShoppingTermData("Eier", 3, listId = main), ShoppingTermData("Hefe", own = true, listId = main),
            ShoppingTermData("Eier", 1, listId = shop), ShoppingTermData("Farbe", 1, hidden = true, listId = shop)), c.terms().toSet())
        assertTrue(c.all(RecordTypes.SHOPPING_TERM, ShoppingTermData.serializer()).isEmpty())
        // Nur einmal
        c.services.living.monitor()
        c.item("Eier")
        assertEquals(4, c.terms().single { it.name == "Eier" && it.listId == main }.count)
        assertEquals(4, c.terms().size)
    }
}
