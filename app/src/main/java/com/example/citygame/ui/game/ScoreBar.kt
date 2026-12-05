package com.example.citygame.ui.game

import androidx.compose.foundation.Canvas
import com.example.citygame.session.ScoreGainEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.citygame.R
import com.example.citygame.data.settings.AppThemeMode
import com.example.citygame.ui.localization.gameStrings
import com.example.citygame.ui.theme.LocalAppTheme
import com.example.citygame.ui.theme.hintBulbFill

internal fun scoreFraction(score: Long, target: Long): Float {
    require(target > 0)
    return (score.coerceIn(0L, target).toDouble() / target).toFloat()
}

internal fun groupedScore(value: Long) =
    value.toString().reversed().chunked(3).joinToString("\u00a0").reversed()

internal fun gainFillProgress(time: Float) = ((time - .1f) / .4f).coerceIn(0f, 1f)
internal fun gainPreviewAlpha(time: Float) = .35f * (time / .1f).coerceIn(0f, 1f)

@Composable
internal fun scoreBarStyle() = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 22.sp)

@Composable
internal fun ScoreBar(score: Long, target: Long, modifier: Modifier = Modifier,
    gain: ScoreGainEvent? = null, progress: () -> Float = { 1f }, trackModifier: Modifier = Modifier) {
    val strings = gameStrings()
    val mode = LocalAppTheme.current
    val notebook = mode == AppThemeMode.Notebook
    val colors = MaterialTheme.colorScheme
    val ink = colors.onSurface
    val fill = if (notebook) hintBulbFill(mode) else ink
    val track = if (notebook) colors.outlineVariant else ink.copy(alpha = .18f).compositeOver(colors.background)
    val shape = if (notebook) RoundedCornerShape(50) else RectangleShape
    val value = remember(score) { groupedScore(score) }
    val goal = remember(target) { groupedScore(target) }
    val fraction = scoreFraction(score, target)
    val description = strings.text(R.string.score_bar_description, value, goal)
    val style = scoreBarStyle()
    Column(modifier.fillMaxWidth().clearAndSetSemantics {
        testTag = "game-score"
        contentDescription = description
        progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
    }) {
        Layout(content = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_score_chart), null, Modifier.size(22.dp), tint = ink)
                Spacer(Modifier.width(8.dp))
                Text(strings.text(R.string.score_bar_title), style = style, color = ink)
            }
            Text("$value / $goal", style = style, color = ink, textAlign = TextAlign.End,
                modifier = Modifier.background(track.copy(alpha = if (notebook) .5f else 1f),
                    if (notebook) RoundedCornerShape(10.dp) else RectangleShape)
                    .padding(horizontal = 10.dp, vertical = 3.dp))
        }) { children, constraints ->
            val loose = constraints.copy(minWidth = 0, minHeight = 0)
            val title = children[0].measure(loose)
            val amount = children[1].measure(loose)
            val stack = title.width + 8.dp.roundToPx() + amount.width > constraints.maxWidth
            val height = if (stack) title.height + 4.dp.roundToPx() + amount.height else maxOf(title.height, amount.height)
            layout(constraints.maxWidth, height) {
                title.placeRelative(0, if (stack) 0 else (height - title.height) / 2)
                amount.placeRelative(constraints.maxWidth - amount.width, if (stack) height - amount.height else (height - amount.height) / 2)
            }
        }
        Spacer(Modifier.height(8.dp))
        val outline = if (notebook) Modifier.border(1.dp, colors.outline, shape) else Modifier
        Canvas(trackModifier.fillMaxWidth().height(18.dp).then(outline).clip(shape).background(track)) {
            val start = if (gain != null && gain.points > 0 && gain.after == score)
                scoreFraction(gain.before, target) else fraction
            val time = progress()
            val solid = start + (fraction - start) * gainFillProgress(time)
            if (solid < fraction) drawScoreFill(fill.copy(alpha = gainPreviewAlpha(time)), fraction, notebook)
            drawScoreFill(fill, solid, notebook, colors.outline)
        }
    }
}

internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawScoreFill(
    color: androidx.compose.ui.graphics.Color, fraction: Float, rounded: Boolean,
    edge: androidx.compose.ui.graphics.Color? = null,
) {
    val width = size.width * fraction
    if (width <= 0f) return
    val radius = if (rounded) minOf(width, size.height) / 2f else 0f
    drawRoundRect(color, size = androidx.compose.ui.geometry.Size(width, size.height),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius))
    // Yellow and pale blue have similar luminance. Trace only the moving end cap.
    if (rounded && edge != null && fraction < 1f) {
        clipRect(left = width - radius) {
            drawRoundRect(edge, size = androidx.compose.ui.geometry.Size(width, size.height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius), style = Stroke(1.dp.toPx()))
        }
    }
}
