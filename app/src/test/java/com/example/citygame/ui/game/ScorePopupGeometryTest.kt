package com.example.citygame.ui.game

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import org.junit.Assert.*
import org.junit.Test

class ScorePopupGeometryTest {
    @Test fun fractionsAndAnimationBoundaries() {
        assertEquals(0f, scoreFraction(0, 50), 0f)
        assertEquals(.5f, scoreFraction(25, 50), 0f)
        assertEquals(1f, scoreFraction(Long.MAX_VALUE, 50), 0f)
        val debit = com.example.citygame.session.ScoreGainEvent("cross", 1, -50, 125)
        assertEquals(1f, scoreFraction(debit.before, 100), 0f)
        assertEquals(.75f, scoreFraction(debit.after, 100), 0f)
        assertEquals(0f, gainPreviewAlpha(0f), 0f)
        assertTrue(gainPreviewAlpha(.1f) > 0f)
        assertEquals(0f, gainFillProgress(.1f), 0f)
        assertEquals(1f, gainFillProgress(.5f), 0f)
        assertEquals(1f, gainFillProgress(1f), 0f)
    }

    @Test fun popupUsesFortyPercentOfCurrentScoreTypography() {
        val score = scoreTextStyle(TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Normal))
        val popup = scoreGainTextStyle(score)
        assertEquals(44.8f, score.fontSize.value, .001f)
        assertEquals(17.92f, popup.fontSize.value, .001f)
        assertEquals(22.4f, popup.lineHeight.value, .001f)
        assertEquals(score.fontFamily, popup.fontFamily)
        assertEquals(score.fontWeight, popup.fontWeight)
        val changed = scoreGainTextStyle(score.copy(fontSize = 50.sp, lineHeight = 60.sp))
        assertEquals(20f, changed.fontSize.value, .001f)
        assertEquals(24f, changed.lineHeight.value, .001f)
    }

    @Test fun initialCenterAndTravelUseMeasuredPixelsAtDifferentDensities() {
        for (density in listOf(1f, 2f, 2.625f)) {
            val anchor = Rect(0f, 100f * density, 300f * density, 156f * density)
            val height = (44.8f * density).toInt()
            val changeX = 220f * density
            val p = scorePopupPosition(anchor, changeX, height, 280f * density, 72f * density, 0f)
            assertEquals(changeX, p.x, .001f)
            assertEquals(anchor.center.y, p.y + height / 2f, .001f)
            val end = scorePopupPosition(anchor, changeX, height, 280f * density, 72f * density, 1f)
            assertEquals(p.y + 72f * density, end.y, .001f)
        }
    }

    @Test fun partialAnchorClampsAtRightEdge() {
        val partial = Rect(0f, 0f, 100f, 10f)
        val p = scorePopupPosition(partial, 100f, 44, 8f, 72f, 0f)
        assertEquals(5f, p.y + 22f, .001f)
        assertTrue(p.y < 0f) // The viewport clips it; moving it down would break centering.
        assertEquals(8f, p.x, .001f)
    }
}
