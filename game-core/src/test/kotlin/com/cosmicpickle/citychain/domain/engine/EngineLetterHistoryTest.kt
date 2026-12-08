package com.cosmicpickle.citychain.domain.engine

import com.cosmicpickle.citychain.domain.catalog.rankedCity
import org.junit.Assert.*
import org.junit.Test

class EngineLetterHistoryTest {
    @Test fun onlyCommittedAppLettersCountAcrossRetriesHintsAndContinuation() {
        // After exactly one A, Astrakhan (Н) has probability ~0.71 against the other A.
        // With zero or two assignments the probability would be ~0.40 or ~0.86.
        for (level in listOf(1, 3)) for ((draw, expected) in listOf(0.6 to "n", 0.8 to "a")) {
            val f = EngineFixture(listOf(
                rankedCity("start", "Москва"), rankedCity("human", "Анапа", level),
                rankedCity("a", "Алма-Ата", level), rankedCity("n", "Астрахань", level),
            ), targets = com.cosmicpickle.citychain.domain.scoring.ScoreTargets(if (level == 3) 1L else 6600L, 9900, 16500))
            f.start()
            assertTrue(f.start() is EngineResult.AlreadyApplied)
            f.randomValue = 0.45
            // Equal familiarity gives the second candidate a 1/2 replacement chance,
            // then the third a 1/3 chance. History weighting would favor the third.
            repeat(2) {
                val hint = f.engine.execute(EngineCommand.RequestCityHint(f.header()))
                assertEquals("a", hint.snapshot!!.paidHint!!.cityId)
            }
            f.submit("Анапа")
            if (level == 3) f.aiMove()
            val command = if (level == 3) EngineCommand.Continue(f.header()) else EngineCommand.MakeAiMove(f.header())
            f.randomValue = draw
            f.failAfterEmission = true
            f.sourceFailure = IllegalStateException("interrupted scan")
            assertTrue(f.engine.execute(command) is EngineResult.Failed)
            f.sourceFailure = null
            val result = f.engine.execute(command) as EngineResult.Applied
            assertEquals(expected, result.snapshot.history.moves.last().cityId)
        }
    }
}
