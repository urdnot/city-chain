package com.example.citygame.domain.ai

import com.example.citygame.domain.model.*
import com.example.citygame.domain.catalog.InMemoryAICitiesStore
import org.junit.Assert.*
import org.junit.Test

class AISurrenderPolicyTest {
    @Test fun bothInclusiveThresholdsAreRequiredForEachMode() {
        val expected = listOf(
            Triple(Difficulty.Easy, 1100L, 17),
            Triple(Difficulty.Medium, 1650L, 25),
            Triple(Difficulty.Hard, 2750L, 41),
        )
        expected.forEach { (mode, score, moves) ->
            assertFalse(AISurrenderPolicy.shouldSurrender(mode, 0, 0, true))
            for (scoreOffset in -1L..1L) {
                for (moveOffset in -1..1) {
                    val actual = AISurrenderPolicy.shouldSurrender(mode, score + scoreOffset, moves + moveOffset, true)
                    assertEquals("$mode offsets=$scoreOffset/$moveOffset", scoreOffset >= 0 && moveOffset >= 0, actual)
                }
            }
            assertFalse(AISurrenderPolicy.shouldSurrender(mode, Long.MAX_VALUE, moves - 1, true))
            assertFalse(AISurrenderPolicy.shouldSurrender(mode, score - 1, Int.MAX_VALUE, true))
            assertTrue(AISurrenderPolicy.shouldSurrender(mode, Long.MAX_VALUE, Int.MAX_VALUE, true))
        }
    }

    @Test fun expertAndContinuationDisableOnlyVoluntarySurrender() {
        assertFalse(AISurrenderPolicy.shouldSurrender(Difficulty.Expert, Long.MAX_VALUE, Int.MAX_VALUE, true))
        for (mode in Difficulty.entries) {
            assertFalse(AISurrenderPolicy.shouldSurrender(mode, Long.MAX_VALUE, Int.MAX_VALUE, false))
            assertFalse(AISurrenderPolicy.shouldSurrender(mode, 0, 0, true))
        }
        val planner = AIMovePlanner(InMemoryAICitiesStore(emptyList(), "v1"), RandomSource { error("No candidates") })
        assertNull(planner.chooseMove(Difficulty.Expert, null, emptySet()))
        assertFalse(AISurrenderPolicy.shouldSurrender(Difficulty.Expert, 100000, 1000, true))
    }

    @Test fun negativeProgressIsInvalidEvenWhenPolicyDisabled() {
        for (mode in Difficulty.entries) {
            for (enabled in listOf(false, true)) {
                for (score in listOf(-1L, Long.MIN_VALUE)) {
                    assertThrows(IllegalArgumentException::class.java) {
                        AISurrenderPolicy.shouldSurrender(mode, score, 0, enabled)
                    }
                }
                for (moves in listOf(-1, Int.MIN_VALUE)) {
                    assertThrows(IllegalArgumentException::class.java) {
                        AISurrenderPolicy.shouldSurrender(mode, 0, moves, enabled)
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
        assertTrue(AISurrenderPolicy.shouldSurrender(Difficulty.Easy, 1100, 17, true))
        assertTrue(AISurrenderPolicy.shouldSurrender(Difficulty.Easy, 1100, 17, true))
        assertSame(history, session.history)
        assertSame(status, session.status)
        assertNull(session.result)
        assertEquals(0L, session.humanScore)
        assertTrue(session.usedCityIds.isEmpty())
    }
}
