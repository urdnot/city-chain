package com.cosmicpickle.citychain.session

import com.cosmicpickle.citychain.domain.model.GameSession
import com.cosmicpickle.citychain.domain.model.Player

/** Transient presentation data; never persisted or used to calculate the score. */
data class ScoreGainEvent(val sessionId: String, val moveIndex: Int, val points: Long,
    val before: Long = maxOf(0L, -points), val battleDoubled: Boolean = false) {
    val after: Long get() = before + points
    val id: String get() = if (points < 0) "$sessionId:$moveIndex:hint" else "$sessionId:$moveIndex"
    val label: String get() = if (points < 0) "−${-points}" else "+${if (battleDoubled) points / 2 else points}"
}

internal fun newScoreGains(previous: GameSession?, current: GameSession?): List<ScoreGainEvent> {
    if (previous == null || current == null || previous.sessionId != current.sessionId) return emptyList()
    val debit = current.hintSpend - previous.hintSpend
    if (debit > 0) return listOf(ScoreGainEvent(current.sessionId, current.history.moves.size, -debit, previous.humanScore))
    var balance = previous.humanScore
    return current.history.moves.mapIndexedNotNull { index, move ->
        if (index >= previous.history.moves.size && move.player == Player.Human && move.points > 0)
            ScoreGainEvent(current.sessionId, index, move.points, balance, move.battleDoubled).also { balance = it.after } else null
    }
}
