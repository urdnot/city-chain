package com.cosmicpickle.citychain.domain.model

enum class HumanVictoryReason { AiNoMoves, ScoreTargetReached, OpponentHealthDepleted, BattleScoreTargetReached }
enum class HumanDefeatReason { HumanSurrendered, LivesExhausted }

sealed class GameResult(val winner: Player?) {
    data class HumanWon(val reason: HumanVictoryReason) : GameResult(Player.Human)
    data class AppWon(val reason: HumanDefeatReason = HumanDefeatReason.HumanSurrendered) : GameResult(Player.App)
    data object Abandoned : GameResult(null)
}
