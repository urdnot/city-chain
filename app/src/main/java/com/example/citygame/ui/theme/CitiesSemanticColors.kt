package com.example.citygame.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.citygame.data.settings.AppThemeMode

@Immutable
internal data class CitiesSemanticColors(val scoreGain: Color, val hintPenalty: Color)

internal fun citiesSemanticColors(mode: AppThemeMode) = CitiesSemanticColors(
    scoreGain = Color(0xFFFFD54F),
    hintPenalty = if (mode == AppThemeMode.Dark) Color(0xFFFF8A80) else CitiesRed,
)

internal val LocalCitiesSemanticColors = staticCompositionLocalOf { citiesSemanticColors(AppThemeMode.Light) }
