package com.example.citygame.ui.game

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.semantics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.roundToInt

@Composable
internal fun ImeResizeLayout(controller: ImeResizeController, viewport: Int, ime: Boolean,
    modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val cache by controller.cache.imeCache.collectAsState()
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val view = LocalView.current
    var target by remember { mutableStateOf<ImePlacement?>(null) }
    val minimum = with(density) { 8.dp.roundToPx() }
    val gap by animateFloatAsState(target?.gap ?: minimum.toFloat(), tween(200), label = "section-gap")
    val scoreFraction by animateFloatAsState(if (target?.scoreVisible != false) 1f else 0f, tween(200), label = "score-space")
    // Restart for every measured change. Only the settled open game body is persisted.
    LaunchedEffect(viewport, ime, target?.scenario, target?.targetHeight, controller.observationsEnabled) {
        // A native timer must not be advanced by Compose's test/animation clock.
        suspendCancellableCoroutine<Unit> { continuation ->
            val idle = Runnable { if (continuation.isActive) continuation.resume(Unit) }
            view.postDelayed(idle, 350)
            continuation.invokeOnCancellation { view.removeCallbacks(idle) }
        }
        if (!ime) controller.closedHeight = viewport
        else if (controller.observationsEnabled) target?.let { controller.settled(viewport, it.scenario) }
    }
    LaunchedEffect(ime, target?.scenario, target?.contentHeight, viewport) {
        if (ime && target?.scenario == ImeScenario.C) {
            // Scroll is the sole translation; all earlier sections remain reachable.
            delay(210)
            scroll.animateScrollTo(scroll.maxValue, tween(200))
        } else scroll.animateScrollTo(0, tween(200))
    }
    Layout(content, modifier.height(with(density) { viewport.toDp() }).verticalScroll(scroll).testTag("game-body").semantics {
        stateDescription = target?.scenario?.name ?: "Measuring"
    }) { children, constraints ->
        val sizes = children.map { it.measure(Constraints(maxWidth = constraints.maxWidth)) }
        val h0 = if (!ime) viewport else controller.closedHeight.takeIf { it > 0 } ?: viewport
        val measured = imePlacement(h0, viewport, ime, sizes.map { it.height }, minimum, cache.heights.baseAvailableHeightPx)
        if (target != measured) target = measured
        if (controller.placement != measured) controller.placement = measured
        // Animate spaces, not text scale. Current natural section sizes prevent overlap.
        var y = gap
        val positions = sizes.mapIndexed { index, child ->
            val at = y.roundToInt()
            y += (if (index == 1) child.height * scoreFraction else child.height.toFloat()) +
                (if (index == 1) gap * scoreFraction else gap)
            at
        }
        layout(constraints.maxWidth, maxOf(viewport, y.roundToInt())) {
            sizes.forEachIndexed { index, child ->
                if (index == 1 && measured.scoreVisible) child.placeRelativeWithLayer(0, positions[index]) {
                    scaleY = scoreFraction; alpha = scoreFraction; transformOrigin = TransformOrigin(.5f, 0f)
                } else if (index != 1) child.placeRelative(0, positions[index])
            }
        }
    }
}
