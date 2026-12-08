package com.cosmicpickle.citychain.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.domain.model.GameLanguage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** The caller owns the DataStore lifetime; failures and cancellation deliberately propagate. */
class PreferencesLastGameSettingsRepository(private val store: DataStore<Preferences>,
    private val availableLanguages: List<GameLanguage> = com.cosmicpickle.citychain.domain.language.GameLanguageProfiles.production.languages) : LastGameSettingsRepository {
    override val settings = store.data.map { SettingsPreferences.decode(it, availableLanguages) }

    override suspend fun read(): LastGameSettings = settings.first()

    override suspend fun setDifficulty(difficulty: Difficulty) {
        store.edit { it[SettingsPreferences.difficulty] = SettingsPreferences.code(difficulty) }
    }

    override suspend fun setLanguage(language: GameLanguage) {
        require(language in availableLanguages) { "UnsupportedLanguage: ${language.code}" }
        store.edit { it[SettingsPreferences.language] = SettingsPreferences.code(language) }
    }
}
