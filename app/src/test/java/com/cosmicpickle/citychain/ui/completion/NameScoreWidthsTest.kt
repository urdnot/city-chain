package com.cosmicpickle.citychain.ui.completion

import org.junit.Assert.*
import org.junit.Test

class NameScoreWidthsTest {
    @Test fun shortScoreCapsNameAndLongerScoreTakesItsSpace() {
        val short = nameScoreWidths(1000, 100, 32, 288)
        val large = nameScoreWidths(1000, 400, 32, 288)
        assertFalse(short.stacked); assertEquals(700, short.field)
        assertFalse(large.stacked); assertEquals(568, large.field)
        assertEquals(1000, large.field + 32 + 400)
    }
    @Test fun narrowAndLargeTextKeepUsableFullWidthFallback() {
        assertTrue(nameScoreWidths(600, 400, 32, 288).stacked)
        assertTrue(nameScoreWidths(600, 100, 32, 576).stacked)
        assertEquals(600, nameScoreWidths(600, 1000, 32, 288).field)
        assertEquals(0, nameScoreWidths(0, 100, 32, 288).field)
    }
    @Test fun roundingNeverExceedsSeventyPercent() {
        for (width in 400..1500) {
            val result = nameScoreWidths(width, 40, 16, 100)
            assertFalse(result.stacked)
            assertTrue(result.field <= width * .7 + 1)
            assertTrue(result.field + 16 + 40 <= width)
        }
    }
}
