package com.cosmicpickle.citychain.domain.engine

import com.cosmicpickle.citychain.domain.catalog.rankedCity
import com.cosmicpickle.citychain.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class EngineVictoryTest {
    @Test fun changingOnlyTheConfiguredTargetMovesTheBoundaryForAnyChainLength() {
        for (mode in Difficulty.values()) for (moves in listOf(1, 42)) {
            // Each fixture move earns exactly 600. Shift just this mode's target by one
            // to exercise both neighbours even when ordinary rewards come in larger steps.
            val balance = moves * 600L
            for (delta in -1L..1L) {
                val target = balance + delta
                val policy = com.cosmicpickle.citychain.domain.scoring.ScoreTargets(
                    if (mode == Difficulty.Easy) target else 3000L,
                    if (mode == Difficulty.Medium) target else 5000L,
                    if (mode == Difficulty.Hard) target else 16500L,
                )
                val f = thresholdFixture(mode, moves, targets = policy)
                assertEquals(balance, f.engine.snapshot()!!.humanScore)
                val visits = f.visits
                val result = f.aiMove() as EngineResult.Applied
                assertEquals(if (delta <= 0) GameStatus.AwaitingFinishOrContinue else GameStatus.HumanTurn,
                    result.snapshot.status)
                assertEquals(if (delta <= 0) visits else visits + 1, f.visits)
            }
        }
    }

    @Test fun scoreAloneCausesActiveVictoryBeforeSourceAndRandomCalls() {
        for ((mode, moves) in listOf(Difficulty.Easy to 5, Difficulty.Medium to 9, Difficulty.Hard to 28)) {
            val f = thresholdFixture(mode, moves)
            val before = f.engine.snapshot()!!
            val reads = listOf(f.visits, f.draws, f.nameReads, f.dataReads)
            f.sourceFailure = IllegalStateException("Should not query after reaching the score target")
            f.randomFailure = IllegalStateException("Should not draw")
            val result = f.aiMove() as EngineResult.Applied
            assertEquals(GameStatus.AwaitingFinishOrContinue, result.snapshot.status)
            assertEquals(HumanVictoryReason.ScoreTargetReached, result.snapshot.humanVictory)
            assertNull(result.snapshot.result)
            assertSame(before.history, result.snapshot.history)
            assertEquals(before.revision + 1, result.snapshot.revision)
            assertEquals(moves, result.snapshot.humanCorrectMoves)
            assertEquals(reads, listOf(f.visits, f.draws, f.nameReads, f.dataReads))
            assertEquals(listOf(EngineEvent.HumanVictoryAchieved(HumanVictoryReason.ScoreTargetReached)), result.events)
        }
    }

    @Test fun defaultVictoryBoundariesUseNetBalance() {
        for ((mode, target) in listOf(Difficulty.Easy to 3000L, Difficulty.Medium to 5000L, Difficulty.Hard to 16500L)) {
            val moves = (target / 600 + 1).toInt()
            // Generate a pending AI turn. A custom target keeps the fixture playing until this turn.
            val source = thresholdFixture(mode, moves, targets = com.cosmicpickle.citychain.domain.scoring.ScoreTargets(20000, 20000, 20000))
            val saved = SessionCheckpoint.from(source.engine.snapshot()!!)
            for (balance in target - 1..target + 1) {
                val game = EngineFixture(source.entries)
                val restored = game.engine.restore(saved.copy(hintSpend = moves * 600L - balance))
                assertEquals(balance, restored.humanScore)
                val expected = if (balance >= target) GameStatus.AwaitingFinishOrContinue else GameStatus.HumanTurn
                assertEquals(expected, (game.aiMove() as EngineResult.Applied).snapshot.status)
            }
        }
    }

    @Test fun longChainBelowTargetStillGetsReply() {
        for (mode in Difficulty.values()) {
            for (moves in listOf(1, 41)) {
                val f = thresholdFixture(mode, moves, humanRank = 1.0, multiplier = 1)
                val visits = f.visits
                val state = (f.aiMove() as EngineResult.Applied).snapshot
                assertEquals(GameStatus.HumanTurn, state.status)
                assertNull(state.humanVictory)
                assertEquals(visits + 1, f.visits)
            }
        }
    }

    @Test fun hardExhaustionEndsGame() {
        val exhausted = EngineFixture(listOf(rankedCity("m", "Москва", 1, 0.9), rankedCity("a", "Афины", 3, 0.0)))
        exhausted.start(exhausted.config.copy(difficulty = Difficulty.Hard))
        exhausted.submit("Афины")
        val result = exhausted.aiMove() as EngineResult.Applied
        assertEquals(GameResult.HumanWon(HumanVictoryReason.AiNoMoves), result.snapshot.result)
        assertEquals(CompletionReason.AiNoMoves, result.snapshot.completionReason)
        assertEquals(100L, result.snapshot.humanScore)
        assertEquals(2, result.events.size)
        assertTrue(result.events.last() is EngineEvent.SessionFinished)
        assertEquals(EngineRejection.WrongPhase, (exhausted.engine.execute(EngineCommand.Continue(exhausted.header())) as EngineResult.Rejected).reason)
    }
}
