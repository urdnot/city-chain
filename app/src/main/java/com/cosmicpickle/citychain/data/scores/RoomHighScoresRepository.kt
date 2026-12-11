package com.cosmicpickle.citychain.data.scores

import androidx.room.withTransaction
import kotlinx.coroutines.flow.map

internal enum class SavePhase { AfterInsert, AfterPrune }

internal class RoomHighScoresRepository(
    private val database: HighScoresDatabase,
    starters: List<HighScore>,
    // Narrow transaction checkpoints for deterministic rollback/cancellation tests.
    private val checkpoint: suspend (SavePhase) -> Unit = {},
) : HighScoresRepository {
    private val dao = database.scores()
    private val general = TopTenPolicy(starters)
    private val personal = TopTenPolicy(emptyList())
    private fun policy(board: ScoreBoard) = when (board) {
        ScoreBoard.General -> general
        ScoreBoard.Personal -> personal
    }

    private fun observe(board: ScoreBoard) = dao.observeAll(board.key).map { rows ->
        policy(board).board(rows.map { it.asUserScore() })
    }

    override val topTen = observe(ScoreBoard.General)
    override val personalTopTen = observe(ScoreBoard.Personal)

    // One atomic DELETE covers both boards. General starters come from TopTenPolicy.
    suspend fun clearBoards() = dao.clearBoards()

    override suspend fun readTopTen(): List<HighScore> = general.board(dao.readAll().map { it.asUserScore() })

    override suspend fun qualifies(score: Long): Boolean {
        require(score >= 0) { "Score must be nonnegative" }
        return general.qualifies(dao.readAll().map { it.asUserScore() }, score)
    }

    override suspend fun save(playerName: String, score: Long): SaveScoreResult {
        return saveOnce(null, playerName, score)
    }

    suspend fun saveOnce(sessionId: String?, playerName: String, score: Long): SaveScoreResult {
        val name = HighScoreValidation.normalized(playerName)
        HighScoreValidation.validateNormalized(name, score)?.let { return SaveScoreResult.InvalidInput(it) }
        if (score == 0L) return SaveScoreResult.NotQualified
        return database.withTransaction {
            if (sessionId != null) {
                val receipt = dao.lastReceipt()
                if (receipt?.sessionId == sessionId) return@withTransaction if (receipt.saved)
                    SaveScoreResult.Saved else SaveScoreResult.NotQualified
            }
            var result: SaveScoreResult = SaveScoreResult.NotQualified
            for (board in ScoreBoard.entries) {
                val users = dao.readAll(board.key).map { it.asUserScore() }
                if (!policy(board).qualifies(users, score)) continue
                val id = dao.insert(UserScoreEntity(playerName = name, score = score, board = board.key))
                checkpoint(SavePhase.AfterInsert)
                val next = users + UserScore(id, HighScore(name, score))
                val keepIds = policy(board).ranked(next).mapNotNull { it.userId }
                dao.prune(keepIds, board.key)
                checkpoint(SavePhase.AfterPrune)
                result = SaveScoreResult.Saved
            }
            if (sessionId != null) dao.record(ScoreReceipt(sessionId = sessionId, saved = result == SaveScoreResult.Saved))
            result
        }
    }
}
