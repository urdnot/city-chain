package com.cosmicpickle.citychain.data.settings

import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.domain.model.GameLanguage
import kotlinx.coroutines.flow.Flow

/** Preferences for the next game, never a saved game session. */
data class LastGameSettings(
    val difficulty: Difficulty = Difficulty.Easy,
    val language: GameLanguage = GameLanguage.English,
)

internal interface HistoryLinkSettings {
    suspend fun skipsHistoryConfirmation(): Boolean
    suspend fun rememberHistoryConfirmation()
}

interface LastGameSettingsRepository {
    val settings: Flow<LastGameSettings>
    suspend fun read(): LastGameSettings
    suspend fun setDifficulty(difficulty: Difficulty)
    suspend fun setLanguage(language: GameLanguage)
}
