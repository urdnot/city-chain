package com.cosmicpickle.citychain.ui.theme

import androidx.compose.runtime.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.ui.menu.MenuDesignTheme

val LocalAppTheme = staticCompositionLocalOf { AppThemeMode.Default }
val LocalThemeToggle = staticCompositionLocalOf<() -> Unit> { {} }

/** One explicit choice for every screen, including separately hosted Dialog windows. */
@Composable
fun CityGameTheme(
    mode: AppThemeMode = AppThemeMode.Default,
    onToggleTheme: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalAppTheme provides mode, LocalThemeToggle provides onToggleTheme) {
        MenuDesignTheme {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content() }
        }
    }
}
