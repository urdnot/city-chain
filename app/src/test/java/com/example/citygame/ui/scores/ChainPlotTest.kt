package com.example.citygame.ui.scores

import org.junit.Assert.*
import org.junit.Test

class ChainPlotTest {
    @Test fun guideFollowsFirstVisibleMaximumIncludingPartialBars() {
        val p = ChainPlot(listOf(3, 8, 4, 8), 4f, 2f, .9f)
        fun peak(offset: Int, width: Int) = p.peak(p.visible(offset, width), offset)
        assertEquals(ChainPlot.Peak(8, 6), peak(0, 22))
        assertEquals(ChainPlot.Peak(8, 0), peak(9, 13))
        assertEquals(ChainPlot.Peak(8, 8), peak(10, 9))
        assertEquals(ChainPlot.Peak(4, 2), peak(10, 8))
        assertNull(peak(10, 2))
    }

    @Test fun guideUsesRoundedBarEdgeAndSkipsZeroOrEmptyHistory() {
        val p = ChainPlot(listOf(0, 0, 5), 5f, 2.5f, .9f)
        assertEquals(ChainPlot.Peak(5, 12), p.peak(p.visible(3, 13), 3))
        assertEquals(ChainPlot.Peak(0, 0), p.peak(p.visible(5, 10), 5))
        assertNull(ChainPlot(emptyList(), 4f, 2f, .9f).peak(IntRange.EMPTY, 0))
    }

    @Test fun scaleChangesOnlyAfterLastVisiblePixelLeaves() {
        val p = ChainPlot(listOf(10, 5, 0), 4f, 2f, .9f)
        assertEquals(0..1, p.visible(3, 7))
        assertEquals(72f, p.height(1, 10, 160f), .001f)
        assertEquals(1..1, p.visible(4, 8))
        assertEquals(144f, p.height(1, 5, 160f), .001f)
        assertEquals(2..2, p.visible(12, 4))
        assertEquals(0f, p.height(2, 0, 160f), 0f)
        assertTrue(p.visible(4, 2).isEmpty())
        assertTrue(ChainPlot(emptyList(), 4f, 2f, .9f).visible(0, 40).isEmpty())
    }

    @Test fun fractionalDensityDoesNotAccumulateRoundingError() {
        val p = ChainPlot(List(500) { it }, 5f, 2.5f, .9f)
        assertEquals(3748, p.width)
        assertEquals(499..499, p.visible(p.width - 1, 1))
    }
}
