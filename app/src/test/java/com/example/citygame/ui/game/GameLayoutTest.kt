package com.example.citygame.ui.game

import org.junit.Assert.*
import org.junit.Test

class GameLayoutTest {
    @Test fun measuredBoundaryPriorityAndClosedRecovery() {
        // Unequal components stand for wrapped history/message and a large score.
        val heights = listOf(150, 90, 100, 70)
        val compact = heights.sum() + 8 * 5
        val without = heights[0] + heights[2] + heights[3] + 8 * 4
        assertEquals(GameLayoutMode.Compact, gameLayoutInfo(true, compact, heights, 24, 8).mode)
        assertEquals(GameLayoutMode.CompactWithoutScore, gameLayoutInfo(true, compact - 1, heights, 24, 8).mode)
        assertEquals(GameLayoutMode.CompactWithoutScore, gameLayoutInfo(true, without, heights, 24, 8).mode)
        assertEquals(GameLayoutMode.ScrollWithoutScore, gameLayoutInfo(true, without - 1, heights, 24, 8).mode)
        val closedShort = gameLayoutInfo(false, without - 1, heights, 24, 8)
        assertTrue(closedShort.scoreVisible)
        assertTrue(closedShort.scrollable)
        assertEquals(GameLayoutMode.Full, gameLayoutInfo(false, 1000, heights, 24, 8).mode)
        assertEquals(GameLayoutMode.Compact, gameLayoutInfo(true, 1000, heights, 24, 8).mode)
    }
}
