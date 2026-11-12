package com.example.citygame.ui.game

import com.example.citygame.domain.model.GameLanguage
import com.example.citygame.domain.model.Move

/** Resolve from the selected city's immutable snapshot, never by its played alias or another IO call. */
internal fun Move.toPlayedCity(): PlayedCity {
    val code = when (language) { GameLanguage.Russian -> "ru" }
    val country = city.countryNames[code]?.takeIf { it.isNotBlank() }
        ?: city.countryNames["en"]?.takeIf { it.isNotBlank() }
        ?: city.countryCode?.takeIf { it.isNotBlank() }
        ?: "—"
    return PlayedCity(playedName, letterRange, country)
}
