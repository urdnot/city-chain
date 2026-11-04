package com.example.citygame.domain.model

sealed class GameResult {
    data object HumanWon : GameResult()
    data object AppWon : GameResult()
    data object Draw : GameResult()
    data class AppSurrendered(val reason: String) : GameResult()
}
