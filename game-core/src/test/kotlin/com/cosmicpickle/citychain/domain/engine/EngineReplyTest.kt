package com.cosmicpickle.citychain.domain.engine

import com.cosmicpickle.citychain.domain.catalog.rankedCity
import com.cosmicpickle.citychain.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class EngineReplyTest {
    private fun ready(mode: Difficulty, replyLevel: Int? = null): EngineFixture {
        val f = EngineFixture(buildList {
            add(rankedCity("m", "Москва", 1, .9))
            add(rankedCity("a", "Афины", 1, .8))
            add(rankedCity("k", "Канада", 1, .8))
            add(rankedCity("b", "Анапа", 1, .8))
            if (replyLevel != null) add(rankedCity("y", "Нью-Йорк", replyLevel,
                listOf(.8, .5, .1)[replyLevel - 1]))
        })
        f.overrideCandidates = listOf(f.entries.first())
        f.start(f.config.copy(difficulty = mode))
        f.overrideCandidates = null
        assertTrue(f.submit("Афины") is EngineResult.Applied)
        f.levels.clear()
        return f
    }

    @Test fun firstAvailableReplyEndsSearchAndNextTurnStartsAtOriginalLevel() {
        for (mode in Difficulty.entries) for (level in mode.ordinal + 1..3) {
            val f = ready(mode, level)
            val reply = f.aiMove() as EngineResult.Applied
            assertEquals((mode.ordinal + 1..level).toList(), f.levels)
            assertEquals("y", reply.snapshot.history.moves.last().cityId)
            assertNull(reply.snapshot.humanVictory)
            assertEquals(mode, reply.snapshot.effectiveAiDifficulty)
            assertTrue(reply.events.single() is EngineEvent.MoveAccepted)
            f.submit("Канада")
            f.levels.clear()
            assertEquals("b", f.aiMove().snapshot!!.history.moves.last().cityId)
            assertEquals(listOf(mode.ordinal + 1), f.levels)
        }
    }

    @Test fun failedIntermediateSearchIsAtomicAndRetryCommitsOnce() {
        val f = ready(Difficulty.Easy, 3)
        val before = f.engine.snapshot()
        val command = EngineCommand.MakeAiMove(f.header())
        f.onVisit = { if (f.levels.last() == 2) error("catalog unavailable") }
        assertTrue(f.engine.execute(command) is EngineResult.Failed)
        assertSame(before, f.engine.snapshot())
        assertEquals(listOf(1, 2), f.levels)
        f.onVisit = null
        assertTrue(f.engine.execute(command) is EngineResult.Applied)
        assertTrue(f.engine.execute(command) is EngineResult.AlreadyApplied)
        assertEquals(listOf(1, 2, 1, 2, 3), f.levels)
        assertEquals(3, f.engine.snapshot()!!.history.moves.size)
    }

    @Test fun exhaustionBelowTargetIsFinalOnEveryDifficulty() {
        for (mode in Difficulty.entries) {
            val f = ready(mode)
            val before = f.engine.snapshot()!!
            val end = f.aiMove() as EngineResult.Applied
            assertEquals((mode.ordinal + 1..3).toList(), f.levels)
            assertEquals(before.history.moves, end.snapshot.history.moves)
            assertEquals(before.humanScore, end.snapshot.humanScore)
            assertEquals(GameResult.HumanWon(HumanVictoryReason.AiNoMoves), end.snapshot.result)
            assertEquals(CompletionReason.AiNoMoves, end.snapshot.completionReason)
            assertEquals(2, end.events.size)
            assertTrue(end.events.first() is EngineEvent.HumanVictoryAchieved)
            assertTrue(end.events.last() is EngineEvent.SessionFinished)
            assertTrue(f.engine.execute(EngineCommand.Continue(f.header())) is EngineResult.Rejected)
        }
    }

    @Test fun targetPrecedesEmptySearchAndContinuationFinishesWithoutAnotherVictory() {
        val f = thresholdFixture(Difficulty.Easy, 11)
        f.overrideCandidates = emptyList()
        f.levels.clear()
        assertEquals(GameStatus.AwaitingFinishOrContinue, f.aiMove().snapshot!!.status)
        assertTrue(f.levels.isEmpty())
        val end = f.engine.execute(EngineCommand.Continue(f.header())) as EngineResult.Applied
        assertEquals(listOf(3), f.levels)
        assertEquals(GameResult.HumanWon(HumanVictoryReason.ScoreTargetReached), end.snapshot.result)
        assertEquals(CompletionReason.AiNoMoves, end.snapshot.completionReason)
        assertTrue(end.events.single() is EngineEvent.SessionFinished)
    }
}
