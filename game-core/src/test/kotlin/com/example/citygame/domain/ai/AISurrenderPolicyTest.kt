package com.example.citygame.domain.ai

import com.example.citygame.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class AISurrenderPolicyTest {
    @Test fun scoreAloneDeterminesVictory() {
        for (mode in Difficulty.values()) {
            val target = testSurrender.targetFor(mode)
            assertFalse(testSurrender.shouldSurrender(mode, target - 1, true))
            for (score in listOf(target, target + 1, Long.MAX_VALUE)) {
                assertTrue(testSurrender.shouldSurrender(mode, score, true))
                assertFalse(testSurrender.shouldSurrender(mode, score, false))
            }
            assertThrows(IllegalArgumentException::class.java) { testSurrender.shouldSurrender(mode, -1, false) }
        }
        assertThrows(IllegalArgumentException::class.java) { AISurrenderPolicy(0, 1, 1) }
    }

    @Test fun repeatedDecisionDoesNotFinishOrAlterSession() {
        val session = GameSession.newGame("session",
            SessionConfig(GameLanguage.Russian, Difficulty.Easy, "rules", "v1"))
        val history = session.history
        val status = session.status
        assertTrue(testSurrender.shouldSurrender(Difficulty.Easy, 6600, true))
        assertTrue(testSurrender.shouldSurrender(Difficulty.Easy, 6600, true))
        assertSame(history, session.history)
        assertSame(status, session.status)
        assertNull(session.result)
        assertEquals(0L, session.humanScore)
        assertTrue(session.usedCityIds.isEmpty())
    }
}
