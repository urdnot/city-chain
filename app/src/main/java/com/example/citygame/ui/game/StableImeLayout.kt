package com.example.citygame.ui.game

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.example.citygame.data.settings.ImeLayoutCachePort
import kotlin.math.roundToInt

internal data class ImeFrame(val timeNanos: Long, val phase: ImePhase, val scenario: ImeScenario,
    val available: Int, val offsets: List<Int>, val scroll: Int, val generation: Int, val originY: Float)

/** Hoisted transient presentation owner, shared by prototype and subsequent production integration. */
internal class StableImeController(val cache: ImeLayoutCachePort) {
    val policy = StableImePolicy()
    var closedHeight = 0
    var frame: ImeFrame? = null
    var onFrame: ((ImeFrame) -> Unit)? = null
    var originY = 0f
    var observationsEnabled by mutableStateOf(true)
    val placement get() = policy.placement
}

private data class Pose(val offsets: List<Float>, val score: Float) {
    fun towards(to: Pose, fraction: Float) = Pose(offsets.zip(to.offsets) { a, b -> a + (b - a) * fraction },
        score + (to.score - score) * fraction)
}
private class Presentation {
    var target: ImePlacement? = null
    var shown: Pose? = null
    var from: Pose? = null
    var active = false
    var revision by mutableIntStateOf(0)
    var startedRevision = -1
    val progress = Animatable(0f)
    fun resolve(next: ImePlacement, phase: ImePhase): Pose {
        val destination = Pose(next.offsets.map { y ->
            (if (y < 0) next.offsets[0] + next.sectionHeights[0] else y).toFloat()
        }, if (next.scoreVisible) 1f else 0f)
        if (shown == null) { shown = destination; target = next }
        if (phase == ImePhase.Closing && target?.sectionHeights == next.sectionHeights) {
            if (active) { active = false; revision++ }
            from = null; target = next
            return requireNotNull(shown)
        }
        if (target?.offsets != next.offsets || target?.scoreVisible != next.scoreVisible) {
            from = shown; target = next; active = true; revision++
        }
        if (active) {
            // Observe even before the effect starts, so its first frame invalidates placement.
            val animated = progress.value
            val fraction = if (startedRevision == revision) animated else 0f
            shown = requireNotNull(from).towards(destination, fraction)
        }
        return requireNotNull(shown)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StableImeLayout(controller: StableImeController, viewport: Int,
    modifier: Modifier = Modifier, motionOverride: ImeMotion? = null,
    onScoreVisibility: (Boolean) -> Unit = {}, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val current = WindowInsets.ime
    val source = WindowInsets.imeAnimationSource
    val target = WindowInsets.imeAnimationTarget
    val navigation = WindowInsets.navigationBars
    val cache by controller.cache.imeCache.collectAsState()
    val scroll = rememberScrollState()
    val render = remember(controller) { Presentation() }
    var measured by remember { mutableStateOf<Pair<Int, ImePlacement>?>(null) }
    LaunchedEffect(render.revision) {
        if (render.active) {
            render.progress.snapTo(0f)
            render.startedRevision = render.revision
            render.progress.animateTo(1f, tween(200))
        }
    }
    LaunchedEffect(measured, controller.observationsEnabled, cache.ready) {
        val (token, _) = measured ?: return@LaunchedEffect
        controller.policy.observation(token, viewport)?.let { (height, base) ->
            if (cache.ready && controller.observationsEnabled) controller.cache.observeImeHeight(height, base)
        }
    }
    LaunchedEffect(measured, controller.observationsEnabled) {
        // C has one scroll translation; growing Closing bounds never reset this offset.
        if (controller.policy.phase != ImePhase.Closing) {
            withFrameNanos { }
            scroll.scrollTo(if (controller.policy.placement?.scenario == ImeScenario.C) scroll.maxValue else 0)
        }
    }
    LaunchedEffect(measured?.first, scroll.maxValue) {
        if (controller.policy.phase == ImePhase.Opening && controller.policy.placement?.scenario == ImeScenario.C)
            scroll.scrollTo(scroll.maxValue)
    }
    Layout(content, modifier.height(with(density) { viewport.toDp() }).verticalScroll(scroll)
        .onPlaced { controller.originY = it.positionInRoot().y }
        .testTag("game-body").semantics { stateDescription = controller.policy.placement?.scenario?.name.orEmpty() }) { children, constraints ->
        val sizes = children.map { it.measure(Constraints(maxWidth = constraints.maxWidth)) }
        // Read insets in measure, the same phase in which imePadding applies them.
        val motion = motionOverride ?: ImeMotion(current.getBottom(density), source.getBottom(density), target.getBottom(density))
        if (motion.phase == ImePhase.Closed) controller.closedHeight = viewport
        val h0 = controller.closedHeight.takeIf { it > 0 }
            ?: (viewport + (motion.current - navigation.getBottom(density)).coerceAtLeast(0))
        val next = controller.policy.measure(h0, viewport, sizes.map { it.height },
            8.dp.roundToPx(), cache.heights.baseAvailableHeightPx, motion,
            // The closed safe body already excludes navigation. Only subtract IME overlap once.
            targetAvailable = if (motionOverride == null && motion.target > 0)
                (h0 - (motion.target-navigation.getBottom(density)).coerceAtLeast(0)).coerceAtLeast(1) else null)
        val key = controller.policy.generation to next
        if (measured != key) measured = key
        val pose = render.resolve(next, controller.policy.phase)
        val offsets = pose.offsets.map { it.roundToInt() }
        val height = maxOf(viewport + if (controller.policy.phase == ImePhase.Closing) scroll.value else 0,
            next.contentHeight, offsets.last() + sizes.last().height)
        layout(constraints.maxWidth, height) {
            onScoreVisibility(next.scoreVisible && pose.score > 0f)
            sizes.forEachIndexed { index, child ->
                if (index != 1) child.placeRelative(0, offsets[index])
                else if (next.scoreVisible) child.placeRelativeWithLayer(0, offsets[index]) { alpha = pose.score }
            }
            val frame = ImeFrame(System.nanoTime(), controller.policy.phase, next.scenario, viewport,
                offsets, scroll.value, controller.policy.generation, controller.originY)
            controller.frame = frame
            controller.onFrame?.invoke(frame)
        }
    }
}
