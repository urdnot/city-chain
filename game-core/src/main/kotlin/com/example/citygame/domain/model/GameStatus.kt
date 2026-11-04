package com.example.citygame.domain.model

sealed class GameStatus(val nextPlayer: Player?) {
    data object AppTurn : GameStatus(Player.App)
    data object HumanTurn : GameStatus(Player.Human)
    data class Finished(val result: GameResult) : GameStatus(null)
}
