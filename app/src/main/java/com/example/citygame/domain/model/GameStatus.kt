package com.example.citygame.domain.model

sealed class GameStatus {
    data object HumanTurn : GameStatus()
    data object AppTurn : GameStatus()
    data class Finished(val result: GameResult) : GameStatus()
}
