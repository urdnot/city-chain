package com.cosmicpickle.citychain.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cosmicpickle.citychain.data.settings.AppThemeMode

@Immutable
internal data class NotebookBackground(
    val gridStep: Dp = 16.dp,
    val gridWidth: Dp = .5.dp,
    val gridColor: Color = Color(0xFFBEDAF4),
    val marginInset: Dp = 16.dp,
    val marginWidth: Dp = 1.dp,
    val marginColor: Color = Color(0xFFD86A78).copy(alpha = .65f),
    val paperTileSize: Dp = 64.dp,
)

@Immutable
internal data class CitiesAppearance(
    val actionShape: Shape = RectangleShape,
    val selectorShape: Shape = RectangleShape,
    val inputShape: Shape = RectangleShape,
    val dialogShape: Shape = RectangleShape,
    val controlContainer: Color = Color.Transparent,
    val notebook: NotebookBackground? = null,
)

internal fun citiesAppearance(mode: AppThemeMode): CitiesAppearance = if (mode == AppThemeMode.Notebook) {
    val shape = RoundedCornerShape(3.dp)
    CitiesAppearance(shape, shape, shape, shape, Color(0xFFF8FBFF), NotebookBackground())
} else CitiesAppearance()

internal val LocalCitiesAppearance = staticCompositionLocalOf { CitiesAppearance() }
