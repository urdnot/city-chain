package com.cosmicpickle.citychain.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.cosmicpickle.citychain.data.settings.AppThemeMode

private val NotebookLetter = Color(0xFFAD4700)

@Immutable
internal data class CountryPalette(val neutral: Color, val low: Color, val high: Color, val border: Color)

@Immutable
internal data class CitiesSemanticColors(
    val scoreGain: Color,
    val scoreDouble: Color,
    val hintPenalty: Color,
    val historyLetter: Color,
    val historyLink: Color,
    val playerMoveMarker: Color,
    val captionLetter: Color?,
    val countries: CountryPalette,
)

internal fun citiesSemanticColors(mode: AppThemeMode) = CitiesSemanticColors(
    scoreGain = Color(0xFFFFD54F),
    scoreDouble = Color(0xFFED5A00),
    hintPenalty = if (mode == AppThemeMode.Dark) Color(0xFFFF8A80) else CitiesRed,
    historyLetter = if (mode == AppThemeMode.Notebook) NotebookLetter else CitiesRed,
    historyLink = when (mode) {
        AppThemeMode.Light -> Color(0xFF757575)
        AppThemeMode.Dark -> Color(0xFFA0A0A0)
        AppThemeMode.Notebook -> Color(0xFF727272)
    },
    playerMoveMarker = when (mode) {
        AppThemeMode.Light -> Color(0xFFC68F91)
        AppThemeMode.Dark -> Color(0xFF985C61)
        AppThemeMode.Notebook -> Color(0xFFC89497)
    },
    captionLetter = if (mode == AppThemeMode.Notebook) NotebookLetter else null,
    countries = when (mode) {
        AppThemeMode.Light -> CountryPalette(Color(0xFFE1E4E7), Color(0xFFB1D9FF), Color(0xFF08459B), Color(0xFF384657))
        AppThemeMode.Dark -> CountryPalette(Color(0xFF393C41), Color(0xFF205D81), Color(0xFF8EE5FF), Color(0xFFB3BBC5))
        AppThemeMode.Notebook -> CountryPalette(Color(0xFFE1E3E4), Color(0xFFFFDB94), NotebookLetter, Color(0xFF364E65))
    },
)

internal val LocalCitiesSemanticColors = staticCompositionLocalOf { citiesSemanticColors(AppThemeMode.Default) }
