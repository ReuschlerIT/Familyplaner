package de.reuschlerit.familyplaner.shared

import kotlin.test.*

class OfferMatcherTest {
    @Test
    fun offersAreRecognised() {
        listOf("Rispentomaten" to "Tomate", "KERRYGOLD Butter" to "Butter", "Frische Vollmilch 3,5 %" to "Milch", "Pizza Tomate Mozzarella" to "Pizza", "Erdnussbutter" to "Erdnussbutter",
            "COCA-COLA Cola" to "Cola", "FOL EPI Käsescheiben Classic" to "Käse", "Passierte Tomaten" to "Passierte Tomaten", "Speisequark" to "Quark", "Eier aus Bodenhaltung" to "Eier", "Äpfel rot" to "Apfel", "Küchenrolle 3-lagig" to "Küchenrolle")
            .forEach { (a, b) -> assertEquals(b, OfferMatcher.product(a)?.name, a) }
        listOf("Kartoffelsalat", "Buttermilch", "Granatapfel", "Akku-Stielstaubsauger", "Schweinefilet", "WECO Knallerbsen", "Bourbon Whiskey & Cola", "Sahne-Rolle Erdbeer-Sahne").forEach { assertNull(OfferMatcher.product(it), it) }
    }

    @Test
    fun itemsFindTheirOffers() {
        fun o(name: String, price: Double, old: Double? = null) = OfferDto("penny", name, price = price, oldPrice = old)
        val index = OfferMatcher.Index(listOf(o("Cherrytomaten", 1.99), o("Rispentomaten", 2.49, 3.49), o("Butter", 1.49), o("Buttergebäck", 0.99), o("Vogelfutter Mix", 3.0)))
        assertEquals(listOf("Rispentomaten", "Cherrytomaten"), index.forItem("500 g Tomaten").map { it.name })
        assertEquals(listOf("Butter"), index.forItem("Butter").map { it.name })
        assertEquals(listOf("Vogelfutter Mix"), index.forItem("Vogelfutter").map { it.name })
        assertTrue(index.forItem("Schrauben").isEmpty()); assertTrue(index.forItem("2").isEmpty())
    }

    @Test
    fun marketsAreUnique() = assertEquals(Markets.all.size, Markets.all.map { it.key }.toSet().size)
}
