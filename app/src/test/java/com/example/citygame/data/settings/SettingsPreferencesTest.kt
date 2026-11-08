package com.example.citygame.data.settings

import androidx.datastore.preferences.core.*
import com.example.citygame.domain.model.Difficulty
import com.example.citygame.domain.model.GameLanguage
import org.junit.Assert.*
import org.junit.Test

class SettingsPreferencesTest {
    @Test fun defaultsAndEachMissingField() {
        assertEquals(LastGameSettings(), SettingsPreferences.decode(emptyPreferences()))
        assertEquals(LastGameSettings(Difficulty.Hard), SettingsPreferences.decode(
            preferencesOf(SettingsPreferences.difficulty to "hard")))
        assertEquals(LastGameSettings(), SettingsPreferences.decode(
            preferencesOf(SettingsPreferences.language to "ru")))
    }

    @Test fun explicitStableCodesForEveryModeAndLanguage() {
        val expected = listOf("easy", "medium", "hard", "expert")
        Difficulty.entries.zip(expected).forEach { (difficulty, code) ->
            assertEquals(code, SettingsPreferences.code(difficulty))
            assertEquals(LastGameSettings(difficulty), SettingsPreferences.decode(preferencesOf(
                SettingsPreferences.difficulty to code, SettingsPreferences.language to "ru")))
        }
        assertEquals("ru", SettingsPreferences.code(GameLanguage.Russian))
    }

    @Test fun unknownCodesAndWrongTypesFallbackPerFieldWithoutMutation() {
        for (code in listOf("", "EASY", "impossible")) {
            val preferences = preferencesOf(SettingsPreferences.difficulty to code, SettingsPreferences.language to "ru")
            assertEquals(LastGameSettings(), SettingsPreferences.decode(preferences))
            assertEquals(code, preferences[SettingsPreferences.difficulty])
        }
        for (preferences in listOf(
            preferencesOf(SettingsPreferences.difficulty to "expert", SettingsPreferences.language to "en"),
            preferencesOf(SettingsPreferences.difficulty to "expert", intPreferencesKey("language") to 5),
        )) assertEquals(LastGameSettings(Difficulty.Expert), SettingsPreferences.decode(preferences))
        val extra = stringPreferencesKey("future")
        val preferences = preferencesOf(intPreferencesKey("difficulty") to 3, extra to "keep")
        val before = preferences.asMap().toMap()
        assertEquals(LastGameSettings(), SettingsPreferences.decode(preferences))
        assertEquals(before, preferences.asMap())
    }
}
