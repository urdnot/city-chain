package com.cosmicpickle.citychain.domain.engine

import com.cosmicpickle.citychain.domain.catalog.testCity

import com.cosmicpickle.citychain.domain.catalog.rankedCity
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.search.MatchKind
import com.cosmicpickle.citychain.domain.validation.CandidateEligibility
import com.cosmicpickle.citychain.domain.validation.RejectionReason
import com.cosmicpickle.citychain.domain.search.InMemoryPlayerCitiesLookup
import org.junit.Assert.*
import org.junit.Test

class EngineChoiceTest {
    @Test fun fuzzySuggestionWaitsAndDoesNotAcceptFirstCandidate() {
        val f = EngineFixture()
        val before = (f.start() as EngineResult.Applied).snapshot
        val result = f.submit("Афини") as EngineResult.Applied
        val state = result.snapshot
        assertEquals(GameStatus.AwaitingChoice, state.status)
        assertEquals(2L, state.revision)
        assertSame(before.history, state.history)
        assertEquals(0L, state.humanScore)
        assertEquals(0, state.humanCorrectMoves)
        val choice = state.pendingChoice!!
        assertEquals(MatchKind.Fuzzy, choice.matchKind)
        assertEquals("Афины", choice.candidates.first().playedName)
        assertEquals(ChoiceToken("s", 2), choice.token)
        assertThrows(UnsupportedOperationException::class.java) { (choice.candidates as MutableList).clear() }
        val calls = f.exactCalls
        assertEquals(EngineRejection.WrongPhase, (f.submit("Афины") as EngineResult.Rejected).reason)
        assertEquals(EngineRejection.WrongPhase, (f.aiMove() as EngineResult.Rejected).reason)
        assertEquals(calls, f.exactCalls)
        assertEquals(1, f.visits)
    }

    @Test fun exactHomonymsRemainSeparateAndWrongLetterFuzzyCandidatesAreExcluded() {
        val f = EngineFixture(listOf(rankedCity("m", "Москва", 1, 0.9),
            rankedCity("a", "Афины", 3, 0.0), rankedCity("b", "Афины", 2, 0.5)))
        f.start()
        val choice = (f.submit("Афины") as EngineResult.Applied).snapshot.pendingChoice!!
        assertEquals(MatchKind.Exact, choice.matchKind)
        assertEquals(listOf("a", "b"), choice.candidates.map { it.cityId })
        assertTrue(choice.candidates.all { it.eligibility == CandidateEligibility.Available })
        val wrongLetter = EngineFixture()
        wrongLetter.start()
        val rejected = wrongLetter.submit("Нью-Йор") as EngineResult.Rejected
        assertEquals(EngineRejection.InvalidMove(RejectionReason.NoMatch), rejected.reason)
    }

    @Test fun confirmsAgainstOriginalAcceptedContextExactlyOnce() {
        val f = EngineFixture()
        f.start()
        val waiting = (f.submit("Афини") as EngineResult.Applied).snapshot
        val command = EngineCommand.Confirm(f.header("confirm"), waiting.pendingChoice!!.token, "athens")
        val result = f.engine.execute(command) as EngineResult.Applied
        assertEquals(3L, result.snapshot.revision)
        assertEquals(50L, result.snapshot.humanScore)
        assertEquals(1, result.snapshot.humanCorrectMoves)
        assertNull(result.snapshot.pendingChoice)
        assertEquals(GameStatus.AppTurn, result.snapshot.status)
        val reads = f.nameReads + f.dataReads
        assertSame(result.snapshot, (f.engine.execute(command) as EngineResult.AlreadyApplied).snapshot)
        assertEquals(reads, f.nameReads + f.dataReads)
        assertEquals(0L, waiting.humanScore)
        assertEquals(1, waiting.history.moves.size)
    }

