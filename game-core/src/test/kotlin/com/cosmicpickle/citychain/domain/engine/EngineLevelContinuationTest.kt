package com.cosmicpickle.citychain.domain.engine

import com.cosmicpickle.citychain.domain.catalog.rankedCity
import com.cosmicpickle.citychain.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class EngineLevelContinuationTest {
    @Test fun scoreVictoryAlsoUsesHardForFirstAndLaterReplies() {
        verifyContinuation(Difficulty.Easy, 11)
        verifyContinuation(Difficulty.Hard, 28)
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
}

