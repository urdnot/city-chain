package com.example.citygame.ui.game

import org.junit.Assert.*
import org.junit.Test

class LandscapeGameLayoutTest {
    @Test fun gapsShrinkUntilExactBoundaryThenScrollWithoutHidingScore() {
        // Band is dominated by history: 150 + 60 + 3 * gap.
        val roomy = landscapePlacement(400, 150, 50, 40, 60, 8, 24)
        assertEquals(24, roomy.gap); assertFalse(roomy.scrolls); assertEquals(400, roomy.height)
        val squeezed = landscapePlacement(240, 150, 50, 40, 60, 8, 24)
        assertEquals(10, squeezed.gap); assertFalse(squeezed.scrolls)
        assertFalse(landscapePlacement(234, 150, 50, 40, 60, 8, 24).scrolls)
        val scrolling = landscapePlacement(233, 150, 50, 40, 60, 8, 24)
        assertTrue(scrolling.scrolls); assertEquals(234, scrolling.height); assertEquals(8, scrolling.gap)
    }
    @Test fun tallFeedbackDeterminesBandAndCurrentViewportRestoresA() {
        val small = landscapePlacement(250, 100, 70, 130, 60, 8, 24)
        assertTrue(small.scrolls); assertEquals(208, small.band)
        val large = landscapePlacement(500, 100, 70, 130, 60, 8, 24)
        assertFalse(large.scrolls); assertEquals(24, large.gap)
        assertEquals(large, landscapePlacement(500, 100, 70, 130, 60, 8, 24))
    }
}
