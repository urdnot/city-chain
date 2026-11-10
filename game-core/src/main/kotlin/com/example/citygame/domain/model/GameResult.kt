package com.example.citygame.domain.model

enum class AiDefeatReason { AiNoMoves, AiVoluntarySurrender, AiLevelExhausted }
enum class HumanDefeatReason { HumanSurrendered }

sealed class GameResult(val winner: Player?) {
    data class HumanWon(val reason: AiDefeatReason) : GameResult(Player.Human)
    data class AppWon(val reason: HumanDefeatReason = HumanDefeatReason.HumanSurrendered) : GameResult(Player.App)
    data object Abandoned : GameResult(null)
}
