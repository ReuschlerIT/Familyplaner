package de.reuschlerit.familyplaner.shared

import kotlin.test.Test
import kotlin.test.assertEquals

class ShoppingEmojiTest {
    @Test
    fun picksHeadOfCompoundWords() {
        assertEquals("🧃", ShoppingEmoji.forItem("Apfelsaft"))
        assertEquals("🪥", ShoppingEmoji.forItem("Zahnpasta"))
        assertEquals("🍎", ShoppingEmoji.forItem("Äpfel"))
        assertEquals("🍝", ShoppingEmoji.forItem("Nudeln"))
        assertEquals("🐟", ShoppingEmoji.forItem("Fischstäbchen"))
        assertEquals("🥛", ShoppingEmoji.forItem("Milch"))
        assertEquals("🥚", ShoppingEmoji.forItem("Eier"))
        assertEquals("🍚", ShoppingEmoji.forItem("Reis"))
        assertEquals("🧻", ShoppingEmoji.forItem("Klopapier"))
        assertEquals("🛒", ShoppingEmoji.forItem("Geschenkband"))
    }
}
