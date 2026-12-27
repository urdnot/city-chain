package com.cosmicpickle.citychain.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

import com.cosmicpickle.citychain.data.settings.AppThemeMode

internal val CitiesRed = Color(0xFFB3261E)

internal fun survivalRed(mode: AppThemeMode): Color =
    if (mode == AppThemeMode.Dark) Color(0xFFFF7774) else Color(0xFFB3261E)

internal fun ColorScheme.scoreTrackColor(mode: AppThemeMode): Color =
    when (mode) {
        AppThemeMode.Light -> Color(0xFFCECECE)
        AppThemeMode.Dark -> Color(0xFF484747)
        AppThemeMode.Notebook -> outlineVariant
    }

internal fun hintBulbFill(mode: AppThemeMode): Color = when (mode) {
    AppThemeMode.Light -> Color(0xFFFFD54F)
    AppThemeMode.Dark -> Color(0xFFFFE082)
    AppThemeMode.Notebook -> Color(0xFFFFDA66)
}

internal fun citiesColors(mode: AppThemeMode): ColorScheme {
    if (mode == AppThemeMode.Notebook) return neutralColors(Color.White, Color.Black, Color(0xFF626262)).copy(
        background = Color(0xFFF8FBFF), surface = Color(0xFFF8FBFF), surfaceVariant = Color(0xFFF8FBFF),
        primary = Color(0xFF173E68), onPrimary = Color.White,
        onBackground = Color(0xFF173E68), onSurface = Color(0xFF173E68),
        onSurfaceVariant = Color(0xFF53677D), outline = Color(0xFF416F9D), outlineVariant = Color(0xFFBEDAF4),
    )
    return if (mode == AppThemeMode.Dark)
        neutralColors(Color(0xFF262626), Color(0xFFE2DFDA), Color(0xFFB1ADA7))
    else
        neutralColors(Color(0xFFECECEC), Color(0xFF434343), Color(0xFF646464))
}

private fun neutralColors(paper: Color, ink: Color, muted: Color): ColorScheme {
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
        AppThemeMode.Light, AppThemeMode.Dark -> scoreTrackColor(mode)
        AppThemeMode.Notebook -> onSurface
    }
    return listOf(edge, center, edge)
}
