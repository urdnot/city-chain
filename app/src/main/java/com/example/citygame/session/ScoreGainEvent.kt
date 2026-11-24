package com.example.citygame.session

import com.example.citygame.domain.model.GameSession
import com.example.citygame.domain.model.Player

/** Transient presentation data; never persisted or used to calculate the score. */
data class ScoreGainEvent(val sessionId: String, val moveIndex: Int, val points: Long) {
    val id: String get() = "$sessionId:$moveIndex"
}

internal fun newScoreGains(previous: GameSession?, current: GameSession?): List<ScoreGainEvent> {
    if (previous == null || current == null || previous.sessionId != current.sessionId) return emptyList()
    return current.history.moves.mapIndexedNotNull { index, move ->
        if (index >= previous.history.moves.size && move.player == Player.Human && move.points > 0)
            ScoreGainEvent(current.sessionId, index, move.points) else null
    }
}
