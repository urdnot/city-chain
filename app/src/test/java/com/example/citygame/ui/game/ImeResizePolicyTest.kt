package com.example.citygame.ui.game

import org.junit.Assert.*
import org.junit.Test

class ImeResizePolicyTest {
    private val sizes = listOf(150, 90, 100, 70)
    private fun place(h: Int, ime: Boolean = true, base: Int? = null, closed: Int = 1500) =
        imePlacement(closed, h, ime, sizes, 8, base)

    @Test fun upperTwoThirdsAndExactScenarioBoundaries() {
        val initial = place(1500, false)
        assertEquals(1000, initial.targetHeight)
        assertEquals(ImeScenario.A, place(450).scenario)
        assertEquals(ImeScenario.C, place(449).scenario)
        assertEquals(ImeScenario.C, place(352).scenario)
        val c = place(351)
        assertEquals(ImeScenario.C, c.scenario); assertTrue(c.offsets[1] < c.offsets[0])
        assertTrue(c.contentHeight > 351)
    }
    @Test fun successfulBaseSurvivesScrollingAndInvalidBaseFallsBack() {
        val a = place(900)
        assertEquals(place(1500, false, 900).offsets, a.offsets)
        assertEquals(ImeScenario.C, place(400, base = 900).scenario)
        assertTrue(place(300, base = 900).offsets.all { it >= 0 })
        assertEquals(900, place(1500, false, 900).targetHeight)
        assertEquals(1000, place(1500, false, 2000).targetHeight)
        assertEquals(1000, place(1500, false, 100).targetHeight)
        val large = place(400, false, closed = 400)
        assertEquals(450, large.contentHeight)
        assertTrue(large.offsets.all { it >= 0 })
    }
}
