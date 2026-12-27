package com.cosmicpickle.citychain.domain.model

/** Stable external codes. A known code does not imply installed rules or translations. */
enum class GameLanguage(val code: String) {
    Russian("ru"), Ukrainian("uk"), English("en"), Spanish("es");

    companion object {
        fun fromCode(code: String?): GameLanguage? = entries.firstOrNull { it.code == code }
    }
}

data class SessionConfig(
    val language: GameLanguage,
    val difficulty: Difficulty,
    val rulesVersion: String,
    val catalogVersion: String,
    val scoringVersion: Int = 1,
    val hintCostPoints: Int = 0,
    val battle: Boolean = false,
) {
    val timed: Boolean get() = difficulty == Difficulty.Medium || battle
    init {
        require(rulesVersion.isNotBlank()) { "rulesVersion must not be blank" }
        require(catalogVersion.isNotBlank()) { "catalogVersion must not be blank" }
        require(hintCostPoints >= 0)
        require(scoringVersion > 0) { "scoringVersion must be positive" }
        require(!battle || difficulty == Difficulty.Hard)
    }
}

internal fun requireSessionId(sessionId: String) {
    require(sessionId.isNotBlank()) { "sessionId must not be blank" }
}
