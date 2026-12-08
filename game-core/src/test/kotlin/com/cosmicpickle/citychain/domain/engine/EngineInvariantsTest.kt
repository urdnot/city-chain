package com.cosmicpickle.citychain.domain.engine

import com.cosmicpickle.citychain.domain.ai.testScoreTargets
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.search.*
import com.cosmicpickle.citychain.domain.ai.RandomSource
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class EngineInvariantsTest {
    private fun invariant(state: GameSession) {
        val moves = state.history.moves
        assertEquals(moves.filter { it.player == Player.Human }.sumOf { it.points }, state.humanScore)
        assertEquals(moves.count { it.player == Player.Human }, state.humanCorrectMoves)
        assertEquals(moves.map { it.cityId }.toSet(), state.usedCityIds)
        assertEquals(moves.size, state.usedCityIds.size)
        assertEquals(moves.lastOrNull()?.gameLetter, state.requiredFirstLetter)
        moves.forEachIndexed { index, move ->
            assertEquals(if (index % 2 == 0) Player.App else Player.Human, move.player)
            if (move.player == Player.App) assertEquals(0L, move.points)
        }
    }

    @Test fun completeGameRejectsBadCommandsAndDelayedReplaysReturnLatestState() {
        val f = EngineFixture()
        val start = f.start() as EngineResult.Applied
        invariant(start.snapshot)
        val accepted = ArrayList<GameSession>()
        accepted.add(start.snapshot)
        assertTrue(f.submit("!") is EngineResult.Rejected)
        assertSame(start.snapshot, f.engine.snapshot())
        val humanCommand = EngineCommand.Submit(f.header("human"), "Афины")
        val human = f.engine.execute(humanCommand) as EngineResult.Applied
        accepted.add(human.snapshot)
        val noIo = listOf(f.visits, f.draws, f.dataReads, f.nameReads, f.exactCalls)
        assertEquals(EngineRejection.StaleRevision, (f.engine.makeAiMove(f.header(revision = 1)) as EngineResult.Rejected).reason)
        assertEquals(EngineRejection.WrongSession, (f.engine.makeAiMove(f.header(sessionId = "foreign")) as EngineResult.Rejected).reason)
        assertEquals(noIo, listOf(f.visits, f.draws, f.dataReads, f.nameReads, f.exactCalls))
        val aiCommand = EngineCommand.MakeAiMove(f.header("ai"))
        val ai = f.engine.execute(aiCommand) as EngineResult.Applied
        accepted.add(ai.snapshot)
        val end = f.engine.surrenderHuman(f.header()) as EngineResult.Applied
        accepted.add(end.snapshot)
        val endReads = listOf(f.visits, f.draws, f.dataReads, f.nameReads, f.exactCalls)
        for (command in listOf(humanCommand, aiCommand, EngineCommand.Start(CommandHeader("start", "s", 0), f.config))) {
            assertSame(end.snapshot, (f.engine.execute(command) as EngineResult.AlreadyApplied).snapshot)
        }
        assertEquals(endReads, listOf(f.visits, f.draws, f.dataReads, f.nameReads, f.exactCalls))
        accepted.forEach(::invariant)
        assertEquals(listOf(1L, 2L, 3L, 4L), accepted.map { it.revision })
        assertEquals(listOf(1, 2, 3, 3), accepted.map { it.history.moves.size })
        assertEquals(listOf(0L, 50L, 50L, 50L), accepted.map { it.humanScore })
        assertThrows(UnsupportedOperationException::class.java) { (start.snapshot.history.moves as MutableList).clear() }
        assertThrows(UnsupportedOperationException::class.java) { (human.events as MutableList).clear() }
    }

    @Test fun concurrentIdenticalAiRequestsAddExactlyOneMove() {
        val f = EngineFixture()
        f.start()
        f.submit("Афины")
        val command = EngineCommand.MakeAiMove(f.header("ai"))
        val visits = f.visits
        val results = concurrent({ f.engine.execute(command) }, { f.engine.execute(command) })
        assertEquals(1, results.count { it is EngineResult.Applied })
        assertEquals(1, results.count { it is EngineResult.AlreadyApplied })
        assertEquals(visits + 1, f.visits)
        assertEquals(3, f.engine.snapshot()!!.history.moves.size)
        invariant(f.engine.snapshot()!!)
    }

    @Test fun cancellationDoesNotCommitAndReleasesEngineForSameRequestRetry() {
        val f = EngineFixture()
        f.start()
        val before = (f.submit("Афины") as EngineResult.Applied).snapshot
        val command = EngineCommand.MakeAiMove(f.header("cancelled-ai"))
        val cancellation = CancellationException("cancelled by caller")
        f.sourceFailure = cancellation
        f.failAfterEmission = true
        assertSame(cancellation, assertThrows(CancellationException::class.java) { f.engine.execute(command) })
        assertSame(before, f.engine.snapshot())
        f.sourceFailure = null
        assertTrue(f.engine.execute(command) is EngineResult.Applied)
        invariant(f.engine.snapshot()!!)
    }

    @Test fun fatalErrorIsNotMaskedAndDoesNotLeaveEngineBusy() {
        val f = EngineFixture()
        val fatal = AssertionError("fatal source error")
        f.onVisit = { throw fatal }
        assertSame(fatal, assertThrows(AssertionError::class.java) { f.start() })
        assertNull(f.engine.snapshot())
        f.onVisit = null
        assertTrue(f.start() is EngineResult.Applied)
    }

    @Test fun lookupErrorsAndChangedVersionsDoNotBecomeNoMatchOrVictory() {
        val f = EngineFixture()
        val before = (f.start() as EngineResult.Applied).snapshot
        f.lookupFailure = IllegalStateException("lookup failed")
        assertTrue(f.submit("Афины") is EngineResult.Failed)
        assertSame(before, f.engine.snapshot())
        f.lookupFailure = null
        f.dataVersion = "changed"
        assertTrue((f.submit("Афины") as EngineResult.Failed).failure is EngineFailure.IncompatibleConfiguration)
        assertSame(before, f.engine.snapshot())

        val fuzzy = EngineFixture()
        val broken = object : PlayerCitiesLookup by fuzzy.names {
            override fun findSimilar(normalizedKey: String, maxDistance: Int, requiredFirstLetter: Char?): List<CityNameMatch> = error("fuzzy source failed")
        }
        val engine = GameEngine(testScoreTargets, broken, fuzzy.data, fuzzy.ai, RandomSource { Math.nextDown(1.0) }, fuzzy.config.rulesVersion,
            com.cosmicpickle.citychain.domain.language.GameLanguageProfiles.russian.copy(rulesVersion = fuzzy.config.rulesVersion))
        val started = engine.startSession(CommandHeader("start", "s", 0), fuzzy.config) as EngineResult.Applied
        assertTrue(engine.submitHumanMove(CommandHeader("typo", "s", 1), "Афини") is EngineResult.Failed)
        assertSame(started.snapshot, engine.snapshot())
    }
}
