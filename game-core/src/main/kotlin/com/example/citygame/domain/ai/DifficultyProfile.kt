package com.example.citygame.domain.ai

import com.example.citygame.domain.model.Difficulty

class DifficultyProfile private constructor(
    val maxCityDifficulty: Int,
) {
    companion object {
        private val easy = DifficultyProfile(1)
        private val medium = DifficultyProfile(2)
        private val hard = DifficultyProfile(3)
        private val expert = DifficultyProfile(4)

        fun forDifficulty(difficulty: Difficulty): DifficultyProfile = when (difficulty) {
            Difficulty.Easy -> easy
            Difficulty.Medium -> medium
            Difficulty.Hard -> hard
            Difficulty.Expert -> expert
        }
    }
}
