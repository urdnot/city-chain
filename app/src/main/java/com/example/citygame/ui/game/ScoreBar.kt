package com.example.citygame.ui.game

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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.example.citygame.R
import com.example.citygame.data.settings.AppThemeMode
import com.example.citygame.session.ScoreGainEvent
import com.example.citygame.ui.localization.gameStrings
import com.example.citygame.ui.theme.LocalAppTheme
import com.example.citygame.ui.theme.hintBulbFill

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
internal fun ScoreBar(score: Long, target: Long, event: ScoreGainEvent?, modifier: Modifier,
    measure: (Int, Density) -> BarLabels) {
    val mode = LocalAppTheme.current
    val notebook = mode == AppThemeMode.Notebook
    val colors = MaterialTheme.colorScheme
    val ink = colors.onSurface
    val fill = if (notebook) hintBulbFill(mode) else ink
    val track = if (notebook) colors.outlineVariant else ink.copy(alpha = .18f).compositeOver(colors.background)
    val corner = if (notebook) 12.dp else 0.dp
    val shape = if (notebook) RoundedCornerShape(corner) else RectangleShape
    val fraction = scoreFraction(score, target)
    val description = gameStrings().text(R.string.score_bar_description, groupedScore(score), groupedScore(target))
    val motion = remember(event?.sessionId, target) {
        Animatable(event?.let { scoreFraction(it.before, target) } ?: fraction)
    }
    val disabled = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor == 0f
    LaunchedEffect(event?.id, fraction, motion, disabled) {
        if (event == null || disabled) motion.snapTo(fraction)
        else motion.animateTo(fraction, tween(400, easing = FastOutSlowInEasing))
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val labels = measure(constraints.maxWidth, density)
        val border = if (notebook) Modifier.border(1.dp, colors.outline, shape) else Modifier
        Canvas(modifier.fillMaxWidth().height(with(density) { labels.height.toDp() })
            .then(border).clip(shape).background(track).clearAndSetSemantics {
                testTag = "game-score"
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
            }) {
            val progress = if (event == null || disabled) fraction else motion.value
            drawScoreFill(fill, progress, colors.outline, corner.toPx())
            fun paint(color: Color) {
                drawText(labels.title, color, labels.left)
                drawText(labels.amount, color, labels.right)
            }
            if (notebook) paint(ink) else {
                val edge = size.width * progress
                clipRect(right = edge) { paint(colors.background) }
                clipRect(left = edge) { paint(ink) }
            }
        }
    }
}

private fun DrawScope.drawScoreFill(color: Color, fraction: Float, edge: Color, maxRadius: Float) {
    val width = size.width * fraction
    if (width <= 0f) return
    val radius = minOf(width / 2f, size.height / 2f, maxRadius)
    val filled = Size(width, size.height)
    drawRoundRect(color, size = filled, cornerRadius = CornerRadius(radius))
    // Yellow and pale blue have similar luminance. Trace only the moving end cap.
    if (radius > 0f && fraction < 1f) {
        clipRect(left = width - radius) {
            drawRoundRect(edge, size = filled, cornerRadius = CornerRadius(radius), style = Stroke(1.dp.toPx()))
        }
    }
}
