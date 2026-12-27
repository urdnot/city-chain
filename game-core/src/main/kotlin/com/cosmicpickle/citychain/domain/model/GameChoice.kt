package com.cosmicpickle.citychain.domain.model

import com.cosmicpickle.citychain.domain.validation.PendingSelection

data class ChoiceToken(val sessionId: String, val openedRevision: Long) {
    init {
        requireSessionId(sessionId)
        require(openedRevision > 0) { "openedRevision must be positive" }
    }
}

class GameChoice internal constructor(val token: ChoiceToken, internal val selection: PendingSelection) {
    val candidates get() = selection.candidates
    val matchKind get() = selection.matchKind
}

enum class CompletionReason { AiNoMoves, HumanSurrendered, ExplicitFinish, Abandoned, LivesExhausted, OpponentHealthDepleted, BattleScoreTargetReached }
