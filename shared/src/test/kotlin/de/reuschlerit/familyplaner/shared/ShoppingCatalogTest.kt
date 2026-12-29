package de.reuschlerit.familyplaner.shared

import kotlin.test.*

class ShoppingCatalogTest {
    @Test
    fun catalogIsConsistent() {
        assertTrue(ShoppingCatalog.all.size > 120)
        val twice = ShoppingCatalog.all.groupBy { ShoppingCatalog.key(it.name) }.filter { it.value.size > 1 }
        assertTrue(twice.isEmpty(), twice.toString())
        ShoppingCatalog.all.forEach { c ->
            assertTrue(c.category in ShoppingCategories.all, c.toString())
            assertTrue(c.name.first().isLetter() && c.emoji.none { it.isLetterOrDigit() }, c.toString())
            assertEquals(c.amount, ShoppingAmount.parse(c.amount)?.stored(), c.toString())
            assertEquals(c.name, ShoppingTerms.clean(c.name))
        }
    }

    @Test
    fun pluralAndAmountFindTheSameItem() {
        listOf("Bananen" to "Banane", "2 Äpfel" to "Apfel", "500 g Tomaten" to "Tomate", "kiwis" to "Kiwi", "Zwiebel" to "Zwiebeln", "Keks" to "Kekse")
            .forEach { (a, b) -> assertEquals(b, ShoppingCatalog.find(a)?.name, a) }
        assertEquals("Eis", ShoppingCatalog.find("Eis")?.name)
        assertEquals("Eier", ShoppingCatalog.find("Eier")?.name)
        assertNull(ShoppingCatalog.find("Schraubenzieher"))
    }

    @Test
    fun amountsAreReadAndWritten() {
        fun p(s: String) = ShoppingAmount.parse(s)
        assertEquals("2", p("2")!!.stored()); assertEquals("2 Stück", ShoppingAmount.show("2")); assertEquals("2", p("2x")!!.stored())
        assertEquals("2 Packungen", p("2 Pck.")!!.stored()); assertEquals("1 Packung", p("2 Packungen")!!.step(false).stored())
        assertEquals("1,5 l", p("1.5 Liter")!!.stored()); assertEquals("2 l", p("1,5 l")!!.step(true).stored())
        assertEquals("600 g", p("500 g")!!.step(true).stored()); assertEquals("450 g", p("500 g")!!.step(false).stored())
        assertEquals("1", p("1")!!.step(false).stored()); assertEquals("0,25 l", p("0,25 l")!!.step(false).stored())
        listOf("", "etwas", "1/2 Bund", "0").forEach { assertNull(p(it), it) }
        assertEquals("etwas", ShoppingAmount.show("etwas")); assertNull(ShoppingAmount.show(" "))
        assertEquals("Tomaten" to "500 g", ShoppingAmount.split("500 g Tomaten"))
        assertEquals("Milch" to "2", ShoppingAmount.split("Milch", "2")); assertEquals("Milch" to null, ShoppingAmount.split("Milch"))
    }

    @Test
    fun favoritesAndFrequentItemsComeFirst() {
        fun t(n: String, count: Int = 0, own: Boolean = false, hidden: Boolean = false) = ShoppingTermData(n, count, own, hidden, "l")
        val picks = ShoppingCatalog.picks(listOf(t("Bananen", 3), t("Katzenstreu", 1), t("Gurke", own = true), t("Butter", 9, hidden = true)))
        assertEquals(listOf("Gurke", "Bananen", "Katzenstreu"), picks.take(3).map { it.name })
        assertTrue(picks[0].favorite && !picks[1].favorite)
        assertEquals("🍌", picks[1].emoji)
        assertEquals(1, picks.count { ShoppingCatalog.key(it.name) == ShoppingCatalog.key("Banane") })
        assertFalse(picks.single { it.name == "Butter" }.favorite)
        assertEquals("Milch", ShoppingCatalog.search(picks, "2 l milch").first().name)
        assertEquals("Tomate", ShoppingCatalog.search(picks, "Tomaten").first().name)
        assertTrue(ShoppingCatalog.search(picks, "xyz").isEmpty())
    }

    @Test fun everyPhotoBelongsToAnItemAndHasASource() {
        val photos = java.io.File("../app/src/main/assets/shop").list().orEmpty().toSet()
        assertTrue(photos.isNotEmpty())
        val names = ShoppingCatalog.all.associateBy { ShoppingCatalog.key(it.name).replace(' ', '_') + ".webp" }
        assertEquals(emptySet(), photos - names.keys)
        val sources = java.io.File("../docs/produktfotos.md").readText()
        photos.forEach { assertTrue("| ${names.getValue(it).name} |" in sources, it) }
    }
}
