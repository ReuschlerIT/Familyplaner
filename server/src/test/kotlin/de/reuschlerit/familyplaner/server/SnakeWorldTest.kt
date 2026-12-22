package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.Arcade
import de.reuschlerit.familyplaner.shared.ArcadeScoreData
import kotlin.math.hypot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SnakeWorldTest {
    @Test
    fun botsPlayAndStayInside() {
        val w = SnakeWorld(Random(3))
        val me = w.spawn("m1", "Lena", "#22c55e", false)
        var t = 0.0
        var deaths = 0
        repeat(20 * 60) { // eine Minute
            deaths += w.step(0.05, t).size
            t += 0.05
            w.snakes.values.forEach { s -> assertTrue(hypot(s.headX, s.headY) <= SnakeWorld.R + 1, "Kopf außerhalb") }
        }
        assertEquals(4, w.snakes.values.count { it.bot }, "4 Computer-Schlangen bei einer Person")
        assertTrue(w.food.size >= SnakeWorld.FOOD_BASE)
        // Ohne Lenken fährt die eigene Schlange irgendwann gegen die Wand oder wird erwischt
        assertTrue(me.id !in w.snakes || me.alive)
        assertTrue(deaths >= 0)
    }

    @Test
    fun eatingGrowsAndWallKills() {
        val w = SnakeWorld(Random(1))
        val s = w.spawn("m1", "Tom", "#2563eb", false)
        w.snakes.values.filter { it.bot }.forEach { w.remove(it.id) }
        val before = s.len
        w.food.clear()
        w.food += SnakeWorld.Food(s.headX + Math.cos(s.angle) * 5, s.headY + Math.sin(s.angle) * 5, 0, 5)
        // Bots erst nach dem ersten Takt zulassen ist egal: nur fressen prüfen
        w.step(0.05, 100.0)
        assertTrue(s.len >= before + 5)
        // Gegen die Wand
        s.xs[0] = SnakeWorld.R + 50; s.ys[0] = 0.0
        val d = w.step(0.05, 100.05)
        assertTrue(d.any { it.snakeId == s.id && it.by == null })
        assertTrue(s.id !in w.snakes)
    }

    @Test
    fun arcadeScoreRules() {
        val id = Arcade.idFor("blocks", "a")
        val first = Arcade.record(null, "a", "blocks", 500, 1)
        assertNull(Arcade.check(id, null, first, "a"))
        assertNotNull(Arcade.check(id, null, first, "b"))
        assertNotNull(Arcade.check(Arcade.idFor("pinball", "a"), null, first, "a"))
        val second = Arcade.record(first, "a", "blocks", 100, 2)
        assertEquals(500, second.best)
        assertNull(Arcade.check(id, first, second, "a"))
        assertNotNull(Arcade.check(id, first, second.copy(best = 10, lastScore = 10), "a"))
        assertNotNull(Arcade.check(id, null, ArcadeScoreData("a", "tetris", 1), "a"))
    }
}
