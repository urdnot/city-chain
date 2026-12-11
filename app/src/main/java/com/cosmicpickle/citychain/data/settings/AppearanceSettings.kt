package com.cosmicpickle.citychain.data.settings

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppThemeMode(val code: String) {
    Light("light"), Dark("dark"), Notebook("notebook");
    companion object {
        val Default = Notebook
    }

    fun next() = when (this) {
        Light -> Dark
        Dark -> Notebook
        Notebook -> Light
    }
}

/** Appearance is independent of the next game's settings and command identities. */
interface AppearanceSettingsPort {
    /** null only while the initial disk read is pending. */
    val theme: StateFlow<AppThemeMode?>
    fun toggleTheme()
}

class MemoryAppearanceSettings(initial: AppThemeMode = AppThemeMode.Default) : AppearanceSettingsPort {
    private val value = MutableStateFlow<AppThemeMode?>(initial)
    override val theme = value.asStateFlow()
    override fun toggleTheme() { value.value = requireNotNull(value.value).next() }
}
