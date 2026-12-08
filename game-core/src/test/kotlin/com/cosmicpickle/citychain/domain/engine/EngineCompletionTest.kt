package com.cosmicpickle.citychain.domain.engine

import com.cosmicpickle.citychain.domain.model.*
import org.junit.Assert.*
import org.junit.Test

internal fun wonFixture(phase: Int): EngineFixture {
    val f = thresholdFixture(Difficulty.Easy, 11)
    assertTrue(f.aiMove() is EngineResult.Applied)
    if (phase > 0) assertTrue(f.engine.continueAfterVictory(f.header()) is EngineResult.Applied)
    if (phase == 2) assertTrue(f.submit(f.entries.first { it.cityId == "human-11" }.canonicalName) is EngineResult.Applied)
    if (phase == 3) {
        assertTrue(f.submit("Абва") is EngineResult.Applied)
        assertEquals(GameStatus.AwaitingChoice, f.engine.snapshot()!!.status)
    }
    return f
}

class EngineCompletionTest {
    @Test fun surrenderBeforeVictoryIsDefeatAndFinishRequiresVictory() {
        for (pending in listOf(false, true)) {
            val f = EngineFixture()
            f.start()
            if (pending) f.submit("Афини")
            val before = f.engine.snapshot()!!
            assertEquals(EngineRejection.WrongPhase, (f.engine.finishSession(f.header()) as EngineResult.Rejected).reason)
            f.metadataFailure = IllegalStateException("finishing must not read metadata")
            val result = f.engine.surrenderHuman(f.header()) as EngineResult.Applied
            assertEquals(GameResult.AppWon(), result.snapshot.result)
            assertEquals(CompletionReason.HumanSurrendered, result.snapshot.completionReason)
            assertSame(before.history, result.snapshot.history)
            assertNull(result.snapshot.pendingChoice)
        }
        val appTurn = EngineFixture()
        appTurn.start()
        appTurn.submit("Афины")
        assertEquals(EngineRejection.WrongPhase, (appTurn.engine.surrenderHuman(appTurn.header()) as EngineResult.Rejected).reason)
        val abandoned = appTurn.engine.abandonSession(appTurn.header()) as EngineResult.Applied
        assertEquals(GameResult.Abandoned, abandoned.snapshot.result)
        assertEquals(50L, abandoned.snapshot.humanScore)
        assertTrue(abandoned.events.single() is EngineEvent.SessionAbandoned)
    }

    @Test fun completionAndSurrenderPreserveVictoryInEveryActivePhase() {
        for (phase in 0..3) {
            for (surrender in listOf(false, true)) {
                val f = wonFixture(phase)
                val before = f.engine.snapshot()!!
                val result = (if (surrender) f.engine.surrenderHuman(f.header()) else f.engine.finishSession(f.header())) as EngineResult.Applied
                assertEquals(GameResult.HumanWon(HumanVictoryReason.ScoreTargetReached), result.snapshot.result)
                assertEquals(CompletionReason.ExplicitFinish, result.snapshot.completionReason)
                assertEquals(before.humanScore, result.snapshot.humanScore)
                assertSame(before.history, result.snapshot.history)
                assertNull(result.snapshot.pendingChoice)
                assertEquals(before.revision + 1, result.snapshot.revision)
                val summary = result.events.single() as EngineEvent.SessionFinished
                assertEquals(before.humanScore, summary.score)
            }
        }
    }

    @Test fun abandonRetainsVictoryButIsDistinctFromExplicitFinish() {
        for (phase in 0..3) {
            val f = wonFixture(phase)
            val before = f.engine.snapshot()!!
            val result = f.engine.abandonSession(f.header()) as EngineResult.Applied
            assertEquals(before.humanVictory, result.snapshot.humanVictory)
            assertEquals(Player.Human, result.snapshot.result!!.winner)
            assertEquals(CompletionReason.Abandoned, result.snapshot.completionReason)
            assertTrue(result.events.single() is EngineEvent.SessionAbandoned)
        }
    }

    @Test fun finishedCannotBeReopenedAndDuplicateFinishIsSafe() {
        val f = wonFixture(1)
        val command = EngineCommand.Finish(f.header("finish"))
        val end = (f.engine.execute(command) as EngineResult.Applied).snapshot
        val reads = listOf(f.visits, f.draws, f.nameReads, f.dataReads, f.exactCalls)
        assertSame(end, (f.engine.execute(command) as EngineResult.AlreadyApplied).snapshot)
        val token = ChoiceToken("s", end.revision)
        val commands = listOf(
            EngineCommand.Submit(f.header(), "Афины"), EngineCommand.Confirm(f.header(), token, "athens"),
            EngineCommand.CancelChoice(f.header(), token), EngineCommand.MakeAiMove(f.header()),
            EngineCommand.Continue(f.header()), EngineCommand.Finish(f.header()),
            EngineCommand.Surrender(f.header()), EngineCommand.Abandon(f.header()),
            EngineCommand.Start(f.header(revision = 0), f.config),
        )
        commands.forEach { assertTrue(f.engine.execute(it) is EngineResult.Rejected) }
        assertSame(end, f.engine.snapshot())
        assertEquals(reads, listOf(f.visits, f.draws, f.nameReads, f.dataReads, f.exactCalls))
        assertNull(EngineFixture().engine.snapshot())
    }
}
