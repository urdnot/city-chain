package com.example.citygame.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.citygame.data.settings.AppThemeMode

private val NotebookLetter = Color(0xFFAD4700)

@Immutable
internal data class CitiesSemanticColors(
    val scoreGain: Color,
    val hintPenalty: Color,
    val historyLetter: Color,
    val captionLetter: Color?,
)

internal fun citiesSemanticColors(mode: AppThemeMode) = CitiesSemanticColors(
    scoreGain = Color(0xFFFFD54F),
    hintPenalty = if (mode == AppThemeMode.Dark) Color(0xFFFF8A80) else CitiesRed,
    historyLetter = if (mode == AppThemeMode.Notebook) NotebookLetter else CitiesRed,
    captionLetter = if (mode == AppThemeMode.Notebook) NotebookLetter else null,
)

internal val LocalCitiesSemanticColors = staticCompositionLocalOf { citiesSemanticColors(AppThemeMode.Light) }
