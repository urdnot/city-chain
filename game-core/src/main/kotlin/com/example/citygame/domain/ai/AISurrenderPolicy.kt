package com.example.citygame.domain.ai

import com.example.citygame.domain.model.Difficulty

data class SurrenderThresholds(val score: Long, val correctMoves: Int) {
    init { require(score > 0 && correctMoves > 0) { "Surrender thresholds must be positive" } }
}

/** Pure voluntary decision; exhaustion, victory and session lifecycle belong to the engine. */
class AISurrenderPolicy(
    private val easy: SurrenderThresholds,
    private val medium: SurrenderThresholds,
    private val hard: SurrenderThresholds,
) {
    fun thresholdsFor(difficulty: Difficulty): SurrenderThresholds? = when (difficulty) {
        Difficulty.Easy -> easy
        Difficulty.Medium -> medium
        Difficulty.Hard -> hard
        Difficulty.Expert -> null
    }

    fun shouldSurrender(
        difficulty: Difficulty,
        humanScore: Long,
        humanCorrectMoves: Int,
        voluntarySurrenderEnabled: Boolean,
    ): Boolean {
        require(humanScore >= 0) { "humanScore must be nonnegative" }
        require(humanCorrectMoves >= 0) { "humanCorrectMoves must be nonnegative" }
        if (!voluntarySurrenderEnabled) return false
        val thresholds = thresholdsFor(difficulty) ?: return false
        return humanScore >= thresholds.score && humanCorrectMoves >= thresholds.correctMoves
    }
}
