package com.example.citygame.ui.game

import com.example.citygame.data.settings.PortraitWindow

/** Source/target are supplied by Compose's existing IME animation observer, not a second listener. */
internal data class ImeMotion(val current: Int, val source: Int, val target: Int) {
    val phase get() = when {
        current == 0 && target == 0 -> ImePhase.Closed
        target == 0 -> ImePhase.Closing
        current == target && source == target -> ImePhase.Opened
        else -> ImePhase.Opening
    }
}
internal enum class ImePhase { Closed, Opening, Opened, Closing }

/** Pure transition policy. Extra room never expands a fitting accepted placement. */
internal class StableImePolicy {
    var window: PortraitWindow? = null
        private set
    private var lastCachedBase: Int? = null
    private var confirmedBase: Int? = null
    var phase = ImePhase.Closed; private set
    var generation = 0; private set
    var baseline: ImePlacement? = null; private set
    var placement: ImePlacement? = null; private set
    private var geometry: List<Int>? = null
    private var closed = 0
    private var previousAvailable = 0
    private var previousTarget = -1
    private var previousMotion: ImeMotion? = null
    private var uncertainGrowth = false

    fun measure(closedHeight: Int, available: Int, heights: List<Int>, minimum: Int,
        cachedBase: Int?, motion: ImeMotion, targetAvailable: Int? = null, portraitWindow: PortraitWindow? = null): ImePlacement {
        val nextPhase = motion.phase
        val windowChanged = closed != closedHeight || window != portraitWindow
        val cacheArrived = cachedBase != null && cachedBase != lastCachedBase
        if (nextPhase != phase || previousTarget != motion.target || windowChanged || cacheArrived) generation++
        if (windowChanged || cacheArrived) confirmedBase = cachedBase
        lastCachedBase = cachedBase
        window = portraitWindow
        val oldPhase = phase
        phase = nextPhase
        val changedGeometry = geometry != heights || windowChanged || cacheArrived
        if (baseline == null || changedGeometry) {
            baseline = imePlacement(closedHeight, closedHeight, false, heights, minimum, confirmedBase)
            geometry = heights.toList(); closed = closedHeight
        }
        val base = requireNotNull(baseline)
        val fittingAvailable = if (phase == ImePhase.Opening)
            minOf(available, targetAvailable ?: available) else available
        val old = placement
        val growingUnknown = available > previousAvailable && previousAvailable > 0 &&
            motion.target == previousTarget && phase != ImePhase.Closed
        if (motion != previousMotion || phase == ImePhase.Closed) uncertainGrowth = false
        if (growingUnknown && motion == previousMotion) uncertainGrowth = true
        val next = when {
            phase == ImePhase.Closed -> base
            !changedGeometry && old != null && (phase == ImePhase.Closing || growingUnknown) -> old
            base.contentHeight <= fittingAvailable -> base.copy(scenario = ImeScenario.A)
            else -> imePlacement(closedHeight, fittingAvailable, true, heights, minimum, base.targetHeight)
        }
        // A becomes the next closed base only at confirmed completion, never on a progress frame.
        if (phase == ImePhase.Opened && next.scenario == ImeScenario.A && !uncertainGrowth) {
            confirmedBase = next.targetHeight
            baseline = next.copy(scenario = ImeScenario.Baseline)
        }
        placement = next
        previousAvailable = available
        previousTarget = motion.target
        previousMotion = motion
        // A return to Closed is intentionally a single base restoration for B/C.
        check(oldPhase != ImePhase.Closing || phase != ImePhase.Closing || old == null || changedGeometry || next == old)
        return next
    }

    /** Token guards deferred observation when a transition was interrupted. */
    fun observation(token: Int, available: Int): Pair<Int, Int?>? =
        if (token == generation && available == previousAvailable && phase == ImePhase.Opened && !uncertainGrowth)
            available to baseline?.targetHeight?.takeIf { placement?.scenario == ImeScenario.A }
        else null
}
