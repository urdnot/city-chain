package com.example.citygame.domain.ai

import com.example.citygame.domain.model.Difficulty

/** Pure voluntary decision; exhaustion, victory and session lifecycle belong to the engine. */
class AISurrenderPolicy(
    private val easy: Long,
    private val medium: Long,
    private val hard: Long,
) {
    init { require(easy > 0 && medium > 0 && hard > 0) }

    fun targetFor(difficulty: Difficulty): Long = when (difficulty) {
        Difficulty.Easy -> easy
        Difficulty.Medium -> medium
        Difficulty.Hard -> hard
    }

    fun shouldSurrender(
        difficulty: Difficulty,
        humanScore: Long,
        voluntarySurrenderEnabled: Boolean,
    ): Boolean {
        require(humanScore >= 0) { "humanScore must be nonnegative" }
        return voluntarySurrenderEnabled && humanScore >= targetFor(difficulty)
    }
}
