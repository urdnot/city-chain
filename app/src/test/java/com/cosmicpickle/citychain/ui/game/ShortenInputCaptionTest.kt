package com.cosmicpickle.citychain.ui.game

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDecoration
import com.cosmicpickle.citychain.domain.model.LetterRange
import org.junit.Assert.*
import org.junit.Test

class ShortenInputCaptionTest {
    @Test fun onlyTheLetterInsideTheFinalQuotesReceivesTheAccent() {
        val accent = Color(0xFFAD4700)
        for ((prefix, suffix, letter) in listOf(
            Triple("Город на", "'а'", "а"),
            Triple("City starting with", "'i'", "i"),
            Triple("Місто на", "«і»", "і"),
        )) {
            for (display in listOf("$prefix $suffix", "... $suffix")) {
                val result = highlightedCaption(display, suffix, letter, accent)
                assertEquals(display, result.text)
                val span = result.spanStyles.single()
                assertEquals(display.lastIndexOf(letter), span.start)
                assertEquals(letter, display.substring(span.start, span.end))
                assertEquals(accent, span.item.color)
                assertTrue(highlightedCaption(display, suffix, letter, null).spanStyles.isEmpty())
            }
        }
        assertTrue(highlightedCaption("Название города", null, null, accent).spanStyles.isEmpty())
    }

    @Test fun historyUnderlinesThePlayableRangeBeforeTheSoftSign() {
        val accent = Color(0xFFAD4700)
        val result = playedText(PlayedCity("Тверь", LetterRange(3, 4)), accent)
        val span = result.spanStyles.single()
        assertEquals("р", result.text.substring(span.start, span.end))
        assertEquals(accent, span.item.color)
        assertEquals(TextDecoration.Underline, span.item.textDecoration)
    }

    @Test fun fullLabelAndExactBoundaryStayUnchanged() {
        val full = "City starting with 'o'"
        assertEquals(full, shortenInputCaption(full, "'o'") { it.length <= full.length })
        assertEquals("City starti... 'o'", shortenInputCaption(full, "'o'") { it.length <= 18 })
    }

    @Test fun everyLanguageKeepsQuotesAndLongestPrefix() {
        for ((full, suffix) in listOf("Город на 'а'" to "'а'", "City starting with 'o'" to "'o'", "Місто на «і»" to "«і»")) {
            val minimum = "... $suffix"
            assertEquals(minimum, shortenInputCaption(full, suffix) { it.length <= minimum.length })
            val result = shortenInputCaption(full, suffix) { it.length <= 10 }
            assertTrue(result.endsWith("... $suffix"))
            assertEquals(10, result.length)
        }
    }

    @Test fun genericLabelHasNoInventedLetter() {
        assertEquals("City...", shortenInputCaption("City name", null) { it.length <= 7 })
        assertEquals("...", shortenInputCaption("Название города", null) { it.length <= 3 })
    }

    @Test fun wholeCandidateIsMeasuredWithoutSplittingUnicodeCharacters() {
        val full = "A\u0301😀BCD 'o'"
        val candidates = mutableListOf<String>()
        val result = shortenInputCaption(full, "'o'") {
            candidates += it
            it == "A\u0301😀... 'o'"
        }
        assertEquals("A\u0301😀... 'o'", result)
        assertFalse(candidates.any { it.startsWith("A...") || it.contains("\uD83D...") })
    }
}
