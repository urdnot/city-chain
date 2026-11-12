package com.example.citygame.data.settings

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import com.example.citygame.domain.model.Difficulty
import com.example.citygame.domain.model.GameLanguage

internal object SettingsPreferences {
    val difficulty = stringPreferencesKey("difficulty")
    val language = stringPreferencesKey("language")
    val imeHeight = intPreferencesKey("imeAvailableHeightPx")
    val baseHeight = intPreferencesKey("baseAvailableHeightPx")

    fun decodeIme(preferences: Preferences): ImeLayoutCache {
        val values = preferences.asMap()
        fun height(key: Preferences.Key<Int>) = (values[key] as? Int)?.takeIf { it > 0 }
        return ImeLayoutCache(height(imeHeight), height(baseHeight))
    }

    fun decode(preferences: Preferences): LastGameSettings {
        // Read raw values safely: a known key may have been stored with a different type.
        val values = preferences.asMap()
        return LastGameSettings(
            difficulty = when (values[difficulty] as? String) {
                "medium" -> Difficulty.Medium
                "hard" -> Difficulty.Hard
                "expert" -> Difficulty.Expert
                else -> Difficulty.Easy
            },
            language = when (values[language] as? String) {
                "ru" -> GameLanguage.Russian
                else -> GameLanguage.Russian
            },
        )
    }

    fun code(value: Difficulty): String = when (value) {
        Difficulty.Easy -> "easy"
        Difficulty.Medium -> "medium"
        Difficulty.Hard -> "hard"
        Difficulty.Expert -> "expert"
    }

    fun code(value: GameLanguage): String = when (value) {
        GameLanguage.Russian -> "ru"
    }
}
