package com.example.citygame.ui.game

import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Test

class ScorePopupGeometryTest {
    @Test fun fractionsAndBalanceBoundaries() {
        assertEquals(0f, scoreFraction(0, 50), 0f)
        assertEquals(.5f, scoreFraction(25, 50), 0f)
        assertEquals(1f, scoreFraction(Long.MAX_VALUE, 50), 0f)
        val debit = com.example.citygame.session.ScoreGainEvent("cross", 1, -50, 125)
        assertEquals(1f, scoreFraction(debit.before, 100), 0f)
        assertEquals(.75f, scoreFraction(debit.after, 100), 0f)
    }

    @Test fun adaptiveSizeAndFontLimits() {
        val rules = ScoreSpriteRules(12, 40.dp, 80.dp, 45, 18, 36)
        for ((side, expected, font) in listOf(Triple(320, 40f, 18f), Triple(360, 43.2f, 19.44f),
            Triple(600, 72f, 32.4f), Triple(800, 80f, 36f))) {
            val size = rules.size(side.dp)
            assertEquals(expected, size.value, .001f)
            assertEquals(font, rules.font(size).value, .001f)
        }
    }

    @Test fun bottomCenterTracksInputAtStartMiddleAndEnd() {
        for (density in listOf(1f, 2f, 2.625f)) {
            for (size in listOf(IntSize(81, 80), IntSize(144, 91))) {
                for (p in listOf(0f, .5f, 1f)) {
                    val offset = spritePosition(721, 300f, size, 72f * density, p)
                    assertEquals(360.5f, offset.x + size.width / 2f, .001f)
                    assertEquals(300f - 72f * density * p, offset.y + size.height, .001f)
                }
            }
        }
    }

    @Test fun longAmountsFitEvenAtPeakScale() {
        assertEquals(.9f, spriteScale(80, 320, 0f), .001f)
        assertEquals(1.05f, spriteScale(80, 320, .5f), .001f)
        assertEquals(320f, 700 * spriteScale(700, 320, .5f), .001f)
    }
}
