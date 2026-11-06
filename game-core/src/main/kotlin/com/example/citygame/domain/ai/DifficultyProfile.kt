package com.example.citygame.domain.ai

import com.example.citygame.domain.model.Difficulty

data class SurrenderThresholds(val score: Long, val correctMoves: Int) {
    init { require(score > 0 && correctMoves > 0) { "Surrender thresholds must be positive" } }
}

class DifficultyProfile private constructor(
    val maxCityDifficulty: Int,
    val voluntarySurrender: SurrenderThresholds?,
) {
    companion object {
        private val easy = DifficultyProfile(1, SurrenderThresholds(1100, 17))
        private val medium = DifficultyProfile(2, SurrenderThresholds(1650, 25))
        private val hard = DifficultyProfile(3, SurrenderThresholds(2750, 41))
        private val expert = DifficultyProfile(4, null)

        fun forDifficulty(difficulty: Difficulty): DifficultyProfile = when (difficulty) {
            Difficulty.Easy -> easy
            Difficulty.Medium -> medium
            Difficulty.Hard -> hard
            Difficulty.Expert -> expert
        }
    }
}
