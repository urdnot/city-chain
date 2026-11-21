package com.example.citygame.ui.game

import org.junit.Assert.*
import org.junit.Test

class ShortenInputCaptionTest {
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
