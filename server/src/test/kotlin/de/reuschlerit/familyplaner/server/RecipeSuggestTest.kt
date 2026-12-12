package de.reuschlerit.familyplaner.server

import kotlin.test.Test
import kotlin.test.assertEquals

class RecipeSuggestTest {
    @Test
    fun parsesGaumenfreundinJson() {
        val json = """[{"link":"https://www.gaumenfreundin.de/nudeln/","title":{"rendered":"Nudeln &#8211; schnell &amp; gut"},
            "_embedded":{"wp:featuredmedia":[{"source_url":"https://x/full.jpg","media_details":{"sizes":{"medium":{"source_url":"https://x/m.jpg"}}}}]}}]"""
        val r = RecipeSuggestParser.gaumenfreundin(json)
        assertEquals(1, r.size)
        assertEquals("Nudeln – schnell & gut", r[0].title)
        assertEquals("https://x/m.jpg", r[0].image)
    }

    @Test
    fun parsesFamilienkostHtml() {
        val html = """<div><a href="https://www.familienkost.de/rezept_nudelauflauf.html"><img class="a" width="250" src="https://www.familienkost.de/images/n.jpg" alt="Nudelauflauf mit Gemüse" loading="lazy"></a>
            <a href="https://www.familienkost.de/rezept_nudelauflauf.html"><img src="https://www.familienkost.de/images/n.jpg" alt="Doppelt"></a>
            <a href="https://www.familienkost.de/artikel-kategorie-x.html"><img src="y.jpg" alt="Kein Rezept"></a></div>"""
        val r = RecipeSuggestParser.familienkost(html)
        assertEquals(listOf("Nudelauflauf mit Gemüse"), r.map { it.title })
        assertEquals("https://www.familienkost.de/images/n.jpg", r[0].image)
    }

    @Test
    fun parsesChefkochItemList() {
        val html = """<script type="application/ld+json">{"@context":"https://schema.org","@type":"ItemList","itemListElement":[
            {"@type":"ListItem","position":1,"url":"https://www.chefkoch.de/rezepte/123/Pasta.html","name":"Pasta &amp; Soße"}]}</script>
            <img src="https://img.chefkoch-cdn.de/rezepte/123/bilder/9/crop-640x800/pasta.jpg" srcset="https://img.chefkoch-cdn.de/rezepte/123/bilder/9/crop-240x300/pasta.jpg 240w">"""
        val r = RecipeSuggestParser.chefkoch(html)
        assertEquals("Pasta & Soße", r.single().title)
        assertEquals("https://img.chefkoch-cdn.de/rezepte/123/bilder/9/crop-240x300/pasta.jpg", r.single().image)
    }

    @Test
    fun parsesRealPagesIfPresent() {
        // Optional: echte Seiten aus FP_SUGGEST_SAMPLES (Ordner mit gf.json, fk.html, ck.html) prüfen
        val dir = System.getenv("FP_SUGGEST_SAMPLES") ?: return
        listOf("gaumenfreundin" to "gf.json", "familienkost" to "fk.html", "chefkoch" to "ck.html").forEach { (src, f) ->
            val file = java.io.File(dir, f)
            if (file.exists()) {
                val r = RecipeSuggestParser.parse(src, file.readText())
                println("$src: ${r.size} Treffer, ${r.count { it.image != null }} mit Bild, z. B. ${r.take(2)}")
                kotlin.test.assertTrue(r.isNotEmpty(), "$src ohne Treffer")
            }
        }
    }
}
