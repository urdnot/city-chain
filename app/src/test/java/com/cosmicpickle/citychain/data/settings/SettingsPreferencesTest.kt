package com.cosmicpickle.citychain.data.settings

import androidx.datastore.preferences.core.*
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.domain.model.GameLanguage
import org.junit.Assert.*
import org.junit.Test

class SettingsPreferencesTest {
    @Test fun languageAvailabilityIsExplicitAndDoesNotRewriteStorage() {
        for (language in GameLanguage.entries) {
            assertEquals(language.code, SettingsPreferences.code(language))
            val prefs = preferencesOf(SettingsPreferences.language to language.code,
                SettingsPreferences.difficulty to "hard", SettingsPreferences.imeHeight to 500,
                SettingsPreferences.baseHeight to 1000)
            val before = prefs.asMap().toMap()
            assertEquals(if (language in com.cosmicpickle.citychain.domain.language.GameLanguageProfiles.production.languages) language else GameLanguage.English,
                SettingsPreferences.decode(prefs).language)
            assertEquals(language, SettingsPreferences.decode(prefs, GameLanguage.entries).language)
            assertEquals(Difficulty.Hard, SettingsPreferences.decode(prefs).difficulty)
            assertEquals(ImeLayoutCache(500, 1000), SettingsPreferences.decodeIme(prefs))
            assertEquals(before, prefs.asMap())
        }
        assertEquals(GameLanguage.English, SettingsPreferences.decode(
            preferencesOf(SettingsPreferences.language to "unknown"), GameLanguage.entries).language)
    }
    @Test fun defaultsAndEachMissingField() {
        assertEquals(LastGameSettings(Difficulty.Easy, GameLanguage.English), SettingsPreferences.decode(emptyPreferences()))
        assertEquals(LastGameSettings(Difficulty.Hard), SettingsPreferences.decode(
            preferencesOf(SettingsPreferences.difficulty to "hard")))
        assertEquals(LastGameSettings(Difficulty.Easy, GameLanguage.Russian), SettingsPreferences.decode(
            preferencesOf(SettingsPreferences.language to "ru")))
    }

    @Test fun explicitStableCodesForEveryModeAndLanguage() {
        val expected = listOf("easy", "medium", "hard")
        assertEquals(expected.size, Difficulty.entries.size)
        Difficulty.entries.zip(expected).forEach { (difficulty, code) ->
            assertEquals(code, SettingsPreferences.code(difficulty))
            assertEquals(LastGameSettings(difficulty, GameLanguage.Russian), SettingsPreferences.decode(preferencesOf(
                SettingsPreferences.difficulty to code, SettingsPreferences.language to "ru")))
        }
        assertEquals("ru", SettingsPreferences.code(GameLanguage.Russian))
    }

    @Test fun formerMaximumRestoresHardAndPreservesLanguage() {
        val settings = SettingsPreferences.decode(preferencesOf(
            SettingsPreferences.difficulty to "expert", SettingsPreferences.language to "uk"))
        assertEquals(LastGameSettings(Difficulty.Hard, GameLanguage.Ukrainian), settings)
        assertEquals("hard", SettingsPreferences.code(settings.difficulty))
    }

    @Test fun unknownCodesAndWrongTypesFallbackPerFieldWithoutMutation() {
        for (code in listOf("", "EASY", "impossible")) {
            val preferences = preferencesOf(SettingsPreferences.difficulty to code, SettingsPreferences.language to "ru")
            assertEquals(LastGameSettings(Difficulty.Easy, GameLanguage.Russian), SettingsPreferences.decode(preferences))
            assertEquals(code, preferences[SettingsPreferences.difficulty])
        }
        for (preferences in listOf(
            preferencesOf(SettingsPreferences.difficulty to "expert", SettingsPreferences.language to "es"),
            preferencesOf(SettingsPreferences.difficulty to "expert", intPreferencesKey("language") to 5),
        )) assertEquals(LastGameSettings(Difficulty.Hard), SettingsPreferences.decode(preferences))
        val extra = stringPreferencesKey("future")
        val preferences = preferencesOf(intPreferencesKey("difficulty") to 3, extra to "keep")
        val before = preferences.asMap().toMap()
        assertEquals(LastGameSettings(), SettingsPreferences.decode(preferences))
        assertEquals(before, preferences.asMap())
    }
}
