package com.cosmicpickle.citychain.domain.ai

import com.cosmicpickle.citychain.domain.catalog.AICandidate
import com.cosmicpickle.citychain.domain.catalog.AICandidateQuery
import com.cosmicpickle.citychain.domain.catalog.AICitiesStore
import com.cosmicpickle.citychain.domain.model.Difficulty

enum class SelectionMode { APP_MOVE, HINT }

class AIMovePlanner(private val store: AICitiesStore, private val random: RandomSource) {
    private val letters by lazy { LetterWeights(store.language) }

    internal fun recordAppMove(letter: Char) = letters.record(letter)

    /**
     * One synchronous pass. The caller must not mutate [usedCityIds] during this call.
     * null means successful exhaustion, while source/random failures propagate.
     */
    fun chooseMove(
        difficulty: Difficulty,
        requiredFirstLetter: Char?,
        usedCityIds: Set<String>,
        mode: SelectionMode,
    ): AICandidate? {
        val weights = when (mode) {
            SelectionMode.APP_MOVE -> letters
            SelectionMode.HINT -> null
        }
        val query = AICandidateQuery(requiredFirstLetter, DifficultyProfile.forDifficulty(difficulty).maxCityDifficulty,
            requireLastLetter = weights != null)
        var selected: AICandidate? = null
        var totalWeight = 0.0
        store.visitCandidates(query) { candidate ->
            if (candidate.cityId !in usedCityIds) {
                val familiarity = selectionWeight(candidate.data.familiarityRank)
                val weight = if (weights == null) familiarity else {
                    check(candidate.lastLetterIndex >= 0) { "Missing game ending for ${candidate.cityId}" }
                    familiarity * weights[candidate.lastLetterIndex]
                }
                totalWeight += weight
                if (selected == null) {
                    selected = candidate
                } else {
                    val draw = random.nextDouble()
                    require(draw.isFinite() && draw >= 0.0 && draw < 1.0) {
                        "RandomSource must return a finite value in [0,1)"
                    }
                    if (draw < weight / totalWeight) selected = candidate
                }
            }
        }
        return selected
    }

    internal fun selectionWeight(familiarityRank: Double): Double =
        0.1 + 0.9 * familiarityRank * familiarityRank
}
