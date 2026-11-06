package com.example.citygame.domain.ai

import com.example.citygame.domain.model.Difficulty

/** Pure voluntary decision; exhaustion, victory and session lifecycle belong to the engine. */
object AISurrenderPolicy {
    fun shouldSurrender(
        difficulty: Difficulty,
        humanScore: Long,
        humanCorrectMoves: Int,
        voluntarySurrenderEnabled: Boolean,
    ): Boolean {
        require(humanScore >= 0) { "humanScore must be nonnegative" }
        require(humanCorrectMoves >= 0) { "humanCorrectMoves must be nonnegative" }
        if (!voluntarySurrenderEnabled) return false
        val thresholds = DifficultyProfile.forDifficulty(difficulty).voluntarySurrender ?: return false
        return humanScore >= thresholds.score && humanCorrectMoves >= thresholds.correctMoves
    }
}
