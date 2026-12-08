package com.cosmicpickle.citychain.ui.scores

import org.junit.Assert.*
import org.junit.Test

class ChainPlotTest {
    @Test fun axesReserveSpaceAndKeepPhysicalStrokeAcrossDensities() {
        for (density in listOf(1f, 2f, 2.625f)) {
            val width = (360 * density).toInt()
            val height = (160 * density).toInt()
            val line = (24 * density).toInt()
            val axes = ChartAxes(width, height, 2 * density, .9f, line)
            val p = plot(axes.plotWidth, density = density)
            val scale = axes.textScale(p.step, line * 4, line * 3, line * 3)
            val arrow = axes.arrowWidth(scale)
            assertEquals(2f, axes.stroke, 0f)
            assertEquals(line * scale, arrow, .001f)
            assertTrue(arrow > 0 && arrow + axes.gap <= height * .1f + .01f)
            assertTrue(axes.left >= arrow + axes.gap && axes.totalHeight - axes.bottom >= arrow + axes.gap)
            assertTrue(axes.right + axes.gap + arrow * .75f <= width)
            assertTrue(axes.top >= axes.gap + arrow * .75f)
            assertEquals(height.toFloat(), axes.bottom - axes.top, 0f)
            assertEquals(499, p.visible(p.limit).last)
            assertEquals(0, p.visible(0f).first)
        }
    }

    @Test fun emptyChartUsesReferenceTextAndNarrowWindowsStaySafe() {
        val axes = ChartAxes(300, 160, 2f, .9f, 18)
        val empty = plot(axes.plotWidth, emptyList())
        val one = plot(axes.plotWidth, listOf(0))
        assertEquals(axes.textScale(one.step, 9, 42, 56), axes.textScale(empty.step, 9, 42, 56), 0f)
        assertTrue(axes.textScale(empty.step, 9, 42, 56) > 0f)
        assertEquals(axes.plotWidth / 2f, one.center(0), 0f)
        for (width in listOf(0, 8)) {
            val narrow = ChartAxes(width, 160, 2f, .9f, 18)
            assertEquals(0, narrow.plotWidth)
            assertEquals(0f, narrow.textScale(0f, 9, 42, 56), 0f)
        }
    }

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
