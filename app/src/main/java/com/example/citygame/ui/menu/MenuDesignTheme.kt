package com.example.citygame.ui.menu

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.example.citygame.ui.localization.LocalGamePresentation
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.citygame.R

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

/** Scoped to the new menu; does not change the existing application theme. */
@Composable
internal fun MenuDesignTheme(content: @Composable () -> Unit) {
    val family = LocalGamePresentation.current.fontFamily
    val typography = remember(family) { menuTypography(family) }
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Color.Black, onPrimary = Color.White,
            background = Color.White, onBackground = Color.Black,
            surface = Color.White, onSurface = Color.Black,
            onSurfaceVariant = Color(0xFF626262), outline = Color.Black,
            error = Color(0xFFB3261E),
        ),
        typography = typography,
        content = content,
    )
}
