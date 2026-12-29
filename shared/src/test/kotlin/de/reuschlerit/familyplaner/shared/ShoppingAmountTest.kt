package de.reuschlerit.familyplaner.shared

import kotlin.test.*

class ShoppingAmountTest {
    private fun p(s: String?) = ShoppingAmount.parse(s)

    @Test
    fun amountsAreReadAndWritten() {
        listOf("2 Stk." to "2 Stk.", "2 Stück" to "2 Stk.", "4x" to "4x", "4 ×" to "4x", "3" to "3x", "2 Pck." to "2 Packungen", "1.5 Liter" to "1,5 l", "500 Gramm" to "500 g", "2 EL" to "2 EL")
            .forEach { (a, b) -> assertEquals(b, p(a).toString(), a) }
        listOf(null, "", "etwas", "1/2 Bund", "0").forEach { assertNull(p(it), it) }
        ShoppingAmount.units.forEach { u -> listOf(1.0, 2.0).forEach { n -> assertEquals(ShoppingAmount(n, u), p(ShoppingAmount(n, u).toString())) } }
    }

    @Test
    fun stepsFitTheUnit() {
        listOf("2 Stk." to "3 Stk.", "500 g" to "600 g", "1,5 l" to "2 l", "1 Packung" to "2 Packungen").forEach { (a, b) -> assertEquals(b, p(a)!!.step(true).toString()) }
        listOf("2 Packungen" to "1 Packung", "500 g" to "450 g", "1 Stk." to "1 Stk.", "0,25 l" to "0,25 l").forEach { (a, b) -> assertEquals(b, p(a)!!.step(false).toString()) }
    }

    @Test
    fun amountBeforeTheNameIsSplitOff() {
        listOf("2 Stk. Zitronen" to ("Zitronen" to "2 Stk."), "4x Schnitzel" to ("Schnitzel" to "4x"), "500 ml Sahne" to ("Sahne" to "500 ml"), "1/2 Bund Petersilie" to ("Petersilie" to "1/2 Bund"),
            "Milch" to ("Milch" to null), "7up" to ("7up" to null)).forEach { (a, b) -> assertEquals(b, ShoppingAmount.split(a), a) }
        assertEquals("Milch" to "2", ShoppingAmount.split("Milch", "2"))
        assertEquals("Fleisch & Fisch", ShoppingCategories.guess("Schnitzel"))
    }
}
