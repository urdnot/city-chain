package com.cosmicpickle.citychain.domain.engine

import com.cosmicpickle.citychain.domain.catalog.rankedCity
import com.cosmicpickle.citychain.domain.model.Difficulty
import org.junit.Assert.assertTrue

/** Generated names/IDs are synthetic; all have the playable first/last letter а. */
internal fun thresholdFixture(mode: Difficulty, humanMoves: Int, humanRank: Double = 0.0, futureRank: Double = humanRank, hintCostPoints: Int = 0, multiplier: Int = 6,
    targets: com.cosmicpickle.citychain.domain.scoring.ScoreTargets = com.cosmicpickle.citychain.domain.ai.testScoreTargets): EngineFixture {
    val alphabet = "бвгджзклмнпрстфхцчш"
    fun suffix(index: Int) = "${alphabet[index / alphabet.length]}${alphabet[index % alphabet.length]}"
    fun level(rank: Double) = when {
        rank >= 0.6 -> 1
        rank >= 0.4585 -> 2
        else -> 3
    }
    val size = humanMoves + 4
    val entries = (0..size).map { rankedCity("app-$it", "А${suffix(it)}ба", 1, 0.9) } +
        (0..size).map {
            val rank = if (it >= humanMoves) futureRank else humanRank
            rankedCity("human-$it", "А${suffix(it)}ва", level(rank), rank)
        }
    val fixture = EngineFixture(entries, targets = targets)
    assertTrue(fixture.start(fixture.config.copy(difficulty = mode, hintCostPoints = hintCostPoints)) is EngineResult.Applied)
    repeat(humanMoves) { index ->
        assertTrue(fixture.submit(entries.first { it.cityId == "human-$index" }.canonicalName, multiplier = multiplier) is EngineResult.Applied)
        if (index < humanMoves - 1) assertTrue(fixture.aiMove() is EngineResult.Applied)
    }
    return fixture
}
