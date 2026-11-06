package com.example.citygame.domain.ai

import com.example.citygame.domain.catalog.AICandidate
import com.example.citygame.domain.catalog.AICandidateQuery
import com.example.citygame.domain.catalog.AICitiesStore
import com.example.citygame.domain.model.Difficulty

class AIMovePlanner(private val store: AICitiesStore, private val random: RandomSource) {
    /**
     * One synchronous pass. The caller must not mutate [usedCityIds] during this call.
     * null means successful exhaustion, while source/random failures propagate.
     */
    fun chooseMove(difficulty: Difficulty, requiredFirstLetter: Char?, usedCityIds: Set<String>): AICandidate? {
        val query = AICandidateQuery(requiredFirstLetter, DifficultyProfile.forDifficulty(difficulty).maxCityDifficulty)
        var selected: AICandidate? = null
        var totalWeight = 0.0
        store.visitCandidates(query) { candidate ->
            if (candidate.cityId !in usedCityIds) {
                val weight = selectionWeight(candidate.data.familiarityRank)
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
