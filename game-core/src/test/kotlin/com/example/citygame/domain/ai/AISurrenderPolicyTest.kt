package com.example.citygame.domain.ai

import com.example.citygame.domain.model.*
import com.example.citygame.domain.catalog.InMemoryAICitiesStore
import org.junit.Assert.*
import org.junit.Test

class AISurrenderPolicyTest {
    @Test fun rejectsInvalidThresholdsAndFormerTargets() {
        assertThrows(IllegalArgumentException::class.java) { SurrenderThresholds(0, 1) }
        assertThrows(IllegalArgumentException::class.java) { SurrenderThresholds(1, -1) }
        assertFalse(testSurrender.shouldSurrender(Difficulty.Easy, 1100, 17, true))
        assertFalse(testSurrender.shouldSurrender(Difficulty.Medium, 1650, 25, true))
        assertFalse(testSurrender.shouldSurrender(Difficulty.Hard, 2750, 41, true))
    }

    @Test fun bothInclusiveThresholdsAreRequiredForEachMode() {
        val expected = listOf(
            Triple(Difficulty.Easy, 6600L, 17),
            Triple(Difficulty.Medium, 9900L, 25),
            Triple(Difficulty.Hard, 16500L, 41),
        )
        expected.forEach { (mode, score, moves) ->
            assertFalse(testSurrender.shouldSurrender(mode, 0, 0, true))
            for (scoreOffset in -1L..1L) {
                for (moveOffset in -1..1) {
                    val actual = testSurrender.shouldSurrender(mode, score + scoreOffset, moves + moveOffset, true)
                    assertEquals("$mode offsets=$scoreOffset/$moveOffset", scoreOffset >= 0 && moveOffset >= 0, actual)
                }
            }
            assertFalse(testSurrender.shouldSurrender(mode, Long.MAX_VALUE, moves - 1, true))
            assertFalse(testSurrender.shouldSurrender(mode, score - 1, Int.MAX_VALUE, true))
            assertTrue(testSurrender.shouldSurrender(mode, Long.MAX_VALUE, Int.MAX_VALUE, true))
        }
    }

    @Test fun continuationDisableOnlyVoluntarySurrender() {
        assertFalse(testSurrender.shouldSurrender(Difficulty.Hard, Long.MAX_VALUE, Int.MAX_VALUE, false))
        for (mode in Difficulty.entries) {
            assertFalse(testSurrender.shouldSurrender(mode, Long.MAX_VALUE, Int.MAX_VALUE, false))
            assertFalse(testSurrender.shouldSurrender(mode, 0, 0, true))
        }
        val planner = AIMovePlanner(InMemoryAICitiesStore(emptyList(), "v1"), RandomSource { error("No candidates") })
        assertNull(planner.chooseMove(Difficulty.Hard, null, emptySet(), SelectionMode.APP_MOVE))
        assertFalse(testSurrender.shouldSurrender(Difficulty.Hard, 100000, 1000, false))
    }

    @Test fun negativeProgressIsInvalidEvenWhenPolicyDisabled() {
        for (mode in Difficulty.entries) {
            for (enabled in listOf(false, true)) {
                for (score in listOf(-1L, Long.MIN_VALUE)) {
                    assertThrows(IllegalArgumentException::class.java) {
                        testSurrender.shouldSurrender(mode, score, 0, enabled)
                    }
                }
                for (moves in listOf(-1, Int.MIN_VALUE)) {
                    assertThrows(IllegalArgumentException::class.java) {
                        testSurrender.shouldSurrender(mode, 0, moves, enabled)
                    }
                }
            }
        }
    }

    @Test fun repeatedDecisionDoesNotFinishOrAlterSession() {
        val session = GameSession.newGame("session",
            SessionConfig(GameLanguage.Russian, Difficulty.Easy, "rules", "v1"))
        val history = session.history
        val status = session.status
        assertTrue(testSurrender.shouldSurrender(Difficulty.Easy, 6600, 17, true))
        assertTrue(testSurrender.shouldSurrender(Difficulty.Easy, 6600, 17, true))
        assertSame(history, session.history)
        assertSame(status, session.status)
        assertNull(session.result)
        assertEquals(0L, session.humanScore)
        assertTrue(session.usedCityIds.isEmpty())
    }
}
