package com.example.citygame.domain.model

data class GameState(
    val difficulty: Difficulty,
    val status: GameStatus,
    val requiredFirstLetter: Char?,
    val moveHistory: List<Move>,
    val usedCityIds: Set<String>
) {
    companion object {
        fun newGame(difficulty: Difficulty): GameState =
            GameState(
                difficulty = difficulty,
                status = GameStatus.HumanTurn,
                requiredFirstLetter = null,
                moveHistory = emptyList(),
                usedCityIds = emptySet()
            )
    }
}
