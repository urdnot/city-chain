package com.example.citygame.domain.model

/** Immutable snapshots of trusted accepted data, not a move validator or game engine. */
class GameSession private constructor(
    val sessionId: String,
    val config: SessionConfig,
    val history: CitiesHistory,
    val status: GameStatus,
) {
    val humanScore: Long get() = history.humanScore
    val usedCityIds: Set<String> get() = history.usedCityIds
    val requiredFirstLetter: Char? get() = history.moves.lastOrNull()?.gameLetter
    val nextPlayer: Player? get() = status.nextPlayer
    val result: GameResult? get() = (status as? GameStatus.Finished)?.result

    init {
        requireSessionId(sessionId)
        require(history.language == config.language) { "history must use session language" }
    }

    /** Keeps the accepted prefix; supplied letters and points are not computed here. */
    fun withAcceptedHistory(moves: List<Move>, result: GameResult? = null): GameSession {
        require(status !is GameStatus.Finished) { "finished session cannot continue" }
        val nextHistory = CitiesHistory.of(config.language, moves)
        require(nextHistory.moves.size >= history.moves.size &&
            nextHistory.moves.take(history.moves.size) == history.moves) {
            "accepted history prefix must not be changed or removed"
        }
        val activeStatus = activeStatus(nextHistory)
        when (result) {
            is GameResult.HumanWon -> require(nextHistory.moves.isNotEmpty() && activeStatus == GameStatus.AppTurn) {
                "app defeat requires an app turn after a human move"
            }
            is GameResult.AppWon -> require(activeStatus == GameStatus.HumanTurn) {
                "human surrender requires a human turn"
            }
            GameResult.Abandoned, null -> Unit
        }
        return GameSession(sessionId, config, nextHistory, result?.let(GameStatus::Finished) ?: activeStatus)
    }

    companion object {
        fun newGame(sessionId: String, config: SessionConfig): GameSession =
            GameSession(sessionId, config, CitiesHistory.of(config.language, emptyList()), GameStatus.AppTurn)

        private fun activeStatus(history: CitiesHistory): GameStatus =
            if (history.moves.size % 2 == 0) GameStatus.AppTurn else GameStatus.HumanTurn
    }
}
