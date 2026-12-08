package com.cosmicpickle.citychain.ui.scores

import org.junit.Assert.assertEquals
import org.junit.Test

class ScoreColumnTest {
    @Test fun sharedColumnIncludesExactFitAndIgnoresWiderScores() {
        assertEquals(64, inlineScoreWidth(listOf(65, 28, 64), 64))
        assertEquals(28, inlineScoreWidth(listOf(65, 28, 64), 63))
        assertEquals(0, inlineScoreWidth(listOf(65, 64), 63))
        assertEquals(0, inlineScoreWidth(emptyList(), 64))
    }
}
