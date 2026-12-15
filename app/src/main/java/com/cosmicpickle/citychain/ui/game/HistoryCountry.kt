package com.cosmicpickle.citychain.ui.game

import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.domain.model.Move
import com.cosmicpickle.citychain.domain.model.GameSession
import com.cosmicpickle.citychain.domain.model.GameAction

internal fun GameSession.toHistoryEntries(): List<HistoryEntry> = buildList {
    val afterCities = actions.history.filter { it.action != GameAction.Skip }.groupBy { it.afterCities }
    history.moves.forEachIndexed { index, move ->
        add(move.toPlayedCity())
        afterCities[index + 1]?.forEach { add(PlayedHistoryAction(it)) }
    }
}

/** Resolve from the selected city's immutable snapshot, never by its played alias or another IO call. */
internal fun Move.toPlayedCity(): PlayedCity {
    val code = language.code
    val country = city.countryNames[code]?.takeIf { it.isNotBlank() }
        ?: city.countryNames["en"]?.takeIf { it.isNotBlank() }
        ?: city.countryCode?.takeIf { it.isNotBlank() }
        ?: "—"
    val status = when (city.featureCode) {
        "PPLC" -> CityStatus.Capital
        "PPLA" -> CityStatus.RegionalCenter
        else -> null
    }
    return PlayedCity(playedName, letterRange, country, status, city.population, city.id,
        independentAnswer = isIndependentAnswer)
}

internal fun compactPopulation(value: Long?): String? {
    if (value == null || value <= 0) return null
    val digits = value.toString()
    val truncated = digits.take(2).padEnd(digits.length, '0')
    val places = when {
        value >= 1_000_000 -> 6
        value >= 1_000 -> 3
        else -> return truncated
    }
    val fraction = truncated.takeLast(places).trimEnd('0')
    return truncated.dropLast(places) + (if (fraction.isEmpty()) "" else ".$fraction") +
        (if (places == 6) "M" else "K")
}
