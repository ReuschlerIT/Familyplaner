package de.reuschlerit.familyplaner.shared

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SoftBlurTest {
    @Test
    fun blur() {
        val w = 96; val h = 128
        // Einfarbig bleibt einfarbig
        val plain = IntArray(w * h) { 0xFF336699.toInt() }
        assertTrue(SoftBlur.blur(plain, w, h, 5).all { it == 0xFF336699.toInt() })
        // Harte Kante Schwarz/Weiß: danach keine Stufe mehr, die man vergrößert sehen würde; außen unverändert
        val edge = IntArray(w * h) { if (it % w < w / 2) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        val out = SoftBlur.blur(edge, w, h, 5)
        val row = (0 until w).map { out[10 * w + it] and 0xFF }
        assertEquals(0, row.first()); assertEquals(255, row.last())
        assertTrue(row.zipWithNext().all { (a, b) -> b >= a && abs(b - a) <= 24 }, "$row")
        // Feines Schachbrett verschwindet
        val board = IntArray(w * h) { if ((it % w + it / w) % 2 == 0) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        assertTrue(SoftBlur.blur(board, w, h, 5).all { (it and 0xFF) in 100..155 })
    }
}
