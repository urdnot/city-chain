package com.cosmicpickle.citychain.domain.catalog

import com.cosmicpickle.citychain.domain.language.letterIndex
import com.cosmicpickle.citychain.domain.model.City
import com.cosmicpickle.citychain.domain.model.GameLanguage

/** Stored indicators for one city/language; never recomputed during play. */
data class CityGameplayData(
    val cityId: String,
    val language: GameLanguage,
    val difficulty: Int,
    val familiarityRank: Double,
) {
    init {
        require(cityId.isNotBlank()) { "cityId must not be blank" }
        require(difficulty in 1..3) { "difficulty must be within [1,3]" }
        require(familiarityRank.isFinite() && familiarityRank in 0.0..1.0) {
            "familiarityRank must be finite and within [0,1]"
        }
    }
}

/** AI always plays this city's canonical name in the indicators' language. */
data class AICandidate(
    val cityId: String,
    val canonicalName: String,
    val data: CityGameplayData,
    val lastLetter: Char? = null,
) {
    internal val lastLetterIndex = lastLetter?.let(::letterIndex) ?: -1

    constructor(city: City, data: CityGameplayData) : this(city.id,
        requireNotNull(city.names[data.language]) { "City has no selected language" }.canonicalName, data)

    init {
        require(cityId == data.cityId) { "city and gameplay data IDs must match" }
        require(canonicalName.isNotBlank()) { "canonical name must not be blank" }
    }
}
