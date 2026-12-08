package com.cosmicpickle.citychain.ui.game

import org.junit.Assert.*
import org.junit.Test

class CorrectionPolicyTest {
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
