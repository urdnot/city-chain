package com.example.citygame.ui.scores

import org.junit.Assert.*
import org.junit.Test

class ChainPlotTest {
    private fun plot(width: Int, values: List<Int> = List(500) { it }, density: Float = 1f) =
        ChainPlot(values, width, PlotRules(12 * density, 32 * density, 28 * density, .7f, 30, .9f))

    @Test fun emptyAndNarrow() {
        for (p in listOf(plot(0), plot(300, emptyList()))) {
            assertTrue(p.visible(0f).isEmpty())
            assertNull(p.peak(p.visible(0f)))
            assertEquals(0f, p.limit, 0f)
        }
        assertEquals(8f, plot(8).bar, 0f)
        assertEquals(1, plot(55).count)
        assertEquals(2, plot(56).count)
        assertEquals(19.6f, plot(56).bar, .001f)
    }

    @Test fun sparseAndCapped() {
        val one = plot(300, listOf(8))
        assertEquals(150f, one.center(0), 0f)
        assertEquals(32f, one.bar, 0f)
        val three = plot(300, listOf(3, 4, 5))
        assertEquals(listOf(50f, 150f, 250f), (0..2).map { three.center(it) })
        assertEquals(0f, three.limit, 0f)
        assertEquals(0f, plot(900, List(30) { 1 }).limit, 0f)
        assertEquals(30f, plot(900, List(31) { 1 }).limit, .001f)
        assertEquals(30, plot(900).count)
        assertEquals(31, plot(900).visible(15f).count())
    }

    @Test fun visiblePeakIncludesLastPixelAndZeros() {
        val p = plot(56, listOf(10, 5, 0, 5, 0))
        assertEquals(10, p.peak(p.visible(p.right(0) - 1f)))
        assertEquals(5, p.peak(p.visible(p.right(0).toFloat())))
        assertEquals(72f, p.height(1, 10, 160f), .001f)
        assertEquals(144f, p.height(1, 5, 160f), .001f)
        assertEquals(0f, p.height(2, 0, 160f), 0f)
        assertEquals(5, p.peak(p.visible(p.limit)))
        assertEquals(0, plot(30, listOf(0)).peak(0..0))
    }

    @Test fun resizeKeepsPartiallyVisibleGameAndNewestEnd() {
        val p = plot(300)
        val wide = plot(1400)
        assertEquals(21f, p.bar, .001f)
        assertEquals(490..499, p.visible(p.limit))
        val scroll = p.right(120) - 1f
        val anchor = p.anchor(scroll)
        assertEquals(scroll, p.offset(anchor), .001f)
        assertEquals(120, wide.visible(wide.offset(anchor)).first)
        assertEquals(wide.limit, wide.offset(p.anchor(p.limit)), 0f)
    }

    @Test fun fractionalDensityDoesNotAccumulateRoundingError() {
        val p = plot(721, density = 2.625f)
        assertEquals(9, p.count)
        assertEquals(491..499, p.visible(p.limit))
        assertEquals(721f - p.step / 2, p.center(499) - p.limit, .01f)
    }
}
