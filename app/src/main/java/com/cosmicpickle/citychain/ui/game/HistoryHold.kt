package com.cosmicpickle.citychain.ui.game

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.runtime.*
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Constraints
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.cosmicpickle.citychain.ui.theme.LocalCitiesSemanticColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

internal fun Modifier.titleFrameLayout(
    layouts: Map<Int, TextLayoutResult>, prefix: Int, lastIndex: Int, mark: Rect?,
) = layout { measurable, constraints ->
    val width = constraints.maxWidth
    var left = width
    var right = 0
    for ((index, text) in layouts) {
        val lead = if (index == 0) prefix else 0
        val rowStart = ((width - text.size.width - lead) / 2f).roundToInt()
        val x = rowStart + lead
        if (lead > 0) left = minOf(left, rowStart)
        for (line in 0 until text.lineCount) {
            left = minOf(left, x + floor(text.getLineLeft(line)).toInt())
            right = maxOf(right, x + ceil(text.getLineRight(line)).toInt())
        }
        if (index == lastIndex && mark != null) {
            right = maxOf(right, x + ceil(mark.right).toInt())
        }
    }
    val gap = historyGap.roundToPx()
    val start = (left - gap).coerceIn(0, width)
    val end = (right + gap).coerceIn(start, width)
    val overlay = measurable.measure(Constraints.fixed(end - start, constraints.maxHeight))
    layout(width, constraints.maxHeight) { overlay.place(start, 0) }
}

@Composable
internal fun Modifier.historyHold(cityId: String?, open: () -> Unit): Modifier {
    val ink = LocalCitiesSemanticColors.current.historyLink
    val currentOpen by rememberUpdatedState(open)
    var progress by remember(cityId) { mutableFloatStateOf(0f) }
    val radius = 6.dp
    return drawWithCache {
        val stroke = Stroke(1.5.dp.toPx())
        val inset = stroke.width / 2
        val w = size.width - inset
        val h = size.height - inset
        val r = minOf(radius.toPx(), (w - inset) / 2, (h - inset) / 2).coerceAtLeast(0f)
        val perimeter = Path().apply {
            moveTo(size.width / 2, inset)
            lineTo(w - r, inset)
            arcTo(Rect(w - 2 * r, inset, w, inset + 2 * r), -90f, 90f, false)
            lineTo(w, h - r)
            arcTo(Rect(w - 2 * r, h - 2 * r, w, h), 0f, 90f, false)
            lineTo(inset + r, h)
            arcTo(Rect(inset, h - 2 * r, inset + 2 * r, h), 90f, 90f, false)
            lineTo(inset, inset + r)
            arcTo(Rect(inset, inset, inset + 2 * r, inset + 2 * r), 180f, 90f, false)
            close()
        }
        val measure = PathMeasure().apply { setPath(perimeter, true) }
        val segment = Path()
        onDrawBehind {
            if (progress > 0f) {
                segment.rewind()
                measure.getSegment(0f, measure.length * progress, segment, true)
                drawPath(segment, ink, style = stroke)
            }
        }
    }.pointerInput(cityId) {
        coroutineScope {
            val scope = this
            var reset: Job? = null
            try {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val bounds = Rect(0f, 0f, size.width.toFloat(), size.height.toFloat())
                    if (!RoundRect(bounds, CornerRadius(radius.toPx())).contains(down.position)) return@awaitEachGesture
                    reset?.cancel()
                    progress = 0f
                    val animation = scope.launch {
                        val duration = viewConfiguration.longPressTimeoutMillis.coerceAtLeast(1)
                        val start = withFrameMillis { it }
                        while (progress < 1f) {
                            withFrameMillis { now -> progress = ((now - start).toFloat() / duration).coerceIn(0f, 1f) }
                        }
                    }
                    val held = try { awaitLongPressOrCancellation(down.id) } finally { animation.cancel() }
                    if (held == null) {
                        progress = 0f
                    } else {
                        progress = 1f
                        currentOpen()
                        reset = scope.launch {
                            withFrameNanos { }
                            withFrameNanos { }
                            progress = 0f
                        }
                    }
                }
            } finally { progress = 0f }
        }
    }
}
