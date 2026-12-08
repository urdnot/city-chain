package com.cosmicpickle.citychain.ui.game

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

internal data class LandscapePlacement(val gap: Int, val band: Int, val height: Int, val top: Int, val scrolls: Boolean, val extra: Int = 0)

/** Current viewport only: no accepted baseline, cache, or hidden score. */
internal fun landscapePlacement(viewport: Int, history: Int, score: Int, message: Int, input: Int,
    minimum: Int, normal: Int, saved: Int = 0): LandscapePlacement {
    val extraGap = minOf(saved, (viewport - input - score - message - 4 * minimum).coerceAtLeast(0))
    fun band(gap: Int) = maxOf(history, score + message + gap + extraGap)
    fun total(gap: Int) = band(gap) + input + gap * 3
    val scrolls = total(minimum) > viewport
    var low = minimum
    var high = normal
    while (low < high) {
        val middle = (low + high + 1) / 2
        if (total(middle) <= viewport) low = middle else high = middle - 1
    }
    val gap = if (scrolls) minimum else low
    val extra = (viewport - total(gap)).coerceAtLeast(0)
    return LandscapePlacement(gap, band(gap), maxOf(viewport, total(gap)), gap + extra / 2, scrolls, extraGap)
}

/** Measures the same four sections as portrait, but gives history and feedback their own widths. */
@Composable
internal fun LandscapeGameLayout(viewport: Int, ime: Boolean, inputFocused: Boolean,
    modifier: Modifier = Modifier, saved: (Int, androidx.compose.ui.unit.Density) -> Int = { _, _ -> 0 },
    content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val scroll = rememberScrollState()
    var placement by remember { mutableStateOf<LandscapePlacement?>(null) }
    LaunchedEffect(placement?.scrolls, viewport, ime, inputFocused) {
        if (placement?.scrolls == false) scroll.scrollTo(0)
        else if (ime && inputFocused) {
            withFrameNanos { }
            scroll.scrollTo(scroll.maxValue)
        }
    }
    Layout(content, modifier.height(with(density) { viewport.toDp() }).verticalScroll(scroll)
        .testTag("landscape-game-body").semantics { stateDescription = if (placement?.scrolls == true) "C" else "A" }) { children, constraints ->
        check(children.size == 4)
        val gapX = 16.dp.roundToPx()
        val remaining = (constraints.maxWidth - gapX).coerceAtLeast(0)
        val left = (remaining * .5f).roundToInt()
        val right = remaining - left
        val history = children[0].measure(Constraints.fixedWidth(left))
        val score = children[1].measure(Constraints.fixedWidth(right))
        val message = children[2].measure(Constraints.fixedWidth(right))
        val input = children[3].measure(Constraints.fixedWidth(constraints.maxWidth))
        val next = landscapePlacement(viewport, history.height, score.height, message.height, input.height,
            8.dp.roundToPx(), 24.dp.roundToPx(), saved(right, density))
        if (placement != next) placement = next
        layout(constraints.maxWidth, next.height) {
            history.placeRelative(0, next.top)
            val pin = next.top + score.height + input.height + 2 * next.gap <= viewport
            val header = next.top + if (pin) scroll.value else 0
            score.place(left + gapX, header, zIndex = 1f)
            val messageY = next.top + score.height + next.gap + next.extra
            message.placeWithLayer(left + gapX, messageY) {
                val cut = header + score.height - messageY
                clip = pin && cut > 0
                shape = BelowHeader(cut)
            }
            input.placeRelative(0, next.top + next.band + next.gap)
        }
    }
}
