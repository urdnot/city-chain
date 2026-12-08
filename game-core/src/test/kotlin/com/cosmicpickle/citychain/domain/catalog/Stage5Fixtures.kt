package com.cosmicpickle.citychain.domain.catalog

import com.cosmicpickle.citychain.domain.model.City
import com.cosmicpickle.citychain.domain.model.CityNames
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.domain.language.CitySymbolResult
import com.cosmicpickle.citychain.domain.language.GameLanguageProfiles

internal fun rankedCity(
    id: String,
    name: String = "Москва",
    difficulty: Int = 1,
    rank: Double = 0.5,
    aliases: List<String> = emptyList(),
): AICandidate = AICandidate(
    City(id, mapOf(GameLanguage.Russian to CityNames(name, aliases))),
    CityGameplayData(id, GameLanguage.Russian, difficulty, rank),
).copy(lastLetter = (GameLanguageProfiles.russian.letterRules.lastSymbol(name) as? CitySymbolResult.Found)?.letter)

/** Names are an independent fixture now that AI candidates intentionally carry no City. */
internal fun AICandidate.testCity(aliases: List<String> = emptyList()): City =
    City(cityId, mapOf(data.language to CityNames(canonicalName, aliases)))
