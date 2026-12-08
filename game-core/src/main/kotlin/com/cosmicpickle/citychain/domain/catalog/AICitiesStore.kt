package com.cosmicpickle.citychain.domain.catalog

import com.cosmicpickle.citychain.domain.model.GameLanguage

interface CityGameplayLookup {
    val language: GameLanguage
    val catalogVersion: String
    fun find(cityId: String): CityGameplayData?
}

/** requiredFirstLetter is an already normalized game letter; null is the first move. */
data class AICandidateQuery(
    val requiredFirstLetter: Char?,
    val maxCityDifficulty: Int,
    /** Stores must supply the normalized game ending when requested. Hints can skip this column. */
    val requireLastLetter: Boolean = false,
) {
    init { require(maxCityDifficulty in 1..3) { "maxCityDifficulty must be within [1,3]" } }
}

interface AICitiesStore {
    val language: GameLanguage
    val catalogVersion: String

    /**
     * Synchronously visits each matching canonical city once. Does not retain [consume].
     * Source/consumer failures propagate. Adapters own resources for this call's duration.
     */
    fun visitCandidates(query: AICandidateQuery, consume: (AICandidate) -> Unit)
}
