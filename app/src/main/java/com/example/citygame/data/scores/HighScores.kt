package com.example.citygame.data.scores

import kotlinx.coroutines.flow.Flow

data class HighScore(val playerName: String, val score: Long)

enum class ScoreInputIssue { EmptyName, NameTooLong, NonLatinName, NegativeScore }

object HighScoreValidation {
    fun validate(playerName: String, score: Long): ScoreInputIssue? {
        if (playerName.isEmpty()) return ScoreInputIssue.EmptyName
        if (playerName.codePointCount(0, playerName.length) > 12) return ScoreInputIssue.NameTooLong
        var offset = 0
        while (offset < playerName.length) {
            val codePoint = playerName.codePointAt(offset)
            if (!Character.isLetter(codePoint) || Character.UnicodeScript.of(codePoint) != Character.UnicodeScript.LATIN) {
                return ScoreInputIssue.NonLatinName
            }
            offset += Character.charCount(codePoint)
        }
        return if (score < 0) ScoreInputIssue.NegativeScore else null
    }
}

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
