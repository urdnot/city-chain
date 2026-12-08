package com.cosmicpickle.citychain.domain.scoring

import com.cosmicpickle.citychain.domain.model.Difficulty

class ScoreTargets(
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
}
