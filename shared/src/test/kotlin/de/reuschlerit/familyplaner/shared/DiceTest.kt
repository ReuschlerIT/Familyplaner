package de.reuschlerit.familyplaner.shared

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DiceTest {
    @Test
    fun scoresFields() {
        assertEquals(25, Dice.score(DiceField.FULL_HOUSE, listOf(2, 2, 3, 3, 3)))
        assertEquals(0, Dice.score(DiceField.FULL_HOUSE, listOf(3, 3, 3, 3, 3)))
        assertEquals(30, Dice.score(DiceField.SMALL_STRAIGHT, listOf(1, 3, 2, 4, 6)))
        assertEquals(0, Dice.score(DiceField.SMALL_STRAIGHT, listOf(1, 2, 4, 5, 6)))
        assertEquals(40, Dice.score(DiceField.LARGE_STRAIGHT, listOf(6, 5, 4, 3, 2)))
        assertEquals(50, Dice.score(DiceField.FIVE_KIND, listOf(4, 4, 4, 4, 4)))
        assertEquals(17, Dice.score(DiceField.THREE_KIND, listOf(5, 5, 5, 1, 1)))
        assertEquals(0, Dice.score(DiceField.FOUR_KIND, listOf(5, 5, 5, 1, 1)))
        assertEquals(12, Dice.score(DiceField.SIXES, listOf(6, 6, 1, 2, 3)))
        assertEquals(15, Dice.score(DiceField.CHANCE, listOf(1, 2, 3, 4, 5)))
        val sheet = mapOf("ONES" to 3, "TWOS" to 6, "THREES" to 9, "FOURS" to 12, "FIVES" to 15, "SIXES" to 18)
        assertEquals(63, Dice.upper(sheet))
        assertEquals(63 + 35, Dice.total(sheet))
    }

    @Test
    fun fullGameIsValidAndFinishes() {
        val players = listOf("a", "b")
        var g = Games.new(GameKind.DICE, players, GameLevel.MEDIUM, 5, "a")
        assertNull(Games.validate(null, g, "a", false))
        val r = Random(7)
        var guard = 0
        while (!g.finished && guard++ < 500) {
            val who = g.current!!
            val rolled = Dice.roll(g, who, r)!!
            assertNull(Games.validate(g, rolled, who, false), "Wurf")
            g = rolled
            // festhalten + zweiter Wurf
            val held = g.copy(dice = Dice.toggleHold(g.dice!!, 0))
            val second = Dice.roll(held, who, r)!!
            assertEquals(held.dice!!.dice[0], second.dice!!.dice[0])
            assertNull(Games.validate(g, second, who, false), "zweiter Wurf")
            g = second
            val free = DiceField.entries.first { it.name !in g.dice!!.sheets[who].orEmpty() }
            val taken = Dice.take(g, who, free, who)!!
            assertNull(Games.validate(g, taken, who, false), "Eintragen")
            g = taken
        }
        assertTrue(g.finished)
        players.forEach { assertEquals(Dice.FIELDS, g.dice!!.sheets[it]!!.size) }
        assertEquals(Dice.total(g.dice!!.sheets["a"]!!), g.score("a"))
    }

    @Test
    fun rejectsCheating() {
        var g = Games.new(GameKind.DICE, listOf("a", "b"), GameLevel.MEDIUM, 5, "a")
        g = Dice.roll(g, "a", Random(1))!!
        // falsche Punkte
        val st = g.dice!!
        val fake = g.copy(moves = g.moves + 1, dice = st.copy(rolls = 0, sheets = st.sheets + ("a" to mapOf("CHANCE" to 99))))
        assertNotNull(Games.validate(g, fake, "a", false))
        // festgehaltenen Würfel verändern
        val h = g.copy(dice = Dice.toggleHold(st, 2))
        val bad = h.copy(moves = g.moves + 1, dice = h.dice!!.copy(rolls = 2, dice = h.dice!!.dice.mapIndexed { i, v -> if (i == 2) (v % 6) + 1 else v }))
        assertNotNull(Games.validate(g, bad, "a", false))
        // vierter Wurf
        var x = g
        repeat(2) { x = Dice.roll(x, "a", Random(2))!! }
        assertNull(Dice.roll(x, "a"))
        // nicht am Zug
        assertNull(Dice.roll(g, "b"))
        assertNotNull(Games.validate(g, Dice.roll(g, "a")!!, "b", false))
    }
}
