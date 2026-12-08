package com.cosmicpickle.citychain.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.cosmicpickle.citychain.data.settings.AppThemeMode

internal val CitiesRed = Color(0xFFB3261E)

internal fun ColorScheme.scoreTrackColor(mode: AppThemeMode): Color =
    if (mode == AppThemeMode.Notebook) outlineVariant
    else onSurface.copy(alpha = .18f).compositeOver(background)

internal fun hintBulbFill(mode: AppThemeMode): Color = when (mode) {
    AppThemeMode.Light -> Color(0xFFFFD54F)
    AppThemeMode.Dark -> Color(0xFFFFE082)
    AppThemeMode.Notebook -> Color(0xFFFFDA66)
}

internal fun citiesColors(mode: AppThemeMode): ColorScheme {
    if (mode == AppThemeMode.Notebook) return citiesColors(AppThemeMode.Light).copy(
        background = Color(0xFFF8FBFF), surface = Color(0xFFF8FBFF), surfaceVariant = Color(0xFFF8FBFF),
        primary = Color(0xFF173E68), onPrimary = Color.White,
        onBackground = Color(0xFF173E68), onSurface = Color(0xFF173E68),
        onSurfaceVariant = Color(0xFF53677D), outline = Color(0xFF416F9D), outlineVariant = Color(0xFFBEDAF4),
    )
    val dark = mode == AppThemeMode.Dark
    val paper = if (dark) Color.Black else Color.White
    val ink = if (dark) Color.White else Color.Black
    val muted = if (dark) Color(0xFF9D9D9D) else Color(0xFF626262)
    return lightColorScheme(
        primary = ink, onPrimary = paper, primaryContainer = paper, onPrimaryContainer = ink,
        inversePrimary = paper, secondary = ink, onSecondary = paper,
        secondaryContainer = paper, onSecondaryContainer = ink,
        tertiary = ink, onTertiary = paper, tertiaryContainer = paper, onTertiaryContainer = ink,
        background = paper, onBackground = ink, surface = paper, onSurface = ink,
        surfaceVariant = paper, onSurfaceVariant = muted, surfaceTint = Color.Transparent,
        inverseSurface = ink, inverseOnSurface = paper,
        error = CitiesRed, onError = Color.White, errorContainer = CitiesRed, onErrorContainer = Color.White,
        outline = ink, outlineVariant = muted, scrim = Color.Black,
        surfaceBright = paper, surfaceDim = paper, surfaceContainer = paper,
        surfaceContainerHigh = paper, surfaceContainerHighest = paper,
        surfaceContainerLow = paper, surfaceContainerLowest = paper,
    )
}

internal fun ColorScheme.citiesDivider(mode: AppThemeMode): List<Color> {
    val edge = if (mode == AppThemeMode.Notebook) Color(0xFF86B9E6) else surface
    val center = when (mode) {
        AppThemeMode.Light -> Color(0xFFD0D0D0)
        AppThemeMode.Dark -> Color(0xFF2F2F2F)
        AppThemeMode.Notebook -> onSurface
    }
    return listOf(edge, center, edge)
}
