package com.example.citygame.ui.game

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import org.junit.Assert.*
import org.junit.Test

class ScorePopupGeometryTest {
    @Test fun popupUsesEightyPercentOfCurrentScoreTypography() {
        val score = scoreTextStyle(TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Normal))
        val popup = scoreGainTextStyle(score)
        assertEquals(44.8f, score.fontSize.value, .001f)
        assertEquals(35.84f, popup.fontSize.value, .001f)
        assertEquals(44.8f, popup.lineHeight.value, .001f)
        assertEquals(score.fontFamily, popup.fontFamily)
        assertEquals(score.fontWeight, popup.fontWeight)
        val changed = scoreGainTextStyle(score.copy(fontSize = 50.sp, lineHeight = 60.sp))
        assertEquals(40f, changed.fontSize.value, .001f)
        assertEquals(48f, changed.lineHeight.value, .001f)
    }

    @Test fun initialCenterAndRightGapUseMeasuredPixelsAtDifferentDensities() {
        for (density in listOf(1f, 2f, 2.625f)) {
            val anchor = Rect(0f, 100f * density, 300f * density, 156f * density)
            val height = (44.8f * density).toInt()
            val numberRight = 220f * density
            val p = scorePopupPosition(anchor, numberRight, height, 8f * density, 72f * density, 0f)
            assertEquals(numberRight + 8f * density, p.x, .001f)
            assertEquals(anchor.center.y, p.y + height / 2f, .001f)
            val end = scorePopupPosition(anchor, numberRight, height, 8f * density, 72f * density, 1f)
            assertEquals(p.y - 72f * density, end.y, .001f)
        }
    }

    @Test fun partialAnchorAndInsufficientWidthKeepCenterAndRightOfNumber() {
        val partial = Rect(0f, 0f, 100f, 10f)
        val p = scorePopupPosition(partial, 100f, 44, 8f, 72f, 0f)
        assertEquals(5f, p.y + 22f, .001f)
        assertTrue(p.y < 0f) // The viewport clips it; moving it down would break centering.
        assertEquals(108f, p.x, .001f) // No leftward clamp over the score on a narrow viewport.
    }
}
