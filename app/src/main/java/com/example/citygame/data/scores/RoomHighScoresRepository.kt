package com.example.citygame.data.scores

import androidx.room.withTransaction
import kotlinx.coroutines.flow.map

internal enum class SavePhase { AfterInsert, AfterPrune }

internal class RoomHighScoresRepository(
    private val database: HighScoresDatabase,
    // Narrow transaction checkpoints for deterministic rollback/cancellation tests.
    private val checkpoint: suspend (SavePhase) -> Unit = {},
) : HighScoresRepository {
    private val dao = database.scores()
    override val topTen = dao.observeAll().map { rows -> TopTenPolicy.board(rows.map { it.asUserScore() }) }

    override suspend fun readTopTen(): List<HighScore> = TopTenPolicy.board(dao.readAll().map { it.asUserScore() })

    override suspend fun qualifies(score: Long): Boolean {
        require(score >= 0) { "Score must be nonnegative" }
        return TopTenPolicy.qualifies(dao.readAll().map { it.asUserScore() }, score)
    }

    override suspend fun save(playerName: String, score: Long): SaveScoreResult {
        val name = HighScoreValidation.normalized(playerName)
        HighScoreValidation.validateNormalized(name, score)?.let { return SaveScoreResult.InvalidInput(it) }
        return database.withTransaction {
            val users = dao.readAll().map { it.asUserScore() }
            if (!TopTenPolicy.qualifies(users, score)) {
                SaveScoreResult.NotQualified
            } else {
                val id = dao.insert(UserScoreEntity(playerName = name, score = score))
                checkpoint(SavePhase.AfterInsert)
                val keepIds = TopTenPolicy.ranked(users + UserScore(id, HighScore(name, score)))
                    .mapNotNull { it.userId }
                dao.prune(keepIds)
                checkpoint(SavePhase.AfterPrune)
                SaveScoreResult.Saved
            }
        }
    }
}
