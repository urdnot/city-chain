package com.example.citygame.data.settings

import com.example.citygame.domain.model.Difficulty
import com.example.citygame.domain.model.GameLanguage
import kotlinx.coroutines.flow.Flow

/** Preferences for the next game, never a saved game session. */
data class LastGameSettings(
    val difficulty: Difficulty = Difficulty.Easy,
    val language: GameLanguage = GameLanguage.English,
)

interface LastGameSettingsRepository {
    val settings: Flow<LastGameSettings>
    suspend fun read(): LastGameSettings
    suspend fun setDifficulty(difficulty: Difficulty)
    suspend fun setLanguage(language: GameLanguage)
}
