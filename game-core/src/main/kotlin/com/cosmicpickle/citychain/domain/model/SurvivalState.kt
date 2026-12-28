package com.cosmicpickle.citychain.domain.model

data class SurvivalRules(val initialLives: Int = 3, val maxLives: Int = 5, val urgentSeconds: Int = 10) {
    init { require(initialLives in 1..maxLives && urgentSeconds > 0) }
    fun start(lives: Int = initialLives): SurvivalState {
        val slots = lives.coerceAtMost(maxLives)
        return SurvivalState(slots, slots, maxLives)
    }
}

data class SurvivalState(val lives: Int, val slots: Int, val maxLives: Int) {
    init { require(slots in 1..maxLives && lives in 0..slots) }
    internal fun loseLife() = copy(lives = lives - 1)
}
