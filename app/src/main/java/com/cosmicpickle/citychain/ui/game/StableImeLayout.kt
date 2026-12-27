package com.cosmicpickle.citychain.ui.game

import android.os.SystemClock
import kotlinx.coroutines.delay
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.Density
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.cosmicpickle.citychain.data.settings.PortraitWindow
import com.cosmicpickle.citychain.data.settings.ImeLayoutCachePort
import kotlin.math.roundToInt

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
    var historyFadeCut by mutableIntStateOf(0)
        internal set
    val placement get() = policy.placement
}

private data class ImeSample(val generation: Int, val available: Int, val base: Int?, val scale: Float)

// The owner cancels this sampler on hide, window change or disposal.
internal suspend fun <T : Any> sampleStableIme(now: () -> Long, sample: () -> T?, accept: (T) -> Unit) {
    delay(300)
    var previous: T? = null
    var since = 0L
    var accepted = false
    while (true) {
        val value = sample()
        val time = now()
        if (value != previous) {
            previous = value
            since = time
            accepted = false
        } else if (value != null && !accepted && time - since >= 200) {
            accept(value)
            accepted = true
        }
        delay(50)
    }
}

private data class Pose(val offsets: List<Float>) {
    fun towards(to: Pose, fraction: Float) = Pose(offsets.zip(to.offsets) { a, b -> a + (b - a) * fraction })
}
private class Presentation {
    var target: ImePlacement? = null
    var shown: Pose? = null
    var from: Pose? = null
    var active = false
    var revision by mutableIntStateOf(0)
    var startedRevision = -1
    val progress = Animatable(0f)
    fun resolve(next: ImePlacement, phase: ImePhase, snap: Boolean): Pose {
        val destination = Pose(next.offsets.map { it.toFloat() })
        if (snap || shown == null) {
            if (active) { active = false; revision++ }
            from = null
            shown = destination
            target = next
            return destination
        }
        if (phase == ImePhase.Closing && target?.sectionHeights == next.sectionHeights) {
            if (active) { active = false; revision++ }
            from = null; target = next
            return requireNotNull(shown)
        }
        if (target?.offsets != next.offsets) {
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
    referenceWidth: Int, sectionHeights: (Int, Density) -> List<Int>, fitsReference: (Float, Int) -> Boolean,
    rotationHeight: Int? = null,
    saved: (Int, Density) -> Int = { _, _ -> 0 }, fadeHistoryUnderHeader: Boolean = false,
    content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val current = WindowInsets.ime
    val source = WindowInsets.imeAnimationSource
    val target = WindowInsets.imeAnimationTarget
    val navigation = WindowInsets.navigationBars
    val cache by controller.cache.imeCache.collectAsState()
    val scroll = rememberScrollState()
    var closedWindow by remember(controller) { mutableStateOf<PortraitWindow?>(null) }
    val render = remember(controller) { Presentation() }
    var awaitingRotationClose by remember { mutableStateOf(rotationHeight != null) }
    var sawInheritedIme by remember { mutableStateOf(false) }
    var measured by remember { mutableStateOf<Pair<Int, ImePlacement>?>(null) }
    LaunchedEffect(render.revision) {
        if (render.active) {
            render.progress.snapTo(0f)
            render.startedRevision = render.revision
            render.progress.animateTo(1f, tween(200))
        }
    }
    var pinViewport by remember { mutableIntStateOf(viewport) }
    val policy = controller.policy
    val observing = policy.phase == ImePhase.Opening || policy.phase == ImePhase.Opened
    val latestViewport by rememberUpdatedState(viewport)
    LaunchedEffect(controller, observing, closedWindow, cache.ready, controller.observationsEnabled) {
        if (!observing || !cache.ready || !controller.observationsEnabled) return@LaunchedEffect
        val window = closedWindow ?: return@LaunchedEffect
        sampleStableIme(SystemClock::uptimeMillis, sample = {
            val token = policy.generation
            policy.observation(token, latestViewport)?.takeIf { policy.window == window }?.let { (height, base) ->
                ImeSample(token, height, base, controller.displayedScale)
            }
        }) { value ->
            awaitingRotationClose = false
            policy.accept(value.generation, value.available)
            controller.cache.observePortraitLayout(value.available, value.base, value.scale.takeIf { value.base != null }, window)
        }
    }
    LaunchedEffect(measured, controller.displayedScale, controller.observationsEnabled, cache.ready) {
        if (cache.ready && controller.observationsEnabled && policy.phase == ImePhase.Closed && measured != null)
            controller.cache.observePortraitLayout(null, null, controller.displayedScale, policy.window)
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
    SubcomposeLayout(modifier.height(with(density) { viewport.toDp() }).verticalScroll(scroll)
        .onPlaced { controller.originY = it.positionInRoot().y }
        .testTag("game-body").semantics { stateDescription = controller.policy.placement?.scenario?.name.orEmpty() }) { constraints ->
        val width = constraints.maxWidth
        val sectionConstraints = Constraints(maxWidth = width)
        val probes = mutableMapOf<Int, List<Int>>()
        fun scaleFor(candidate: Int) = if (candidate == 0) 1f else width.toFloat() / candidate
        fun probe(candidate: Int): List<Int> = probes.getOrPut(candidate) {
            val probeDensity = Density(density.density * scaleFor(candidate), density.fontScale)
            sectionHeights(width, probeDensity)
        }
        val ordinary = probe(width)
        // Read insets in measure, the same phase in which imePadding applies them.
        val reported = motionOverride ?: ImeMotion(current.getBottom(density), source.getBottom(density), target.getBottom(density))
        // After rotation Android can report Closing for additional frames after imePadding is zero.
        val restored = awaitingRotationClose && viewport == rotationHeight && reported.target == 0
        val motion = if (restored) ImeMotion(0, 0, 0) else reported
        if (awaitingRotationClose) {
            if (reported.current > 0) sawInheritedIme = true
            if (reported.phase == ImePhase.Closed && sawInheritedIme) awaitingRotationClose = false
        }
        if (motion.phase != ImePhase.Closing) pinViewport = viewport
        val dpi = (density.density * 160).roundToInt()
        val fullWindowHeight = when {
            motion.phase == ImePhase.Closed -> viewport
            awaitingRotationClose -> rotationHeight
            else -> null
        }
        if (fullWindowHeight != null && width > 0) {
            controller.closedHeight = fullWindowHeight
            closedWindow = PortraitWindow(width, fullWindowHeight, dpi)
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
            original.scenario == ImeScenario.C || width == 0 -> width
            motion.phase == ImePhase.Opening || motion.phase == ImePhase.Closing ->
                (width / controller.displayedScale).roundToInt().coerceIn(1, width)
            else -> fittingContentWidth(width, referenceWidth, cache.portraitScale) { candidate ->
                fitsReference(scaleFor(candidate), width) && probe(candidate).sum() + 5 * minimum <= original.targetHeight
            }
        }
        val scale = scaleFor(contentWidth)
        val sectionDensity = Density(density.density * scale, density.fontScale)
        val placed = subcompose("game") {
            CompositionLocalProvider(LocalDensity provides sectionDensity) { content() }
        }.map { it.measure(sectionConstraints) }
        val next = placeSections(original.scenario, original.targetHeight, placed.map { it.height }, minimum, saved(width, sectionDensity))
        controller.displayedScale = scale
        val key = controller.policy.generation to next
        if (measured != key) measured = key
        val pose = render.resolve(next, controller.policy.phase, snap = restored)
        val offsets = pose.offsets.map { it.roundToInt() }
        val height = maxOf(viewport + if (controller.policy.phase == ImePhase.Closing) scroll.value else 0,
            next.contentHeight, offsets.last() + placed.last().height)
        layout(constraints.maxWidth, height) {
            val pin = offsets[1] + placed[1].height + placed.last().height + 2 * minimum <= pinViewport
            val header = offsets[1] + if (pin) scroll.value else 0
            val historyOverlap = if (fadeHistoryUnderHeader && pin) with(sectionDensity) { 2.dp.roundToPx() } else 0
            val historyCut = if (fadeHistoryUnderHeader && pin) (header + placed[1].height - offsets[0] - historyOverlap)
                .coerceAtLeast(0) else 0
            controller.historyFadeCut = historyCut
            placed.forEachIndexed { index, child ->
                if (index == 1) child.place(0, header, zIndex = 1f)
                else child.placeWithLayer(0, offsets[index]) {
                    val cut = if (index == 0 && fadeHistoryUnderHeader) historyCut else header + placed[1].height - offsets[index]
                    clip = pin && cut > 0
                    shape = BelowHeader(cut)
                }
            }
            val frame = ImeFrame(System.nanoTime(), controller.policy.phase, next.scenario, viewport,
                offsets, scroll.value, controller.policy.generation, controller.originY, scale, next.targetHeight)
            controller.frame = frame
            controller.onFrame?.invoke(frame)
        }
    }
}
