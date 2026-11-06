package com.example.citygame.domain.catalog

import com.example.citygame.domain.model.City
import com.example.citygame.domain.model.GameLanguage

/** Stored indicators for one city/language; never recomputed during play. */
data class CityGameplayData(
    val cityId: String,
    val language: GameLanguage,
    val difficulty: Int,
    val familiarityRank: Double,
) {
    init {
        require(cityId.isNotBlank()) { "cityId must not be blank" }
        require(difficulty in 1..4) { "difficulty must be within [1,4]" }
        require(familiarityRank.isFinite() && familiarityRank in 0.0..1.0) {
            "familiarityRank must be finite and within [0,1]"
        }
    }
}

/** AI always plays this city's canonical name in the indicators' language. */
data class AICandidate(val city: City, val data: CityGameplayData) {
    init {
        require(city.id == data.cityId) { "city and gameplay data IDs must match" }
        require(city.names.containsKey(data.language)) { "city must have names for ${data.language}" }
    }

    val cityId: String get() = data.cityId
    val canonicalName: String get() = city.names.getValue(data.language).canonicalName
}
