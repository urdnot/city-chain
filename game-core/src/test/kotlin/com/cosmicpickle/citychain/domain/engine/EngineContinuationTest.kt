package com.cosmicpickle.citychain.domain.engine

import com.cosmicpickle.citychain.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class EngineContinuationTest {
    @Test fun continuationAnswersOnceAndKeepsScoringWithoutAnotherVictory() {
        val f = thresholdFixture(Difficulty.Easy, 11, futureRank = 0.5)
        val victory = (f.aiMove() as EngineResult.Applied).snapshot
        val command = EngineCommand.Continue(f.header("continue"))
        val result = f.engine.execute(command) as EngineResult.Applied
        val continued = result.snapshot
        assertEquals(GameStatus.HumanTurn, continued.status)
        assertTrue(continued.continuedAfterVictory)
        assertEquals(victory.humanVictory, continued.humanVictory)
        assertEquals(victory.humanScore, continued.humanScore)
        assertEquals(victory.humanCorrectMoves, continued.humanCorrectMoves)
        assertEquals(victory.revision + 1, continued.revision)
        assertEquals(victory.history.moves, continued.history.moves.dropLast(1))
        assertTrue(continued.usedCityIds.containsAll(victory.usedCityIds))
        assertEquals(0L, continued.history.moves.last().points)
        val calls = listOf(f.visits, f.draws)
        assertTrue(f.engine.execute(command) is EngineResult.AlreadyApplied)
        assertEquals(calls, listOf(f.visits, f.draws))
        assertEquals(EngineRejection.WrongPhase, (f.aiMove() as EngineResult.Rejected).reason)
        assertTrue(f.submit(f.entries.first { it.cityId == "human-0" }.canonicalName) is EngineResult.Rejected)
        assertSame(continued, f.engine.snapshot())
        val nextHuman = f.submit(f.entries.first { it.cityId == "human-11" }.canonicalName) as EngineResult.Applied
        assertEquals(victory.humanScore + 50, nextHuman.snapshot.humanScore)
        assertEquals(GameStatus.HumanTurn, (f.aiMove() as EngineResult.Applied).snapshot.status)
        assertEquals(HumanVictoryReason.ScoreTargetReached, f.engine.snapshot()!!.humanVictory)
        assertFalse(victory.continuedAfterVictory)
    }

    @Test fun continuationErrorKeepsDecisionAndAllowsSameRequestToRetry() {
        val f = thresholdFixture(Difficulty.Easy, 11)
        val before = (f.aiMove() as EngineResult.Applied).snapshot
        val command = EngineCommand.Continue(f.header("continue"))
        f.failAfterEmission = true
        f.sourceFailure = IllegalStateException("failed after choice")
        assertTrue(f.engine.execute(command) is EngineResult.Failed)
        assertSame(before, f.engine.snapshot())
        assertFalse(before.continuedAfterVictory)
        f.sourceFailure = null
        val retried = f.engine.execute(command) as EngineResult.Applied
        assertEquals(before.history.moves.size + 1, retried.snapshot.history.moves.size)
        assertTrue(retried.snapshot.continuedAfterVictory)
    }

    @Test fun exhaustionDuringOrAfterContinuationRetainsOriginalVictory() {
        for (immediate in listOf(true, false)) {
            val f = thresholdFixture(Difficulty.Easy, 11)
            val before = (f.aiMove() as EngineResult.Applied).snapshot
            if (!immediate) {
                f.engine.execute(EngineCommand.Continue(f.header()))
                f.submit(f.entries.first { it.cityId == "human-11" }.canonicalName)
            }
            f.overrideCandidates = emptyList()
            val result = if (immediate) f.engine.execute(EngineCommand.Continue(f.header())) else f.aiMove()
            val finished = (result as EngineResult.Applied).snapshot
            assertEquals(GameResult.HumanWon(HumanVictoryReason.ScoreTargetReached), finished.result)
            assertEquals(CompletionReason.AiNoMoves, finished.completionReason)
            assertEquals(before.humanScore + if (immediate) 0 else 100, finished.humanScore)
            assertEquals(1, result.events.size)
            assertTrue(result.events.single() is EngineEvent.SessionFinished)
        }
    }
}
