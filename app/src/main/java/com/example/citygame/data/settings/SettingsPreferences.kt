package com.example.citygame.data.settings

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.citygame.domain.model.Difficulty
import com.example.citygame.domain.model.GameLanguage

internal object SettingsPreferences {
    val difficulty = stringPreferencesKey("difficulty")
    val language = stringPreferencesKey("language")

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
