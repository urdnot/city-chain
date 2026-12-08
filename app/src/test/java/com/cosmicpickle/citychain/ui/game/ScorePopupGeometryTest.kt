package com.cosmicpickle.citychain.ui.game

import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Test

class ScorePopupGeometryTest {
    @Test fun fractionsAndBalanceBoundaries() {
        assertEquals(0f, scoreFraction(0, 50), 0f)
        assertEquals(.5f, scoreFraction(25, 50), 0f)
        assertEquals(1f, scoreFraction(Long.MAX_VALUE, 50), 0f)
        val debit = com.cosmicpickle.citychain.session.ScoreGainEvent("cross", 1, -50, 125)
        assertEquals(1f, scoreFraction(debit.before, 100), 0f)
        assertEquals(.75f, scoreFraction(debit.after, 100), 0f)
    }

    @Test fun adaptiveSizeAndFontLimits() {
        val rules = ScoreSpriteRules(18, 60.dp, 120.dp, 90, 54, 108)
        for ((side, expected, font) in listOf(
            Triple(240, 60f, 54f), Triple(320, 60f, 54f),
            Triple(360, 64.8f, 58.32f), Triple(480, 86.4f, 77.76f),
            Triple(640, 115.2f, 103.68f), Triple(800, 120f, 108f),
        )) {
            val size = rules.size(side.dp)
            assertEquals(expected, size.value, .001f)
            assertEquals(font, rules.font(size).value, .001f)
        }
    }

    @Test fun triplesOriginalFontAcrossBothClampBoundaries() {
        val rules = ScoreSpriteRules(18, 60.dp, 120.dp, 90, 54, 108)
        for (side in listOf(333f, 1000f / 3, 334f, 360f, 666f, 2000f / 3, 667f)) {
            val original = ((side * .12f).coerceIn(40f, 80f) * .45f).coerceIn(18f, 36f)
            val size = rules.size(side.dp)
            val font = rules.font(size).value
            assertEquals("side=$side", original * 3, font, .001f)
            assertEquals(size.value * .9f, font, .001f)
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
