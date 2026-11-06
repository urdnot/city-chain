package com.example.citygame.domain.model

enum class GameLanguage { Russian }

data class SessionConfig(
    val language: GameLanguage,
    val difficulty: Difficulty,
    val rulesVersion: String,
    val catalogVersion: String,
    val scoringVersion: Int = 1,
) {
    init {
        require(rulesVersion.isNotBlank()) { "rulesVersion must not be blank" }
        require(catalogVersion.isNotBlank()) { "catalogVersion must not be blank" }
        require(scoringVersion > 0) { "scoringVersion must be positive" }
    }
}

internal fun requireSessionId(sessionId: String) {
    require(sessionId.isNotBlank()) { "sessionId must not be blank" }
}
