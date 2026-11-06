package com.example.citygame.domain.engine

import com.example.citygame.domain.catalog.rankedCity
import com.example.citygame.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class EngineVictoryTest {
    @Test fun bothThresholdsCauseActiveVictoryBeforeSourceAndRandomCalls() {
        for ((mode, moves) in listOf(Difficulty.Easy to 17, Difficulty.Medium to 25, Difficulty.Hard to 41)) {
            val f = thresholdFixture(mode, moves)
            val before = f.engine.snapshot()!!
            val reads = listOf(f.visits, f.draws, f.nameReads, f.dataReads)
            f.sourceFailure = IllegalStateException("Should not query after voluntary surrender")
            f.randomFailure = IllegalStateException("Should not draw")
            val result = f.aiMove() as EngineResult.Applied
            assertEquals(GameStatus.AwaitingFinishOrContinue, result.snapshot.status)
            assertEquals(AiDefeatReason.AiVoluntarySurrender, result.snapshot.humanVictory)
            assertNull(result.snapshot.result)
            assertSame(before.history, result.snapshot.history)
            assertEquals(before.revision + 1, result.snapshot.revision)
            assertEquals(moves, result.snapshot.humanCorrectMoves)
            assertEquals(reads, listOf(f.visits, f.draws, f.nameReads, f.dataReads))
            assertEquals(listOf(EngineEvent.HumanVictoryAchieved(AiDefeatReason.AiVoluntarySurrender)), result.events)
        }
    }

    @Test fun eitherThresholdAloneIsInsufficient() {
        for ((mode, moves, scoreOnlyMoves) in listOf(
            Triple(Difficulty.Easy, 17, 11), Triple(Difficulty.Medium, 25, 17), Triple(Difficulty.Hard, 41, 28))) {
            val scoreOnly = thresholdFixture(mode, scoreOnlyMoves)
            val movesOnly = thresholdFixture(mode, moves, 1.0)
            for (f in listOf(scoreOnly, movesOnly)) {
                val visits = f.visits
                val state = (f.aiMove() as EngineResult.Applied).snapshot
                assertEquals(GameStatus.HumanTurn, state.status)
                assertNull(state.humanVictory)
                assertEquals(visits + 1, f.visits)
            }
        }
    }

    @Test fun expertNeverVoluntarilySurrendersButCanExhaustCities() {
        val expert = thresholdFixture(Difficulty.Expert, 50)
        assertEquals(GameStatus.HumanTurn, (expert.aiMove() as EngineResult.Applied).snapshot.status)
        assertNull(expert.engine.snapshot()!!.humanVictory)

        val exhausted = EngineFixture(listOf(rankedCity("m", "Москва", 1, 0.9), rankedCity("a", "Афины", 4, 0.0)))
        exhausted.start(exhausted.config.copy(difficulty = Difficulty.Expert))
        exhausted.submit("Афины")
        val result = exhausted.aiMove() as EngineResult.Applied
        assertEquals(GameResult.HumanWon(AiDefeatReason.AiNoMoves), result.snapshot.result)
        assertEquals(CompletionReason.AiNoMoves, result.snapshot.completionReason)
        assertEquals(100L, result.snapshot.humanScore)
        assertEquals(2, result.events.size)
        assertTrue(result.events.last() is EngineEvent.SessionFinished)
        assertEquals(EngineRejection.WrongPhase, (exhausted.engine.execute(EngineCommand.Continue(exhausted.header())) as EngineResult.Rejected).reason)
    }
}
