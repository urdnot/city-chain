package com.cosmicpickle.citychain.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.cosmicpickle.citychain.data.settings.AppThemeMode

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

@Suppress("DEPRECATION")
@Composable
internal fun ThemeSystemBars(mode: AppThemeMode) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val window = (view.parent as? DialogWindowProvider)?.window ?: view.context.activity()?.window ?: return
    SideEffect {
        val light = mode != AppThemeMode.Dark
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = if (Build.VERSION.SDK_INT < 26) android.graphics.Color.BLACK else android.graphics.Color.TRANSPARENT
    }
}
