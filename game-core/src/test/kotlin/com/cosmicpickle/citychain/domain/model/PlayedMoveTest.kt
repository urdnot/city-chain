package com.cosmicpickle.citychain.domain.model

import org.junit.Assert.*
import org.junit.Test

class PlayedMoveTest {
    @Test fun originalCallsAndCopiesKeepCanonicalDefaults() {
        val original = TestCities.humanAthens(50)
        assertEquals(original.canonicalName, original.playedName)
        assertEquals("Афины", original.copy(points = 60).playedName)
        assertEquals(50L, original.points)
    }

    @Test fun aliasOwnsRangeAndNeverReplacesCanonicalName() {
        val city = TestCities.city("tver", "Тверь", listOf("Город Тверь"))
        val move = Move(Player.Human, city, TestCities.language, 'р', LetterRange(9, 10), 50, "Город Тверь")
        assertEquals("р", move.playedName.substring(move.letterRange.startInclusive, move.letterRange.endExclusive))
        assertEquals("Тверь", move.canonicalName)
        assertEquals(move.playedName, move.copy(points = 60).playedName)
        assertThrows(IllegalArgumentException::class.java) { move.copy(playedName = "Чужое имя") }
        assertThrows(IllegalArgumentException::class.java) { move.copy(letterRange = LetterRange(10, 12)) }
        val petersburg = TestCities.city("spb", "Санкт-Петербург", listOf("Питер"))
        val alias = Move(Player.Human, petersburg, TestCities.language, 'р', LetterRange(4, 5), 50, "Питер")
        assertEquals('р', alias.gameLetter)
        assertEquals("Санкт-Петербург", alias.canonicalName)
    }
}
