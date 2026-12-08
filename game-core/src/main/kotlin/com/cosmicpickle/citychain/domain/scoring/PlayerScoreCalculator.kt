package com.cosmicpickle.citychain.domain.scoring

import kotlin.math.pow
import kotlin.math.roundToInt

/** City Scoring v1: a reward calculation, not a session mutation. */
object PlayerScoreCalculator {
    const val VERSION = 1
    private const val BASE_POINTS = 20.0
    private const val RARITY_BONUS = 80.0
    private const val EXPONENT = 1.5
    private const val SCORE_STEP = 10

    fun calculatePoints(familiarityRank: Double): Long {
        require(familiarityRank.isFinite() && familiarityRank in 0.0..1.0) {
            "familiarityRank must be finite and within [0,1]"
        }
        val rawPoints = BASE_POINTS + RARITY_BONUS * (1.0 - familiarityRank).pow(EXPONENT)
        return roundToScoreStep(rawPoints)
    }

    internal fun roundToScoreStep(rawPoints: Double): Long =
        (rawPoints / SCORE_STEP).roundToInt().toLong() * SCORE_STEP
}
