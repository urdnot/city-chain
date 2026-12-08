package com.cosmicpickle.citychain.ui.completion

/** Root-window observation, independent of game layout and persisted settings. */
internal data class ImeObservation(
    val known: Boolean = false,
    val visible: Boolean = false,
    val bottom: Int = 0,
    val animations: Int = 0,
    val settled: Boolean = false,
) {
    val hiddenAndIdle get() = known && !visible && bottom == 0 && animations == 0 && settled
}

internal enum class DialogOpeningPhase { Hidden, WaitingForIme, Visible }

internal class DialogOpeningGate(val id: String, alreadyVisible: Boolean = false) {
    var phase = if (alreadyVisible) DialogOpeningPhase.Visible else DialogOpeningPhase.WaitingForIme
        private set
    fun observe(requestId: String, observation: ImeObservation): Boolean {
        if (requestId == id && phase == DialogOpeningPhase.WaitingForIme && observation.hiddenAndIdle)
            phase = DialogOpeningPhase.Visible
        return phase == DialogOpeningPhase.Visible
    }
    fun cancel() { phase = DialogOpeningPhase.Hidden }
}

internal data class NameScoreWidths(val field: Int, val stacked: Boolean)
internal fun nameScoreWidths(width: Int, score: Int, gap: Int, minimumField: Int): NameScoreWidths {
    val field = minOf((width * .70f).toInt(), (width - gap - score).coerceAtLeast(0))
    val stacked = field < minimumField || score > width
    return NameScoreWidths(if (stacked) width.coerceAtLeast(0) else field, stacked)
}
