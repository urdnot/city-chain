package com.example.citygame.data.scores

import kotlinx.coroutines.flow.Flow

data class HighScore(val playerName: String, val score: Long)

sealed interface SaveScoreResult {
    data object Saved : SaveScoreResult
    data object NotQualified : SaveScoreResult
    data class InvalidInput(val issue: ScoreInputIssue) : SaveScoreResult
}

interface HighScoresRepository {
    val topTen: Flow<List<HighScore>>
    suspend fun readTopTen(): List<HighScore>
    /** A preview, not a reservation. A negative score is an invalid argument. */
    suspend fun qualifies(score: Long): Boolean
    suspend fun save(playerName: String, score: Long): SaveScoreResult
}
