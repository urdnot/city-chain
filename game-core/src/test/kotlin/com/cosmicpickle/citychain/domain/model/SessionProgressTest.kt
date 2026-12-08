package com.cosmicpickle.citychain.domain.model

import org.junit.Assert.*
import org.junit.Test

class SessionProgressTest {
    @Test fun scoringVersionIsCompatibleAndPartOfConfigurationIdentity() {
        val oldCall = SessionConfig(TestCities.language, Difficulty.Medium, "test-rules-1", "test-catalog-1")
        assertEquals(1, oldCall.scoringVersion)
        assertEquals(TestCities.config, oldCall)
        assertEquals(oldCall, oldCall.copy())
        assertNotEquals(oldCall, oldCall.copy(scoringVersion = 2))
        listOf(0, -1).forEach {
            assertThrows(IllegalArgumentException::class.java) { oldCall.copy(scoringVersion = it) }
        }
    }

    @Test fun progressComesOnlyFromAcceptedHumanMoves() {
        val empty = GameSession.newGame("s", TestCities.config)
        val app = empty.withAcceptedHistory(listOf(TestCities.appMoscow()))
        val human = app.withAcceptedHistory(app.history.moves + TestCities.humanAthens(50))
        val next = human.withAcceptedHistory(human.history.moves + TestCities.appNewYork())
        assertEquals(listOf(0, 0, 1, 1), listOf(empty, app, human, next).map { it.humanCorrectMoves })
        assertEquals(50L, next.humanScore)
        assertEquals(0L, app.humanScore)
        assertThrows(IllegalArgumentException::class.java) {
            CitiesHistory.of(TestCities.language, listOf(TestCities.appMoscow(), TestCities.humanAthens(Long.MAX_VALUE),
                TestCities.appNewYork(), Move(Player.Human, TestCities.tver, TestCities.language, 'р', LetterRange(3, 4), 1)))
        }
    }
}
