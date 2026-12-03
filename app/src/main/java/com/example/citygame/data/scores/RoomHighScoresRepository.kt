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
    private fun observe(board: ScoreBoard) = dao.observeAll(board.key).map { rows ->
        TopTenPolicy.board(rows.map { it.asUserScore() }, board.starters)
    }

    override val topTen = observe(ScoreBoard.General)
    override val personalTopTen = observe(ScoreBoard.Personal)

    override suspend fun readTopTen(): List<HighScore> = TopTenPolicy.board(dao.readAll().map { it.asUserScore() })

    override suspend fun qualifies(score: Long): Boolean {
        require(score >= 0) { "Score must be nonnegative" }
        return TopTenPolicy.qualifies(dao.readAll().map { it.asUserScore() }, score)
    }

    override suspend fun save(playerName: String, score: Long): SaveScoreResult {
        val name = HighScoreValidation.normalized(playerName)
        HighScoreValidation.validateNormalized(name, score)?.let { return SaveScoreResult.InvalidInput(it) }
        if (score == 0L) return SaveScoreResult.NotQualified
        return database.withTransaction {
            var result: SaveScoreResult = SaveScoreResult.NotQualified
            for (board in ScoreBoard.entries) {
                val users = dao.readAll(board.key).map { it.asUserScore() }
                if (!TopTenPolicy.qualifies(users, score, board.starters)) continue
                val id = dao.insert(UserScoreEntity(playerName = name, score = score, board = board.key))
                checkpoint(SavePhase.AfterInsert)
                val next = users + UserScore(id, HighScore(name, score))
                val keepIds = TopTenPolicy.ranked(next, board.starters).mapNotNull { it.userId }
                dao.prune(keepIds, board.key)
                checkpoint(SavePhase.AfterPrune)
                result = SaveScoreResult.Saved
            }
            result
        }
    }
}
