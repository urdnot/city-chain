package com.cosmicpickle.citychain.ui.game

import org.junit.Assert.*
import org.junit.Test

class ImeResizePolicyTest {
    private val sizes = listOf(150, 90, 100, 70)
    private fun place(h: Int, ime: Boolean = true, base: Int? = null, closed: Int = 1500) =
        imePlacement(closed, h, ime, sizes, 8, base)

    @Test fun savedHeightMovesOnlyHistoryAndNeverForcesScrolling() {
        val old = placeSections(ImeScenario.A, 600, sizes, 8)
        val compact = listOf(150, 66, 100, 70)
        val next = placeSections(ImeScenario.A, 600, compact, 8, saved = 24)
        assertEquals(old.offsets.toMutableList().apply { this[0] -= 24 }, next.offsets)
        val exact = placeSections(ImeScenario.A, 426, compact, 8, saved = 24)
        assertEquals(8, exact.offsets[2] - exact.offsets[0] - compact[0])
        assertEquals(426, exact.offsets.last() + compact.last() + 8)
        val partial = placeSections(ImeScenario.A, 435, compact, 8, saved = 24)
        assertEquals(17, partial.offsets[2] - partial.offsets[0] - compact[0])
    }

    @Test fun wrappedHeaderUsesItsFullHeightAtTheScrollBoundary() {
        val wrapped = listOf(150, 130, 100, 70)
        val exact = imePlacement(1500, 490, true, wrapped, 8, 450)
        assertEquals(ImeScenario.A, exact.scenario)
        assertEquals(130 + 8, exact.offsets[0] - exact.offsets[1])
        val smaller = imePlacement(1500, 489, true, wrapped, 8, 450)
        assertEquals(ImeScenario.C, smaller.scenario)
        assertEquals(490, smaller.contentHeight)
    }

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
