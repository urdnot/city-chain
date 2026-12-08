package com.cosmicpickle.citychain.domain.ai

import com.cosmicpickle.citychain.domain.model.Difficulty

class DifficultyProfile private constructor(
    val maxCityDifficulty: Int,
) {
    companion object {
        private val easy = DifficultyProfile(1)
        private val medium = DifficultyProfile(2)
        private val hard = DifficultyProfile(3)

        fun forDifficulty(difficulty: Difficulty): DifficultyProfile = when (difficulty) {
            Difficulty.Easy -> easy
            Difficulty.Medium -> medium
            Difficulty.Hard -> hard
        }
    }
}
