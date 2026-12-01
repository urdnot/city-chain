package com.example.citygame.data.settings

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import com.example.citygame.domain.model.Difficulty
import com.example.citygame.domain.model.GameLanguage

internal object SettingsPreferences {
    val themeMode = stringPreferencesKey("theme_mode")

    fun decodeTheme(preferences: Preferences): AppThemeMode =
        AppThemeMode.entries.firstOrNull { it.code == preferences.asMap()[themeMode] as? String } ?: AppThemeMode.Light

    val difficulty = stringPreferencesKey("difficulty")
    val language = stringPreferencesKey("language")
    val imeHeight = intPreferencesKey("imeAvailableHeightPx_v2")
    val baseHeight = intPreferencesKey("baseAvailableHeightPx_v2")
    val portraitScale = floatPreferencesKey("portraitGameScale_v2")

    private val width = intPreferencesKey("portraitClosedWidthPx_v2")
    private val height = intPreferencesKey("portraitClosedHeightPx_v2")
    private val density = intPreferencesKey("portraitDensityDpi_v2")

    fun decodeWindow(preferences: Preferences): PortraitWindow? {
        val values = preferences.asMap()
        fun positive(key: Preferences.Key<Int>) = (values[key] as? Int)?.takeIf { it > 0 }
        return PortraitWindow(positive(width) ?: return null, positive(height) ?: return null,
            positive(density) ?: return null)
    }

    fun writeWindow(prefs: MutablePreferences, window: PortraitWindow?) {
        if (window == null) {
            prefs.remove(width)
            prefs.remove(height)
            prefs.remove(density)
        } else {
            prefs[width] = window.widthPx
            prefs[height] = window.heightPx
            prefs[density] = window.densityDpi
        }
    }

    fun decodeScale(preferences: Preferences) =
        (preferences.asMap()[portraitScale] as? Float)?.takeIf { it.isFinite() && it >= 1f }

    fun decodeIme(preferences: Preferences): ImeLayoutCache {
        val values = preferences.asMap()
        fun height(key: Preferences.Key<Int>) = (values[key] as? Int)?.takeIf { it > 0 }
        return ImeLayoutCache(height(imeHeight), height(baseHeight))
    }

    fun decode(preferences: Preferences, availableLanguages: List<GameLanguage> =
        com.example.citygame.domain.language.GameLanguageProfiles.production.languages): LastGameSettings {
        // Read raw values safely: a known key may have been stored with a different type.
        val values = preferences.asMap()
        return LastGameSettings(
            difficulty = when (values[difficulty] as? String) {
                "medium" -> Difficulty.Medium
                "hard" -> Difficulty.Hard
                "expert" -> Difficulty.Expert
                else -> Difficulty.Easy
            },
            language = GameLanguage.fromCode(values[language] as? String)
                ?.takeIf { it in availableLanguages } ?: if (GameLanguage.English in availableLanguages) GameLanguage.English else GameLanguage.Russian,
        )
    }

    fun code(value: Difficulty): String = when (value) {
        Difficulty.Easy -> "easy"
        Difficulty.Medium -> "medium"
        Difficulty.Hard -> "hard"
        Difficulty.Expert -> "expert"
    }

    fun code(value: GameLanguage): String = value.code
}
