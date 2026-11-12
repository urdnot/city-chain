package com.example.citygame.ui.game

import org.junit.Assert.*
import org.junit.Test

class CorrectionPolicyTest {
    @Test fun thresholdsBalanceAndFinalScrollRestoresScore() {
        val heights = listOf(150, 90, 100, 70)
        val full = heights.sum() + 24 * 5
        val compact = heights.sum() + 8 * 5
        val without = heights[0] + heights[2] + heights[3] + 8 * 4
        for ((h, mode) in listOf(full + 7 to GameLayoutMode.FullBalanced, full to GameLayoutMode.FullBalanced,
            full - 1 to GameLayoutMode.CompactBalanced, compact to GameLayoutMode.CompactBalanced,
            compact - 1 to GameLayoutMode.WithoutScoreBalanced, without to GameLayoutMode.WithoutScoreBalanced)) {
            val p = correctionPlacement(true, h, heights, 24, 8)
            assertEquals(mode, p.info.mode)
            assertFalse(p.info.scrollable)
            assertTrue(kotlin.math.abs(p.offsets.first() - (h - p.offsets.last() - heights.last())) <= 1)
        }
        val fallback = correctionPlacement(true, without - 1, heights, 24, 8)
        assertEquals(GameLayoutMode.FullScroll, fallback.info.mode)
        assertTrue(fallback.info.scoreVisible)
        assertTrue(fallback.info.scrollable)
        assertEquals(24f, fallback.gap)
        val closed = correctionPlacement(false, 900, heights, 24, 8)
        val stable = correctionPlacement(true, full, heights, 24, 8, closed)
        assertEquals(GameLayoutMode.Stable, stable.info.mode)
        assertEquals(closed.offsets, stable.offsets)
        assertEquals(GameLayoutMode.FullBalanced, correctionPlacement(true, full + 10, heights, 24, 8, closed).info.mode)
        assertEquals(GameLayoutMode.Full, correctionPlacement(false, 900, heights, 24, 8).info.mode)
    }

    @Test fun positionalZoomIsContinuousAndDoesNotUseLastAcceptedIndex() {
        fun sample(offset: Int) = historyFrame(listOf(Triple(4, -offset, 100), Triple(5, 100 - offset, 100), Triple(6, 200 - offset, 100)), 200, 100f)
        val start = sample(0)
        assertEquals(5, start.mainIndex)
        assertEquals(1f, start.items.single { it.index == 5 }.scale, .00001f)
        assertEquals(1f / 1.1f, start.items.single { it.index == 4 }.scale, .00001f)
        var previous = start.items.single { it.index == 6 }.scale
        for (offset in 1..50) {
            val item = sample(offset).items.single { it.index == 6 }
            assertTrue(item.scale >= previous && item.scale - previous < .003f)
            assertTrue(item.alpha in .9f..1f)
            previous = item.scale
        }
        assertEquals(6, sample(51).mainIndex)
        assertEquals(28.8f, 28.8f * sample(51).items.single { it.index == 6 }.scale, .001f)
    }
}
