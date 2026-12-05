package com.example.citygame.ui.game

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

internal const val FeedbackLines = 3
internal val FeedbackGap = 12.dp

// Even the unscaled layout can be narrow at a large system font setting.
internal fun Density.portraitRingSize(width: Int, preferred: Int): Int {
    val sideLimit = (width - 48.dp.roundToPx()) / 2
    return preferred.coerceAtMost((sideLimit - FeedbackGap.roundToPx()).coerceAtLeast(1))
}

/** The same rounded inset is used for the layout probe and the empty side of the row. */
internal fun Density.feedbackSide(ringPx: Int) =
    if (ringPx == 0) 0 else ringPx + FeedbackGap.roundToPx()

internal fun TextMeasurer.feedbackHeight(style: TextStyle, at: Density): Int =
    maxOf(with(at) { 48.dp.roundToPx() },
        measure("A\nA\nA", style, density = at).size.height)

internal fun TextMeasurer.fitFeedback(
    text: String, normal: TextStyle, width: Int, height: Int, at: Density,
): TextStyle {
    if (text.isEmpty() || width <= 0 || height <= 0) return normal
    val limits = Constraints(minWidth = width, maxWidth = width, maxHeight = height)
    fun scaled(factor: Float) = normal.copy(
        fontSize = normal.fontSize * factor,
        lineHeight = normal.lineHeight * factor,
    )
    fun fits(style: TextStyle): Boolean {
        val result = measure(text, style, maxLines = FeedbackLines, constraints = limits, density = at)
        return !result.hasVisualOverflow && result.getLineEnd(result.lineCount - 1) == text.length
    }
    if (fits(normal)) return normal

    // Search in fractions of the original style, keeping the line spacing proportional.
    var low = 0f
    var high = 1f
    repeat(12) {
        val mid = (low + high) / 2f
        if (fits(scaled(mid))) low = mid else high = mid
    }
    return scaled(if (low > 0f) low else high)
}
