package de.reuschlerit.familyplaner.shared

import kotlin.test.Test
import kotlin.test.assertEquals

class InfoGridPackerTest {
    private fun cells(vararg c: Pair<Int, Int>) = c.map { InfoGridPacker.Cell(it.first, it.second) }

    @Test
    fun smallTilesStackNextToTallTile() {
        // 3 Spalten: Karte 2×2 links, daneben zwei kleine Kacheln übereinander
        val r = InfoGridPacker.pack(3, listOf(2 to 2, 1 to 1, 1 to 1, 1 to 1))
        assertEquals(cells(0 to 0, 0 to 2, 1 to 2, 2 to 0), r)
    }

    @Test
    fun fillsGapsAndClampsWidth() {
        val sizes = listOf(1 to 1, 3 to 1, 1 to 1, 5 to 0)
        val r = InfoGridPacker.pack(3, sizes)
        // zweite Kachel passt nicht mehr in Zeile 0, dritte füllt die Lücke daneben
        assertEquals(cells(0 to 0, 1 to 0, 0 to 1, 2 to 0), r)
        assertEquals(3, InfoGridPacker.rows(r, sizes))
    }
}
