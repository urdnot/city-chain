package com.cosmicpickle.citychain.session

/** Owned by the coordinator actor. Only foreground time between turn start and submission counts. */
internal class AnswerTimer {
    private var session: String? = null
    private var turn: Int? = null
    private var elapsed = 0L
    private var runningSince: Long? = null
    var best: Long? = null
        private set

    fun update(id: String?, moves: Int, available: Boolean, foreground: Boolean, now: Long) {
        if (session != id || turn != moves) {
            if (session != id) best = null
            session = id
            turn = null
            elapsed = 0L
            runningSince = null
        }
        if (id == null) return
        if (available) turn = moves
        if (turn == null) return
        elapsed = duration(now) ?: 0L
        runningSince = if (foreground) now else null
    }

    fun duration(now: Long): Long? = turn?.let { elapsed + (runningSince?.let { now - it } ?: 0L) }

    fun accept(duration: Long?) {
        if (duration != null) best = minOf(best ?: duration, duration)
    }

    fun restore(id: String, moves: Int, duration: Long?, fastest: Long?) {
        session = id
        turn = duration?.let { moves }
        elapsed = duration ?: 0L
        runningSince = null
        best = fastest
    }
}
