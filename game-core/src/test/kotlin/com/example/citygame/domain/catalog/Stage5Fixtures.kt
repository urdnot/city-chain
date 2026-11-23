package com.example.citygame.domain.catalog

import com.example.citygame.domain.model.City
import com.example.citygame.domain.model.CityNames
import com.example.citygame.domain.model.GameLanguage

internal fun rankedCity(
    id: String,
    name: String = "Москва",
    difficulty: Int = 1,
    rank: Double = 0.5,
    aliases: List<String> = emptyList(),
): AICandidate = AICandidate(
    City(id, mapOf(GameLanguage.Russian to CityNames(name, aliases))),
    CityGameplayData(id, GameLanguage.Russian, difficulty, rank),
)

/** Names are an independent fixture now that AI candidates intentionally carry no City. */
internal fun AICandidate.testCity(aliases: List<String> = emptyList()): City =
    City(cityId, mapOf(data.language to CityNames(canonicalName, aliases)))
