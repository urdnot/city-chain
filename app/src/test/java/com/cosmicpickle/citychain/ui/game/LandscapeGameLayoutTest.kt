package com.cosmicpickle.citychain.ui.game

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import org.junit.Assert.*
import org.junit.Test

class LandscapeGameLayoutTest {
    @Test fun fortySixtySplitRoundsOnlyTheHistoryColumn() {
        assertEquals(400, landscapeHistoryWidth(1001, revised = true))
        assertEquals(401, landscapeHistoryWidth(1002, revised = true))
        assertEquals(501, landscapeHistoryWidth(1001, revised = false))
    }

    @Test fun summaryRequiresStrictlyLessThanEightyPercent() {
        assertTrue(needsLandscapeSummary(10, 110, 31, 200))
        assertFalse(needsLandscapeSummary(10, 110, 30, 200))
        assertFalse(needsLandscapeSummary(10, 110, 29, 200))
        assertTrue(needsLandscapeSummary(10, 110, 120, 200))
        assertFalse(needsLandscapeSummary(10, 10, 0, 0))
    }

    @Test fun truncationKeepsBothEndsAndTheOriginalHighlight() {
        val name = buildAnnotatedString {
            append("Неаполь")
            addStyle(SpanStyle(textDecoration = TextDecoration.Underline), 5, 6)
        }
        val elided = compactCityName(name, 5) { it.text.replace("...", "…").length <= 6 }
        assertEquals("Неа...ль", elided.text)
        assertEquals(6, elided.spanStyles.single().start)
        assertEquals(7, elided.spanStyles.single().end)
        assertEquals(name, compactCityName(name, 5) { true })
        val composed = AnnotatedString("E\u0301vian-les-Bains")
        val minimum = compactCityName(composed, composed.length - 1) { false }
        assertEquals("E\u0301...s", minimum.text)
    }

    @Test fun rightColumnUsesSavedHeightWithoutCountingHistoryTwice() {
        val old = landscapePlacement(400, 150, 74, 40, 60, 8, 24)
        val next = landscapePlacement(400, 150, 50, 40, 60, 8, 24, saved = 24)
        assertEquals(old, next.copy(extra = 0))
        assertEquals(24, next.extra)
        val exact = landscapePlacement(182, 90, 50, 40, 60, 8, 24, saved = 24)
        assertFalse(exact.scrolls)
        assertEquals(0, exact.extra)
        assertTrue(landscapePlacement(181, 90, 50, 40, 60, 8, 24, saved = 24).scrolls)
    }

    @Test fun gapsShrinkUntilExactBoundaryThenScrollWithoutHidingScore() {
        // Band is dominated by history: 150 + 60 + 3 * gap.
        val roomy = landscapePlacement(400, 150, 50, 40, 60, 8, 24)
        assertEquals(24, roomy.gap); assertFalse(roomy.scrolls); assertEquals(400, roomy.height)
        val squeezed = landscapePlacement(240, 150, 50, 40, 60, 8, 24)
        assertEquals(10, squeezed.gap); assertFalse(squeezed.scrolls)
        assertFalse(landscapePlacement(234, 150, 50, 40, 60, 8, 24).scrolls)
        val scrolling = landscapePlacement(233, 150, 50, 40, 60, 8, 24)
        assertTrue(scrolling.scrolls); assertEquals(234, scrolling.height); assertEquals(8, scrolling.gap)
    }
    @Test fun tallFeedbackDeterminesBandAndCurrentViewportRestoresA() {
        val small = landscapePlacement(250, 100, 70, 130, 60, 8, 24)
        assertTrue(small.scrolls); assertEquals(208, small.band)
        val large = landscapePlacement(500, 100, 70, 130, 60, 8, 24)
        assertFalse(large.scrolls); assertEquals(24, large.gap)
        assertEquals(large, landscapePlacement(500, 100, 70, 130, 60, 8, 24))
    }
}
