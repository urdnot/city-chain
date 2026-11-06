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
