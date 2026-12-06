package com.example.citygame.domain.engine

import com.example.citygame.domain.catalog.rankedCity
import com.example.citygame.domain.catalog.testCity
import com.example.citygame.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class PaidCityHintTest {
    private fun EngineFixture.hint() = (engine.execute(EngineCommand.RequestCityHint(header())) as EngineResult.Applied).snapshot

    @Test fun escalatesFromNextLevelAndStopsOnFirstMatch() {
        for (difficulty in Difficulty.entries) for (level in 1..3) {
            val f = EngineFixture(listOf(rankedCity("start", "Москва", 1, .9), rankedCity("next", "Анапа", level, .4)))
            f.overrideCandidates = listOf(f.entries.first())
            val before = f.start(f.config.copy(difficulty = difficulty)).snapshot!!
            f.overrideCandidates = null
            val hint = f.hint()
            val first = minOf(difficulty.ordinal + 2, 3)
            assertEquals(1 + maxOf(level - first, 0) + 1, f.visits)
            assertEquals("next", hint.paidHint!!.cityId)
            assertSame(before.history, hint.history)
            assertEquals(difficulty, hint.effectiveAiDifficulty)
            assertEquals(GameStatus.HumanTurn, hint.status)
        }
    }

    @Test fun sourceFailureAndExhaustionKeepBalanceAndHistory() {
        val f = EngineFixture(listOf(rankedCity("start", "Анапа", 1, .9)))
        val before = f.start().snapshot!!
        f.sourceFailure = IllegalStateException("catalog unavailable")
        assertTrue(f.engine.execute(EngineCommand.RequestCityHint(f.header())) is EngineResult.Failed)
        f.sourceFailure = null
        assertSame(before, f.hint())
        assertNull(before.paidHint)
    }

    @Test fun purchaseDebitsOnceAndExitUsesNetScore() {
        for (cost in listOf(0, 30, 50, 80)) {
            val f = EngineFixture(listOf(rankedCity("start", "Москва", 1, .9), rankedCity("human", "Афины", 2, .5),
                rankedCity("ai", "Нарва", 1, .9), rankedCity("hint", "Анапа", 2, .5)))
            f.overrideCandidates = listOf(f.entries.first())
            f.start(f.config.copy(hintCostPoints = cost))
            f.overrideCandidates = null
            f.submit("Афины")
            f.aiMove()
            val command = EngineCommand.RequestCityHint(f.header())
            val state = f.engine.execute(command).snapshot!!
            assertEquals(50L - minOf(cost, 50), state.humanScore)
            assertTrue(f.engine.execute(command) is EngineResult.AlreadyApplied)
            assertSame(state, f.hint())
            val end = f.engine.execute(EngineCommand.Surrender(f.header())).snapshot!!
            assertEquals(state.humanScore, end.humanScore)
            assertNull(end.paidHint)
        }
    }

    @Test fun rewardUsesResolvedIdIncludingAliasesAndAmbiguousNames() {
        val entries = listOf(rankedCity("m", "Москва", 1, .9), rankedCity("a", "Афины", 2, .5),
            rankedCity("b", "Афины", 3, .4))
        for (input in listOf("Афины", "Афина")) for (selected in listOf("a", "b")) {
            val f = EngineFixture(entries, entries.map {
                val city = it.testCity(if (it.cityId != "m") listOf("Афина") else emptyList())
                City(city.id, city.names, if (city.id == "m") "RU" else " gr ")
            })
            f.start(f.config.copy(hintCostPoints = 50))
            val hinted = f.hint()
            assertNull(hinted.independentChainLength)
            assertEquals(0L, hinted.hintSpend)
            assertEquals("a", hinted.paidHint!!.cityId)
            assertTrue(f.submit("Москва") is EngineResult.Rejected)
            val choice = f.submit(input).snapshot!!.pendingChoice!!
            val accepted = f.engine.execute(EngineCommand.Confirm(f.header(), choice.token, selected)).snapshot!!
            assertEquals(1, accepted.humanCorrectMoves)
            assertEquals(GameStatus.AppTurn, accepted.status)
            assertEquals(if (selected == "a") 0 else 1, accepted.independentChainLength)
            assertEquals(if (selected == "a") emptyMap() else mapOf("GR" to 1), accepted.countryCounts)
            assertEquals(selected, accepted.history.moves.last().cityId)
            assertEquals(selected == "a", accepted.humanScore == 0L)
            assertNull(accepted.paidHint)
        }
    }

    @Test fun missingOrInvalidCountryDoesNotChangeTheChain() {
        val entries = listOf(rankedCity("m", "Москва"), rankedCity("a", "Афины"))
        for (code in listOf(null, "", "???", "1A", "XK")) {
            val f = EngineFixture(entries, entries.map { City(it.cityId, it.testCity().names, code) })
            f.overrideCandidates = listOf(entries.first())
            f.start()
            val command = EngineCommand.Submit(f.header(), "Афины")
            val session = f.engine.execute(command).snapshot!!
            assertEquals(1, session.independentChainLength)
            assertEquals(if (code == "XK") mapOf("XK" to 1) else emptyMap(), session.countryCounts)
            assertTrue(f.engine.execute(command) is EngineResult.AlreadyApplied)
            assertEquals(session.countryCounts, f.engine.snapshot()!!.countryCounts)
        }
    }

    @Test fun netBalanceControlsVictoryAndContinuationUsesHard() {
        val f = thresholdFixture(Difficulty.Easy, 10, hintCostPoints = 400)
        f.aiMove()
        val state = f.hint()
        assertEquals(5600L, state.humanScore)
        f.submit(state.paidHint!!.name)
        assertEquals(11, f.engine.snapshot()!!.humanCorrectMoves)
        assertEquals(GameStatus.HumanTurn, f.aiMove().snapshot!!.status)
        val g = thresholdFixture(Difficulty.Easy, 11, hintCostPoints = 50)
        g.aiMove()
        g.engine.execute(EngineCommand.Continue(g.header()))
        val visits = g.visits
        val hinted = g.hint()
        assertEquals(6550L, hinted.humanScore)
        assertEquals(Difficulty.Hard, hinted.effectiveAiDifficulty)
        assertEquals(visits + 1, g.visits)
        val other = g.entries.first { it.cityId.startsWith("human-") &&
            it.cityId !in hinted.usedCityIds && it.canonicalName != hinted.paidHint!!.name }
        g.submit(other.canonicalName)
        val reply = g.aiMove() as EngineResult.Applied
        assertEquals(6650L, reply.snapshot.humanScore)
        assertEquals(GameStatus.HumanTurn, reply.snapshot.status)
        assertEquals(HumanVictoryReason.ScoreTargetReached, reply.snapshot.humanVictory)
        assertTrue(reply.events.single() is EngineEvent.MoveAccepted)
    }
}
