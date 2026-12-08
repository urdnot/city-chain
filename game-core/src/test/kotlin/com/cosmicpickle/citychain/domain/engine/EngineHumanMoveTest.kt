package com.cosmicpickle.citychain.domain.engine

import com.cosmicpickle.citychain.domain.catalog.rankedCity
import com.cosmicpickle.citychain.domain.catalog.testCity
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.validation.RejectionReason
import org.junit.Assert.*
import org.junit.Test

class EngineHumanMoveTest {
    @Test fun exactMoveScoresOnceAndDoesNotFilterHumanDifficulty() {
        val f = EngineFixture(listOf(rankedCity("m", "Москва", 1, 0.9), rankedCity("a", "Афины", 3, 0.0)))
        val before = (f.start() as EngineResult.Applied).snapshot
        val result = f.submit("Афины") as EngineResult.Applied
        assertEquals(100L, result.snapshot.humanScore)
        assertEquals(1, result.snapshot.humanCorrectMoves)
        assertEquals(2L, result.snapshot.revision)
        assertEquals(GameStatus.AppTurn, result.snapshot.status)
        assertEquals('н', result.snapshot.requiredFirstLetter)
        assertEquals(setOf("m", "a"), result.snapshot.usedCityIds)
        assertEquals(0L, before.humanScore)
        val calls = f.exactCalls
        assertEquals(EngineRejection.WrongPhase, (f.submit("Афины") as EngineResult.Rejected).reason)
        assertEquals(calls, f.exactCalls)
    }

    @Test fun aliasesKeepTheirOwnLettersAndRanges() {
        val entries = listOf(rankedCity("k", "Кингисепп", 1, 0.9), rankedCity("s", "Санкт-Петербург", 2, 0.5))
        val f = EngineFixture(entries, entries.map { it.testCity(if (it.cityId == "s") listOf("Питер") else emptyList()) })
        f.start()
        val result = f.submit("Питер") as EngineResult.Applied
        val move = result.snapshot.history.moves.last()
        assertEquals("Питер", move.playedName)
        assertEquals("Санкт-Петербург", move.canonicalName)
        assertEquals('р', result.snapshot.requiredFirstLetter)
        assertEquals(LetterRange(4, 5), move.letterRange)
        assertEquals(50L, move.points)

        val longEntries = listOf(rankedCity("s", "Санкт-Петербург", 1, 0.9), rankedCity("t", "Тверь", 3, 0.0))
        val long = EngineFixture(longEntries, longEntries.map { it.testCity(if (it.cityId == "t") listOf("Город Тверь") else emptyList()) })
        long.start()
        val accepted = (long.submit("Город Тверь") as EngineResult.Applied).snapshot.history.moves.last()
        assertEquals(LetterRange(9, 10), accepted.letterRange)
        assertEquals("Тверь", accepted.canonicalName)
    }

    @Test fun invalidWrongLetterAndUsedAliasLeaveHistoryUnchanged() {
        val entries = listOf(rankedCity("m", "Москва", 1, 0.9), rankedCity("a", "Афины", 2, 0.5), rankedCity("n", "Нью-Йорк", 1, 0.8))
        val f = EngineFixture(entries, entries.map { it.testCity(if (it.cityId == "m") listOf("Альфа") else emptyList()) })
        val before = (f.start() as EngineResult.Applied).snapshot
        listOf("!", "", "Нью-Йорк", "Альфа", "Неизвестныйгород").forEach { input ->
            val result = f.submit(input)
            assertTrue("$input -> $result", result is EngineResult.Rejected)
            assertSame(before, result.snapshot)
        }
        val repeated = f.submit("Альфа") as EngineResult.Rejected
        assertEquals(EngineRejection.InvalidMove(RejectionReason.CityAlreadyUsed("m")), repeated.reason)
        assertEquals(0, before.humanCorrectMoves)
    }

    @Test fun missingFailingOrWrongMetadataNeverPartiallyAppliesAndAllowsRetry() {
        val f = EngineFixture()
        val before = (f.start() as EngineResult.Applied).snapshot
        val command = EngineCommand.Submit(f.header("input"), "Афины")
        f.missingMetadata = setOf("athens")
        assertTrue((f.engine.execute(command) as EngineResult.Failed).failure is EngineFailure.CatalogInconsistent)
        assertSame(before, f.engine.snapshot())
        f.missingMetadata = emptySet()
        f.metadataFailure = IllegalStateException("metadata failed")
        assertTrue((f.engine.execute(command) as EngineResult.Failed).failure is EngineFailure.OperationFailed)
        f.metadataFailure = null
        f.transformData = { it.copy(cityId = "other") }
        assertTrue(f.engine.execute(command) is EngineResult.Failed)
        assertSame(before, f.engine.snapshot())
        f.transformData = { it }
        assertEquals(50L, (f.engine.execute(command) as EngineResult.Applied).snapshot.humanScore)
    }
}
