package com.cosmicpickle.citychain.session

import com.cosmicpickle.citychain.domain.catalog.CityGameplayData
import com.cosmicpickle.citychain.domain.model.GameChoice
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.domain.validation.ValidatedCandidate

/** Preserves the API order and considers unavailable candidates too. */
internal object CandidatePolicy {
    fun choose(choice: GameChoice, data: List<CityGameplayData>, language: GameLanguage): ValidatedCandidate {
        val byId = data.associateBy { it.cityId }
        check(byId.size == data.size) { "Duplicate gameplay data" }
        var selected: ValidatedCandidate? = null
        var maximum = Double.NEGATIVE_INFINITY
        for (candidate in choice.candidates) {
            val indicators = checkNotNull(byId[candidate.cityId]) { "Missing gameplay data: ${candidate.cityId}" }
            check(indicators.language == language) { "Incompatible gameplay language" }
            if (indicators.familiarityRank > maximum) {
                maximum = indicators.familiarityRank
                selected = candidate
            }
        }
        return checkNotNull(selected) { "Empty choice" }
    }
}
