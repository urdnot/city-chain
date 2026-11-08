package com.example.citygame.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.example.citygame.domain.model.Difficulty
import com.example.citygame.domain.model.GameLanguage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** The caller owns the DataStore lifetime; failures and cancellation deliberately propagate. */
class PreferencesLastGameSettingsRepository(private val store: DataStore<Preferences>) : LastGameSettingsRepository {
    override val settings = store.data.map(SettingsPreferences::decode)

    override suspend fun read(): LastGameSettings = settings.first()

    override suspend fun setDifficulty(difficulty: Difficulty) {
        store.edit { it[SettingsPreferences.difficulty] = SettingsPreferences.code(difficulty) }
    }

    override suspend fun setLanguage(language: GameLanguage) {
        store.edit { it[SettingsPreferences.language] = SettingsPreferences.code(language) }
    }
}
