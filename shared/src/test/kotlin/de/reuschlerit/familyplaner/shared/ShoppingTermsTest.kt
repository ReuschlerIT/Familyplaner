package de.reuschlerit.familyplaner.shared

import kotlin.test.*

class ShoppingTermsTest {
    @Test
    fun amountsDoNotMatter() {
        listOf("Milch", " milch ", "2 Milch", "2x Milch", "2 x Milch", "1 l Milch", "1,5 Liter Milch", "3 Packungen Milch", "500ml Milch")
            .forEach { assertEquals("milch", ShoppingTerms.key(it), it) }
        assertEquals("Mehl", ShoppingTerms.clean("500g Mehl"))
        assertEquals("Eier", ShoppingTerms.clean("10 Eier"))
        // Keine Menge: bleibt, wie es ist
        listOf("7up", "Lachs", "Glasreiniger", "Kaffee Nr. 1", "100", "Bund Petersilie").forEach { assertEquals(it, ShoppingTerms.clean(it)) }
        // „Glas“ und „Gramm“ nur als eigenes Wort
        assertEquals("Glasreiniger", ShoppingTerms.clean("2 Glasreiniger"))
        assertEquals("Gurken", ShoppingTerms.clean("2 Gurken"))
        assertEquals(ShoppingTermData.idFor("f", "a", "2x Milch"), ShoppingTermData.idFor("f", "a", "MILCH"))
        assertNotEquals(ShoppingTermData.idFor("f", "a", "Milch"), ShoppingTermData.idFor("f", "b", "Milch"))
        assertNotEquals(ShoppingTermData.idFor("f", "a", "Milch"), ShoppingTermData.idFor("g", "a", "Milch"))
    }

    @Test
    fun suggestsOftenUsedAndOwnTerms() {
        val terms = listOf(
            ShoppingTermData("Butter", 2), ShoppingTermData("Milch", 5), ShoppingTermData("Buttermilch", 9), ShoppingTermData("Senf", 0),
            ShoppingTermData("Hefe", 0, own = true), ShoppingTermData("Sekt", 8, hidden = true),
        )
        assertEquals(listOf("Buttermilch", "Milch", "Butter", "Hefe"), ShoppingTerms.suggest(terms, "").map { it.name })
        // Beim Tippen: Treffer am Wortanfang zuerst
        assertEquals(listOf("Milch", "Buttermilch"), ShoppingTerms.suggest(terms, "mil").map { it.name })
        assertEquals(listOf("Milch", "Buttermilch"), ShoppingTerms.suggest(terms, "2x mil").map { it.name })
        // Was schon auf der Liste steht, fehlt
        assertEquals(listOf("Butter", "Hefe"), ShoppingTerms.suggest(terms, "", listOf("2 milch", "Buttermilch")).map { it.name })
        assertEquals(1, ShoppingTerms.suggest(terms, "", limit = 1).size)
        assertTrue(ShoppingTerms.suggest(terms, "sekt").isEmpty())
    }
}
