package com.cosmicpickle.citychain.ui.game

import androidx.compose.runtime.*

internal enum class HistoryPhase { Idle, ScrollToTail, Reveal, Commit }
internal data class HistoryTicket(val generation: Int, val index: Int)

/** The pending queue is a range in the accepted snapshot, not another game history. */
@Stable
internal class HistoryPresentation(initial: List<HistoryEntry>) {
    var accepted by mutableStateOf(initial)
        private set
    var generation by mutableIntStateOf(0)
        private set
    var presentedCount by mutableIntStateOf(initial.size)
        private set
    var phase by mutableStateOf(HistoryPhase.Idle)
        private set
    var current by mutableStateOf<HistoryTicket?>(null)
        private set

    fun accept(next: List<HistoryEntry>) {
        if (next == accepted) return
        val appended = next.size >= accepted.size && accepted.indices.all { next[it] == accepted[it] }
        accepted = next
        if (!appended) {
            generation++
            presentedCount = next.size
            current = null
            phase = HistoryPhase.Idle
        }
    }

    fun begin(): HistoryTicket? {
        if (current != null || presentedCount >= accepted.size) return null
        return HistoryTicket(generation, presentedCount).also {
            current = it
            phase = HistoryPhase.ScrollToTail
        }
    }
    fun isCurrent(ticket: HistoryTicket) = current == ticket && generation == ticket.generation
    fun reveal(ticket: HistoryTicket) { if (isCurrent(ticket)) phase = HistoryPhase.Reveal }
    fun commit(ticket: HistoryTicket) {
        if (isCurrent(ticket)) { presentedCount = ticket.index + 1; phase = HistoryPhase.Commit }
    }
    fun finish(ticket: HistoryTicket) {
        if (isCurrent(ticket)) { current = null; phase = HistoryPhase.Idle }
    }
}
