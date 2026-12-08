package com.cosmicpickle.citychain.domain.model

import org.junit.Assert.*
import org.junit.Test

class MoveTest {
    @Test fun storesOriginalDisplayRangeWithoutComputingOrReplacingLetters() {
        val tver = Move(Player.App, TestCities.tver, TestCities.language, 'р', LetterRange(3, 4))
        assertEquals("р", tver.canonicalName.substring(tver.letterRange.startInclusive, tver.letterRange.endExclusive))
        assertEquals("Тверь", tver.canonicalName)
        val yo = Move(Player.App, TestCities.syntheticYo, TestCities.language, 'е', LetterRange(1, 2))
        assertEquals('е', yo.gameLetter)
        assertEquals("ё", yo.canonicalName.substring(yo.letterRange.startInclusive, yo.letterRange.endExclusive))
    }

    @Test fun rejectsInvalidAndOutOfBoundsRanges() {
        listOf(-1 to 1, 0 to 0, 2 to 1).forEach { (start, end) ->
            assertThrows(IllegalArgumentException::class.java) { LetterRange(start, end) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            Move(Player.App, TestCities.tver, TestCities.language, 'р', LetterRange(3, 6))
        }
        // A city missing the only supported language cannot be constructed in the first place.
        assertThrows(IllegalArgumentException::class.java) { City("missing-name", emptyMap()) }
    }

    @Test fun doesNotPretendToValidateGameRules() {
        val prepared = Move(Player.Human, TestCities.moscow, TestCities.language, 'к', LetterRange(0, 1), 7)
        assertEquals('к', prepared.gameLetter)
        assertEquals(7L, prepared.points)
    }
}
