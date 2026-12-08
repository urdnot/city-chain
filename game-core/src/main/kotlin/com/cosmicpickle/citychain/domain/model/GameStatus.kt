package com.cosmicpickle.citychain.domain.model

sealed class GameStatus(val nextPlayer: Player?) {
    data object AppTurn : GameStatus(Player.App)
    data object HumanTurn : GameStatus(Player.Human)
    data object AwaitingChoice : GameStatus(null)
    data object AwaitingFinishOrContinue : GameStatus(null)
    data class Finished(val result: GameResult) : GameStatus(null)
}
