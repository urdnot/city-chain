package com.cosmicpickle.citychain.domain.engine

import com.cosmicpickle.citychain.domain.catalog.rankedCity
import com.cosmicpickle.citychain.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class EngineAiMoveTest {
    @Test fun completeBasicChainHasRightLettersScoresAndImmutablePrefix() {
        val f = EngineFixture()
        val start = (f.start() as EngineResult.Applied).snapshot
        val human = (f.submit("Афины") as EngineResult.Applied).snapshot
        val app = (f.aiMove() as EngineResult.Applied).snapshot
        assertEquals(listOf("Москва", "Афины", "Нью-Йорк"), app.history.moves.map { it.playedName })
        assertEquals(listOf('а', 'н', 'к'), app.history.moves.map { it.gameLetter })
        assertEquals(listOf(0L, 50L, 0L), app.history.moves.map { it.points })
        assertEquals(50L, app.humanScore)
        assertEquals(1, app.humanCorrectMoves)
        assertEquals(3L, app.revision)
        assertEquals(GameStatus.HumanTurn, app.status)
        assertEquals(1, start.history.moves.size)
        assertEquals(2, human.history.moves.size)
        assertEquals(setOf("moscow", "athens", "ny"), app.usedCityIds)
    }

    @Test fun wrongLetterLevelCanonicalOrIndicatorsFailWithoutReroll() {
        for (kind in 0..3) {
            val f = EngineFixture(EngineFixture().entries + listOf(
                rankedCity("tula", "Тула", 1, 0.8), rankedCity("norilsk", "Норильск", 3, 0.0)))
            f.start()
            val before = (f.submit("Афины") as EngineResult.Applied).snapshot
            when (kind) {
                0 -> f.overrideCandidates = listOf(f.entries.first { it.cityId == "tula" })
                1 -> f.overrideCandidates = listOf(f.entries.first { it.cityId == "norilsk" })
                2 -> f.missingNames = setOf("ny")
                3 -> f.transformData = { it.copy(familiarityRank = 0.0) }
            }
            val visits = f.visits
            assertTrue((f.aiMove() as EngineResult.Failed).failure is EngineFailure.CatalogInconsistent)
            assertEquals(visits + 1, f.visits)
            assertSame(before, f.engine.snapshot())
            assertNull(before.humanVictory)
        }
    }

    @Test fun sourceAndRandomErrorsDoNotBecomeAnAcceptedMoveOrVictory() {
        for (kind in 0..2) {
            val f = EngineFixture(EngineFixture().entries + rankedCity("novgorod", "Новгород", 1, 0.8))
            f.start()
            val before = (f.submit("Афины") as EngineResult.Applied).snapshot
            when (kind) {
                0 -> { f.sourceFailure = IllegalStateException("source"); f.failAfterEmission = true }
                1 -> f.randomFailure = IllegalStateException("rng")
                2 -> f.randomValue = 1.0
            }
            assertTrue((f.aiMove() as EngineResult.Failed).failure is EngineFailure.OperationFailed)
            assertSame(before, f.engine.snapshot())
            assertNull(before.result)
            assertNull(before.humanVictory)
        }
    }
}
