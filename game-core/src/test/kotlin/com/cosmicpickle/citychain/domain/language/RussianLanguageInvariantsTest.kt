package com.cosmicpickle.citychain.domain.language

import org.junit.Assert.*
import org.junit.Test

class RussianLanguageInvariantsTest {
    private val normalizer = RussianCityNameNormalizer()
    private val rules = RussianCityLetterRules()

    @Test fun generatedCorpusPreservesKeysAndOriginalRanges() {
        val letters = listOf("А", "Б", "Ё", "Й", "Ь", "Ъ", "Ы", "е\u0308", "и\u0306")
        for (first in letters) for (last in letters) {
            for (prefix in listOf("", " ", "-\u00A0")) {
                for (separator in listOf("", " ", " - ", "\u2011")) {
                    for (suffix in listOf("", "  ", "ьЪыЙ - ")) {
                        val source = prefix + first + separator + last + suffix
                        val normalized = normalizer.normalize(source) as NameNormalizationResult.Success
                        assertEquals(source, normalized, normalizer.normalize(normalized.key))
                        assertEquals(source, normalized, normalizer.normalize(source))
                        val firstResult = rules.firstSymbol(source)
                        val lastResult = rules.lastSymbol(source)
                        assertEquals(source, firstResult, rules.firstSymbol(source))
                        assertEquals(source, lastResult, rules.lastSymbol(source))
                        assertTrue(firstResult is CitySymbolResult.Found)
                        assertTrue(lastResult is CitySymbolResult.Found || lastResult == CitySymbolResult.NoPlayableLetter)
                        listOf(firstResult, lastResult).filterIsInstance<CitySymbolResult.Found>().forEach { found ->
                            assertTrue(source, found.range.startInclusive >= 0)
                            assertTrue(source, found.range.endExclusive > found.range.startInclusive)
                            assertTrue(source, found.range.endExclusive <= source.length)
                            val originalSegment = source.substring(found.range.startInclusive, found.range.endExclusive)
                            assertEquals(source, NameNormalizationResult.Success(found.letter.toString()), normalizer.normalize(originalSegment))
                        }
                    }
                }
            }
        }
    }

    @Test fun invalidAndEmptyResultsAreRepeatableAcrossPublicOperations() {
        listOf("", " - ", "Мoсква", "Москва!", "Москва😀", "\uD800", "А\u0301").forEach { source ->
            val normalized = normalizer.normalize(source) as NameNormalizationResult.InvalidName
            assertEquals(source, normalized, normalizer.normalize(source))
            assertEquals(source, CitySymbolResult.InvalidName(normalized.issue), rules.firstSymbol(source))
            assertEquals(source, CitySymbolResult.InvalidName(normalized.issue), rules.lastSymbol(source))
            val issue = normalized.issue
            if (issue is NameIssue.UnsupportedCharacter) {
                assertTrue(issue.range.startInclusive >= 0)
                assertTrue(issue.range.endExclusive <= source.length)
            }
        }
    }
}
