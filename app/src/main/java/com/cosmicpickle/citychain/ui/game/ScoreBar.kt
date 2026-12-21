package com.cosmicpickle.citychain.ui.game

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.session.ScoreGainEvent
import com.cosmicpickle.citychain.ui.localization.gameStrings
import com.cosmicpickle.citychain.ui.theme.LocalAppTheme
import com.cosmicpickle.citychain.ui.theme.hintBulbFill
import com.cosmicpickle.citychain.ui.theme.scoreTrackColor

internal fun scoreFraction(score: Long, target: Long): Float {
    require(target > 0)
    return (score.coerceIn(0L, target).toDouble() / target).toFloat()
}

internal fun groupedScore(value: Long) =
    value.toString().reversed().chunked(3).joinToString("\u00a0").reversed()

@Composable
internal fun scoreBarStyle() = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 22.sp)

internal data class BarLabels(
    val title: TextLayoutResult, val amount: TextLayoutResult,
    val left: Offset, val right: Offset, val height: Int, val saved: Int,
)

internal fun TextMeasurer.barLabels(width: Int, at: Density, base: TextStyle,
    title: String, amount: String): BarLabels = with(at) {
    val pad = 12.dp.roundToPx()
    val vertical = 4.dp.roundToPx()
    val gap = 8.dp.roundToPx()
    val inner = (width - 2 * pad).coerceAtLeast(1)
    fun layout(text: String, style: TextStyle, limit: Int = Constraints.Infinity) =
        measure(text, style, constraints = Constraints(maxWidth = limit.coerceAtLeast(1)), density = at)

    // Reserve only the height actually recovered from the former title and track.
    val oldTitle = layout(title, base, width - 30.dp.roundToPx()).size
    val oldAmount = layout(amount, base, width - 20.dp.roundToPx()).size
    val h1 = maxOf(oldTitle.height, 22.dp.roundToPx())
    val h2 = oldAmount.height + 2 * 3.dp.roundToPx()
    val old = gap + 18.dp.roundToPx() + if (oldTitle.width + oldAmount.width + 58.dp.roundToPx() > width)
        h1 + vertical + h2 else maxOf(h1, h2)

    for (spSize in 18 downTo 14) {
        val style = base.copy(fontSize = spSize.sp, lineHeight = (spSize + 4).sp)
        val a = layout(title, style)
        val b = layout(amount, style)
        if (a.size.width + gap + b.size.width <= inner) {
            val height = maxOf(a.size.height, b.size.height) + 2 * vertical
            return BarLabels(a, b, Offset(pad.toFloat(), (height - a.size.height) / 2f),
                Offset((width - pad - b.size.width).toFloat(), (height - b.size.height) / 2f),
                height, (old - height).coerceAtLeast(0))
        }
    }
    val small = base.copy(fontSize = 14.sp, lineHeight = 18.sp)
    val a = layout(title, small, inner)
    val b = layout(amount.replace('\u00a0', ' '), small.copy(textAlign = TextAlign.End), inner)
    val height = a.size.height + b.size.height + 2 * vertical
    BarLabels(a, b, Offset(pad.toFloat(), vertical.toFloat()),
        Offset((width - pad - b.size.width).toFloat(), (vertical + a.size.height).toFloat()),
        height, (old - height).coerceAtLeast(0))
}

@Composable
internal fun scoreBarProgress(score: Long, target: Long, event: ScoreGainEvent?): () -> Float {
    val fraction = scoreFraction(score, target)
    val motion = remember(event?.sessionId, target) {
        Animatable(event?.let { scoreFraction(it.before, target) } ?: fraction)
    }
    val disabled = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor == 0f
    LaunchedEffect(event?.id, fraction, motion, disabled) {
        if (event == null || disabled) motion.snapTo(fraction)
        else motion.animateTo(fraction, tween(400, easing = FastOutSlowInEasing))
    }
    return { if (event == null || disabled) fraction else motion.value }
}

@Composable
internal fun ScoreBar(score: Long, target: Long, progress: () -> Float, modifier: Modifier,
    measure: ((Int, Density) -> BarLabels)? = null, trackHeight: Dp = 8.dp) {
    val mode = LocalAppTheme.current
    val notebook = mode == AppThemeMode.Notebook
    val colors = MaterialTheme.colorScheme
    val ink = colors.onSurface
    val fill = if (notebook) hintBulbFill(mode) else ink
    val track = colors.scoreTrackColor(mode)
    val shape = if (notebook) RoundedCornerShape(12.dp) else RectangleShape
    val fraction = scoreFraction(score, target)
    val description = gameStrings().text(R.string.score_bar_description, groupedScore(score), groupedScore(target))
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val labels = measure?.invoke(constraints.maxWidth, density)
        val border = if (notebook) Modifier.border(1.dp, colors.outline, shape) else Modifier
        Canvas(modifier.fillMaxWidth().height(labels?.let { with(density) { it.height.toDp() } } ?: trackHeight)
            .then(border).clip(shape).background(track).clearAndSetSemantics {
                testTag = "game-score"
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
            }) {
            val progress = progress()
            val edge = size.width * progress
            if (progress > 0f) drawRect(fill, size = Size(edge, size.height))
            if (notebook && progress > 0f && progress < 1f) {
                drawLine(colors.outline, Offset(edge, 0f), Offset(edge, size.height), 1.dp.toPx())
            }
            if (labels == null) return@Canvas
            fun paint(color: Color) {
                drawText(labels.title, color, labels.left)
                drawText(labels.amount, color, labels.right)
            }
            if (notebook) paint(ink) else {
                clipRect(right = edge) { paint(colors.background) }
                clipRect(left = edge) { paint(ink) }
            }
        }
    }
}
