package com.example.citygame.domain.engine

import com.example.citygame.domain.catalog.rankedCity
import com.example.citygame.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class EngineLevelContinuationTest {
    @Test fun voluntarySurrenderAlsoUsesHardForFirstAndLaterReplies() {
        verifyContinuation(Difficulty.Easy, 17)
        verifyContinuation(Difficulty.Hard, 41)
    }

    private fun verifyContinuation(mode: Difficulty, moves: Int) {
        val f = thresholdFixture(mode, moves)
        val victory = (f.aiMove() as EngineResult.Applied).snapshot
        f.overrideCandidates = listOf(f.entries.single { it.cityId == "human-$moves" })
        val first = (f.engine.execute(EngineCommand.Continue(f.header())) as EngineResult.Applied).snapshot
        assertEquals("human-$moves", first.history.moves.last().cityId)
        assertEquals(Difficulty.Hard, first.effectiveAiDifficulty)
        f.overrideCandidates = listOf(f.entries.single { it.cityId == "human-${moves + 2}" })
        f.submit(f.entries.single { it.cityId == "human-${moves + 1}" }.canonicalName)
        val later = (f.aiMove() as EngineResult.Applied).snapshot
        assertEquals("human-${moves + 2}", later.history.moves.last().cityId)
        assertEquals(GameStatus.HumanTurn, later.status)
        assertEquals(victory.humanVictory, later.humanVictory)
        assertEquals(mode, later.config.difficulty)
    }
    @Test fun exhaustedLowerLevelsContinueWithHardFromFirstReply() {
        for (difficulty in listOf(Difficulty.Easy, Difficulty.Medium)) {
            val f = EngineFixture(listOf(rankedCity("m", "Москва", 1, .9),
                rankedCity("a", "Афины", 1, .8), rankedCity("y", "Нью-Йорк", 3, .1)))
            f.start(f.config.copy(difficulty = difficulty)); f.submit("Афины")
            val level = (f.aiMove() as EngineResult.Applied).snapshot
            assertEquals(GameStatus.AwaitingFinishOrContinue, level.status)
            assertEquals(AiDefeatReason.AiLevelExhausted, level.humanVictory)
            assertEquals(difficulty, level.effectiveAiDifficulty)
            val command = EngineCommand.Continue(f.header())
            f.sourceFailure = IllegalStateException("offline")
            assertTrue(f.engine.execute(command) is EngineResult.Failed)
            assertSame(level, f.engine.snapshot())
            f.sourceFailure = null
            val next = (f.engine.execute(command) as EngineResult.Applied).snapshot
            assertEquals("y", next.history.moves.last().city.id)
            assertEquals(Difficulty.Hard, next.effectiveAiDifficulty)
            assertEquals(difficulty, next.config.difficulty)
            assertEquals(level.humanScore, next.humanScore)
            assertEquals(level.humanVictory, next.humanVictory)
            assertEquals(level.history.moves, next.history.moves.take(2))
            assertTrue(f.engine.execute(command) is EngineResult.AlreadyApplied)
            assertEquals(3, f.engine.snapshot()!!.history.moves.size)
        }
    }

    @Test fun hardExhaustionAfterContinueKeepsLevelVictory() {
        val f = EngineFixture(listOf(rankedCity("m", "Москва", 1, .9), rankedCity("a", "Афины", 1, .8)))
        f.start(); f.submit("Афины"); f.aiMove()
        val next = (f.engine.execute(EngineCommand.Continue(f.header())) as EngineResult.Applied).snapshot
        assertTrue(next.status is GameStatus.Finished)
        assertEquals(CompletionReason.AiNoMoves, next.completionReason)
        assertEquals(GameResult.HumanWon(AiDefeatReason.AiLevelExhausted), next.result)
        assertEquals(Difficulty.Hard, next.effectiveAiDifficulty)
    }
}