    @Test fun cancellationAndNewChoiceInvalidateOldOrForeignTokens() {
        val f = EngineFixture()
        f.start()
        val old = (f.submit("Афини") as EngineResult.Applied).snapshot.pendingChoice!!.token
        val cancelled = f.engine.execute(EngineCommand.CancelChoice(f.header(), old)) as EngineResult.Applied
        assertEquals(GameStatus.HumanTurn, cancelled.snapshot.status)
        assertEquals(0L, cancelled.snapshot.humanScore)
        val waiting = (f.submit("Афини") as EngineResult.Applied).snapshot
        val reads = f.nameReads + f.dataReads
        for (token in listOf(old, waiting.pendingChoice!!.token.copy(sessionId = "other"))) {
            val result = f.engine.execute(EngineCommand.Confirm(f.header(), token, "athens")) as EngineResult.Rejected
            assertEquals(EngineRejection.StaleChoice, result.reason)
            assertSame(waiting, result.snapshot)
        }
        assertEquals(reads, f.nameReads + f.dataReads)
    }

    @Test fun invalidChangedOrFailingChoiceLeavesPendingStateAndCanBeCancelled() {
        val f = EngineFixture()
        f.start()
        val waiting = (f.submit("Афини") as EngineResult.Applied).snapshot
        val token = waiting.pendingChoice!!.token
        assertEquals(EngineRejection.InvalidMove(RejectionReason.InvalidChoice), (f.engine.execute(
            EngineCommand.Confirm(f.header(), token, "not-in-list")) as EngineResult.Rejected).reason)
        f.alternateNames = InMemoryPlayerCitiesLookup(listOf(rankedCity("athens", "Алма").testCity()), f.config.catalogVersion)
        assertTrue(f.engine.execute(EngineCommand.Confirm(f.header(), token, "athens")) is EngineResult.Rejected)
        f.alternateNames = null
        f.metadataFailure = IllegalStateException("metadata unavailable")
        val command = EngineCommand.Confirm(f.header(), token, "athens")
        assertTrue(f.engine.execute(command) is EngineResult.Failed)
        assertSame(waiting, f.engine.snapshot())
        f.metadataFailure = null
        assertTrue(f.engine.execute(command) is EngineResult.Applied)

        val unavailable = EngineFixture()
        unavailable.start()
        val state = (unavailable.submit("Афини") as EngineResult.Applied).snapshot
        unavailable.missingNames = setOf("athens")
        assertTrue(unavailable.engine.execute(EngineCommand.Confirm(unavailable.header(), state.pendingChoice!!.token, "athens"))
            is EngineResult.Rejected)
        assertSame(state, unavailable.engine.snapshot())
        unavailable.metadataFailure = IllegalStateException("still offline")
        assertTrue(unavailable.engine.execute(EngineCommand.CancelChoice(unavailable.header(), state.pendingChoice.token)) is EngineResult.Applied)
    }

    @Test fun bothHomonymousCitiesCanBeAcceptedByTheirSeparateIds() {
        val f = EngineFixture(listOf(rankedCity("m", "Москва", 1, 0.9),
            rankedCity("a", "Афины", 3, 0.0), rankedCity("b", "Афины", 2, 0.5), rankedCity("n", "Нарва", 1, 0.8)))
        f.start()
        val first = (f.submit("Афины") as EngineResult.Applied).snapshot.pendingChoice!!
        assertTrue(f.engine.confirmCandidate(f.header(), first.token, "a") is EngineResult.Applied)
        assertTrue(f.aiMove() is EngineResult.Applied)
        val second = (f.submit("Афины") as EngineResult.Applied).snapshot.pendingChoice!!
        assertTrue(second.candidates.first { it.cityId == "a" }.eligibility is CandidateEligibility.Unavailable)
        assertEquals(CandidateEligibility.Available, second.candidates.first { it.cityId == "b" }.eligibility)
        val accepted = f.engine.confirmCandidate(f.header(), second.token, "b") as EngineResult.Applied
        assertEquals(150L, accepted.snapshot.humanScore)
        assertEquals(2, accepted.snapshot.humanCorrectMoves)
        assertEquals(setOf("m", "a", "n", "b"), accepted.snapshot.usedCityIds)
    }
}
