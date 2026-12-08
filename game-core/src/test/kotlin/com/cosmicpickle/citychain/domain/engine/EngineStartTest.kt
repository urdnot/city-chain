package com.cosmicpickle.citychain.domain.engine

import org.junit.Assert.*
import org.junit.Test

class EngineStartTest {
    @Test fun appStartsBeforeHumanInputAndOldSnapshotStaysIndependent() {
        val f = EngineFixture()
        val result = f.start() as EngineResult.Applied
        val state = result.snapshot
        assertEquals(1L, state.revision)
        assertEquals("Москва", state.history.moves.single().playedName)
        assertEquals('а', state.requiredFirstLetter)
        assertEquals(0L, state.humanScore)
        assertEquals(0, state.humanCorrectMoves)
        assertEquals(setOf("moscow"), state.usedCityIds)
        assertNull(state.result)
        assertThrows(UnsupportedOperationException::class.java) { (result.events as MutableList).clear() }
    }

    @Test fun incompatibilityFailsBeforeAnyCatalogRead() {
        for (kind in 0..4) {
            val f = EngineFixture()
            val config = when (kind) {
                0 -> f.config.copy(rulesVersion = "other")
                1 -> f.config.copy(scoringVersion = 2)
                2 -> f.config.copy(catalogVersion = "other")
                3 -> { f.dataVersion = "other"; f.config }
                else -> { f.aiVersion = "other"; f.config }
            }
            assertTrue((f.start(config) as EngineResult.Failed).failure is EngineFailure.IncompatibleConfiguration)
            assertNull(f.engine.snapshot())
            assertEquals(0, f.visits + f.nameReads + f.dataReads + f.draws)
        }
    }

    @Test fun emptyAndFailingStartAreNotVictoriesAndFailedCommandCanRetry() {
        val empty = EngineFixture(emptyList())
        assertEquals(EngineFailure.InitialCatalogEmpty, (empty.start() as EngineResult.Failed).failure)
        assertNull(empty.engine.snapshot())
        assertEquals(listOf(1), empty.levels)
        val f = EngineFixture()
        f.sourceFailure = IllegalStateException("offline source failure")
        f.failAfterEmission = true
        assertTrue((f.start() as EngineResult.Failed).failure is EngineFailure.OperationFailed)
        assertNull(f.engine.snapshot())
        f.sourceFailure = null
        assertTrue(f.start() is EngineResult.Applied)
        assertEquals(1, f.engine.snapshot()!!.history.moves.size)
    }
}
