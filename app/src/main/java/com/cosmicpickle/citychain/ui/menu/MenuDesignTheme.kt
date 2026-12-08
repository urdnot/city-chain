package com.cosmicpickle.citychain.ui.menu

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.CompositionLocalProvider
import com.cosmicpickle.citychain.ui.theme.LocalAppTheme
import com.cosmicpickle.citychain.ui.theme.citiesColors
import com.cosmicpickle.citychain.ui.theme.ThemeSystemBars
import com.cosmicpickle.citychain.ui.localization.LocalGamePresentation
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal object MenuDimensions {
    val horizontalPadding = 28.dp
    val actionHeight = 56.dp
    val selectorHeight = 62.dp
    val gap = 14.dp
    val scoresGap = 32.dp
}

private fun menuTypography(RussoOne: FontFamily) = Typography(
    headlineSmall = TextStyle(fontFamily = RussoOne, fontSize = 24.sp, lineHeight = 30.sp),
    titleLarge = TextStyle(fontFamily = RussoOne, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = RussoOne, fontSize = 20.sp, lineHeight = 26.sp),
    labelMedium = TextStyle(fontFamily = RussoOne, fontSize = 12.sp, lineHeight = 16.sp),
    bodyMedium = TextStyle(fontFamily = RussoOne, fontSize = 14.sp, lineHeight = 20.sp),
)

/** Compatible presentation wrapper; inherits the application's explicit appearance. */
@Composable
internal fun MenuDesignTheme(content: @Composable () -> Unit) {
    val family = LocalGamePresentation.current.fontFamily
    val typography = remember(family) { menuTypography(family) }
    val mode = LocalAppTheme.current
    val colors = remember(mode) { citiesColors(mode) }
    ThemeSystemBars(mode)
    CompositionLocalProvider(LocalContentColor provides colors.onSurface,
        com.cosmicpickle.citychain.ui.theme.LocalCitiesAppearance provides remember(mode) {
            com.cosmicpickle.citychain.ui.theme.citiesAppearance(mode)
        },
        com.cosmicpickle.citychain.ui.theme.LocalCitiesSemanticColors provides
            com.cosmicpickle.citychain.ui.theme.citiesSemanticColors(mode),
        LocalTextSelectionColors provides TextSelectionColors(colors.onSurface, colors.onSurface.copy(alpha = .25f))) {
        MaterialTheme(colorScheme = colors, typography = typography, content = content)
    }
}
