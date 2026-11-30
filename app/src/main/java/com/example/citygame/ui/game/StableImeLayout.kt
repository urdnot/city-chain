package com.example.citygame.ui.game

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.MultiMeasureLayout
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.example.citygame.data.settings.PortraitWindow
import com.example.citygame.data.settings.ImeLayoutCachePort
import kotlin.math.roundToInt
import kotlin.math.ceil

internal data class ImeFrame(val timeNanos: Long, val phase: ImePhase, val scenario: ImeScenario,
    val available: Int, val offsets: List<Int>, val scroll: Int, val generation: Int, val originY: Float,
    val scale: Float = 1f, val targetHeight: Int = available)

/** Hoisted transient presentation owner, shared by prototype and subsequent production integration. */
internal class StableImeController(val cache: ImeLayoutCachePort) {
    val policy = StableImePolicy()
    var closedHeight = 0
    var frame: ImeFrame? = null
    var onFrame: ((ImeFrame) -> Unit)? = null
    var originY = 0f
    var observationsEnabled by mutableStateOf(true)
    var displayedScale by mutableFloatStateOf(1f)
        internal set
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
@Suppress("DEPRECATION") // The width search measures the same four live sections, preserving their state.
@Composable
internal fun StableImeLayout(controller: StableImeController, viewport: Int,
    modifier: Modifier = Modifier, motionOverride: ImeMotion? = null,
    referenceWidth: Int,
    onScoreVisibility: (Boolean) -> Unit = {}, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val current = WindowInsets.ime
    val source = WindowInsets.imeAnimationSource
    val target = WindowInsets.imeAnimationTarget
    val navigation = WindowInsets.navigationBars
    val cache by controller.cache.imeCache.collectAsState()
    val scroll = rememberScrollState()
    var closedWindow by remember(controller) { mutableStateOf<PortraitWindow?>(null) }
    val render = remember(controller) { Presentation() }
    var measured by remember { mutableStateOf<Pair<Int, ImePlacement>?>(null) }
    LaunchedEffect(render.revision) {
        if (render.active) {
            render.progress.snapTo(0f)
            render.startedRevision = render.revision
            render.progress.animateTo(1f, tween(200))
        }
    }
    LaunchedEffect(measured, controller.displayedScale, controller.observationsEnabled, cache.ready) {
        val (token, _) = measured ?: return@LaunchedEffect
        if (cache.ready && controller.observationsEnabled && token == controller.policy.generation) {
            val observation = controller.policy.observation(token, viewport)
            if (observation != null || controller.policy.phase == ImePhase.Closed) {
                val scale = controller.displayedScale.takeIf { observation?.second != null || controller.policy.phase == ImePhase.Closed }
                val confirmedWindow = controller.policy.window
                controller.cache.observePortraitLayout(observation?.first, observation?.second?.takeIf { confirmedWindow != null },
                    scale, confirmedWindow)
            }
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
    MultiMeasureLayout(modifier.height(with(density) { viewport.toDp() }).verticalScroll(scroll)
        .onPlaced { controller.originY = it.positionInRoot().y }
        .testTag("game-body").semantics { stateDescription = controller.policy.placement?.scenario?.name.orEmpty() }, content) { children, constraints ->
        val width = constraints.maxWidth
        fun measureSections(atWidth: Int) = children.map { it.measure(Constraints(maxWidth = atWidth)) }
        val ordinary = measureSections(width).map { it.height }
        // Read insets in measure, the same phase in which imePadding applies them.
        val motion = motionOverride ?: ImeMotion(current.getBottom(density), source.getBottom(density), target.getBottom(density))
        val dpi = (density.density * 160).roundToInt()
        if (motion.phase == ImePhase.Closed && width > 0) {
            controller.closedHeight = viewport
            closedWindow = PortraitWindow(width, viewport, dpi)
        }
        val window = closedWindow?.takeIf { it.widthPx == width && it.densityDpi == dpi }
        val h0 = controller.closedHeight.takeIf { it > 0 }
            ?: (viewport + (motion.current - navigation.getBottom(density)).coerceAtLeast(0))
        val minimum = 8.dp.roundToPx()
        val original = controller.policy.measure(h0, viewport, ordinary,
            minimum, controller.cache.restoredBase(cache, window), motion,
            // The closed safe body already excludes navigation. Only subtract IME overlap once.
            targetAvailable = if (motionOverride == null && motion.target > 0)
                (h0 - (motion.target-navigation.getBottom(density)).coerceAtLeast(0)).coerceAtLeast(1) else null,
            portraitWindow = window)
        val contentWidth = when {
            original.scenario == ImeScenario.B || original.scenario == ImeScenario.C || width == 0 -> width
            motion.phase == ImePhase.Opening || motion.phase == ImePhase.Closing ->
                (width / controller.displayedScale).roundToInt().coerceIn(1, width)
            else -> fittingContentWidth(width, referenceWidth, cache.portraitScale) { candidate ->
                val scale = width.toDouble() / candidate
                val heights = if (candidate == width) ordinary else measureSections(candidate).map { it.height }
                heights.sumOf { ceil(it * scale).toInt() } + 5 * minimum <= original.targetHeight
            }
        }
        val scale = if (contentWidth == 0) 1f else width.toFloat() / contentWidth
        val sizes = measureSections(contentWidth)
        val next = if (scale == 1f) original else placeSections(original.scenario, original.targetHeight,
            sizes.map { ceil(it.height * scale).toInt() }, minimum)
        controller.displayedScale = scale
        val key = controller.policy.generation to next
        if (measured != key) measured = key
        val pose = render.resolve(next, controller.policy.phase)
        val offsets = pose.offsets.map { it.roundToInt() }
        val height = maxOf(viewport + if (controller.policy.phase == ImePhase.Closing) scroll.value else 0,
            next.contentHeight, offsets.last() + sizes.last().height)
        layout(constraints.maxWidth, height) {
            onScoreVisibility(next.scoreVisible && pose.score > 0f)
            sizes.forEachIndexed { index, child ->
                if (index != 1 || next.scoreVisible) child.placeWithLayer(0, offsets[index]) {
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = scale
                    scaleY = scale
                    alpha = if (index == 1) pose.score else 1f
                }
            }
            val frame = ImeFrame(System.nanoTime(), controller.policy.phase, next.scenario, viewport,
                offsets, scroll.value, controller.policy.generation, controller.originY, scale, next.targetHeight)
            controller.frame = frame
            controller.onFrame?.invoke(frame)
        }
    }
}
