package com.example.citygame.ui.game

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.ui.graphics.drawscope.*
import com.example.citygame.ui.theme.hintBulbFill
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.zIndex
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import com.example.citygame.data.settings.AppThemeMode
import com.example.citygame.session.ScoreGainEvent
import com.example.citygame.ui.menu.MenuDesignTheme
import com.example.citygame.ui.theme.LocalAppTheme
import com.example.citygame.ui.theme.LocalCitiesSemanticColors

internal data class ScorePopupFrame(val id: String, val progress: Float, val alpha: Float,
    val scale: Float, val translationY: Float, val color: Color,
    val translationX: Float, val anchor: Rect, val textSize: IntSize, val fontSize: TextUnit, val changeX: Float)

internal fun scorePopupPosition(anchor: Rect, start: Float, textHeight: Int,
    maxLeft: Float, travel: Float, progress: Float) = Offset(
    start.coerceIn(0f, maxLeft.coerceAtLeast(0f)),
    anchor.center.y - textHeight / 2f + travel * progress,
)

/** A drawing-only sibling of the four measured sections. No input, focus, or scroll extent. */
@Composable
internal fun ScoreGainOverlay(events: List<ScoreGainEvent>, anchor: Rect,
    onFinished: (ScoreGainEvent) -> Unit, modifier: Modifier = Modifier,
    onFrame: ((ScorePopupFrame) -> Unit)? = null,
    scoreStyle: TextStyle = scoreTextStyle(MaterialTheme.typography.headlineSmall),
    target: Long = 6600, clocks: Map<String, Animatable<Float, androidx.compose.animation.core.AnimationVector1D>> = emptyMap(),
    visibleViewport: Rect = Rect.Zero) {
    val notebook = LocalAppTheme.current == AppThemeMode.Notebook
    val fill = if (notebook) hintBulbFill(LocalAppTheme.current) else MaterialTheme.colorScheme.onSurface
    val outline = MaterialTheme.colorScheme.outline
    BoxWithConstraints(modifier.clipToBounds().clearAndSetSemantics { }) {
        val right = if (visibleViewport.width > 0) visibleViewport.right else constraints.maxWidth.toFloat()
        events.forEach { event -> key(event.id) {
            val progress = clocks[event.id] ?: remember { Animatable(0f) }
            val low = scoreFraction(minOf(event.before, event.after), target)
            val high = scoreFraction(maxOf(event.before, event.after), target)
            if (event.points < 0 && high > low && anchor.width > 0) {
                Canvas(Modifier.matchParentSize().zIndex(-1f)) {
                    val p = progress.value
                    val y = anchor.top + 72.dp.toPx() * p * p
                    translate(anchor.left, y) {
                        clipRect(anchor.width * low, 0f, anchor.width * high, anchor.height) {
                            inset(0f, 0f, size.width - anchor.width, size.height - anchor.height) {
                                drawScoreFill(fill.copy(alpha = 1f - p), high, notebook, outline.copy(alpha = 1f - p))
                            }
                        }
                    }
                }
            }
            ScorePopupAnimation(event, anchor, onFinished, onFrame = onFrame,
                scoreStyle = scoreStyle, changeX = anchor.left + anchor.width * low,
                right = right, progress = progress)
        } }
    }
}

@Composable
private fun ScorePopupAnimation(event: ScoreGainEvent, anchor: Rect,
    onFinished: (ScoreGainEvent) -> Unit, modifier: Modifier = Modifier,
    onFrame: ((ScorePopupFrame) -> Unit)?, scoreStyle: TextStyle,
    changeX: Float, right: Float,
    progress: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>) {
    val finish by rememberUpdatedState(onFinished)
    val visible = anchor.width > 0 && anchor.height > 0
    val latestVisible by rememberUpdatedState(visible)
    val density = LocalDensity.current
    val rise = with(density) { 72.dp.toPx() }
    val popupStyle = scoreGainTextStyle(scoreStyle)
    var size by remember { mutableStateOf(IntSize.Zero) }
    // Animatable reads the current coroutine MotionDurationScale on every frame.
    val scale = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    LaunchedEffect(event.id, scale == 0f) {
        // Permit one placement pass for the initial anchor, never wait for a later IME change.
        withFrameNanos { }
        if (!latestVisible || scale == 0f) { finish(event); return@LaunchedEffect }
        try { progress.animateTo(1f, tween(1000, easing = LinearEasing)) }
        finally { finish(event) }
    }
    LaunchedEffect(visible) {
        if (!visible) {
            withFrameNanos { }
            if (!latestVisible) finish(event)
        }
    }
    if (!visible || scale == 0f) return
    val observer by rememberUpdatedState(onFrame)
    val color = if (event.points < 0) LocalCitiesSemanticColors.current.hintPenalty else LocalCitiesSemanticColors.current.scoreGain
    Text(event.label, modifier.onSizeChanged { size = it }.clearAndSetSemantics { }
        .graphicsLayer {
            val p = progress.value
            alpha = 1f - p
            scaleX = .9f + .15f * (p * 6f).coerceAtMost(1f)
            scaleY = scaleX
            transformOrigin = TransformOrigin(0f, .5f)
            val position = scorePopupPosition(anchor, changeX, size.height, right - size.width * scaleX, rise, p)
            translationX = position.x
            translationY = position.y
            observer?.invoke(ScorePopupFrame(event.id, p, alpha, scaleX, translationY, color,
                translationX, anchor, size, popupStyle.fontSize, changeX))
        }, color = color,
        style = popupStyle,
        maxLines = 1, softWrap = false)
}

@Preview(showBackground = true)
@Composable
private fun ScoreGainLightPreview() = ScoreGainPreview(AppThemeMode.Light)

@Preview(showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun ScoreGainDarkPreview() = ScoreGainPreview(AppThemeMode.Dark)

@Composable
private fun ScoreGainPreview(mode: AppThemeMode) {
    CompositionLocalProvider(LocalAppTheme provides mode) {
        MenuDesignTheme {
            ScoreGainOverlay(listOf(ScoreGainEvent("preview", 1, 50)), Rect(0f, 100f, 120f, 160f), {}, Modifier.size(280.dp, 180.dp))
        }
    }
}
