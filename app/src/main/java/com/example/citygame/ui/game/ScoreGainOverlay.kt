package com.example.citygame.ui.game

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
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
    val translationX: Float, val anchor: Rect, val textSize: IntSize, val fontSize: TextUnit, val numberRight: Float)

internal fun scorePopupPosition(anchor: Rect, numberRight: Float, textHeight: Int,
    gap: Float, rise: Float, progress: Float) = Offset(
    numberRight + gap,
    anchor.center.y - textHeight / 2f - rise * LinearOutSlowInEasing.transform(progress),
)

/** A drawing-only sibling of the four measured sections. No input, focus, or scroll extent. */
@Composable
internal fun ScoreGainOverlay(events: List<ScoreGainEvent>, anchor: Rect,
    onFinished: (ScoreGainEvent) -> Unit, modifier: Modifier = Modifier,
    onFrame: ((ScorePopupFrame) -> Unit)? = null,
    scoreStyle: TextStyle = scoreTextStyle(MaterialTheme.typography.headlineSmall),
    numberRight: Float = anchor.right,
    visibleViewport: Rect = Rect.Zero) {
    Box(modifier.clipToBounds().clearAndSetSemantics { }) {
        events.forEach { event -> key(event.id) {
            // With a landscape IME the input may occupy the entire viewport.
            // Keep a newly purchased hint's debit visible even when the score is scrolled out.
            val detached = event.points < 0 && (anchor.width <= 0f || anchor.height <= 0f)
            ScorePopupAnimation(event, if (detached) visibleViewport else anchor, onFinished, onFrame = onFrame,
                scoreStyle = scoreStyle, numberRight = if (detached) visibleViewport.center.x else numberRight,
                keepInside = if (detached) visibleViewport else null)
        } }
    }
}

@Composable
internal fun ScorePopupAnimation(event: ScoreGainEvent, anchor: Rect,
    onFinished: (ScoreGainEvent) -> Unit, modifier: Modifier = Modifier,
    onFrame: ((ScorePopupFrame) -> Unit)? = null,
    scoreStyle: TextStyle = scoreTextStyle(MaterialTheme.typography.headlineSmall),
    numberRight: Float = anchor.right, keepInside: Rect? = null) {
    val progress = remember(event.id) { Animatable(0f) }
    val finish by rememberUpdatedState(onFinished)
    val visible = anchor.width > 0 && anchor.height > 0
    val latestVisible by rememberUpdatedState(visible)
    val density = LocalDensity.current
    val rise = with(density) { 72.dp.toPx() }
    val gap = with(density) { 8.dp.toPx() }
    val popupStyle = scoreGainTextStyle(scoreStyle)
    var size by remember { mutableStateOf(IntSize.Zero) }
    // Animatable reads the current coroutine MotionDurationScale on every frame.
    val scale = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    LaunchedEffect(event.id, scale == 0f) {
        // Permit one placement pass for the initial anchor, never wait for a later IME change.
        withFrameNanos { }
        if (!latestVisible || scale == 0f) { finish(event); return@LaunchedEffect }
        try { progress.animateTo(1f, tween(900, easing = LinearEasing)) }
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
            val travel = keepInside?.let { minOf(rise, ((it.height - size.height) / 2f).coerceAtLeast(0f)) } ?: rise
            val position = scorePopupPosition(anchor, numberRight, size.height, gap, travel, p)
            alpha = 1f - p
            scaleX = .9f + .15f * (p * 6f).coerceAtMost(1f)
            scaleY = scaleX
            transformOrigin = TransformOrigin(0f, .5f)
            translationX = keepInside?.let { position.x.coerceIn(0f, (it.width - size.width * scaleX).coerceAtLeast(0f)) } ?: position.x
            translationY = position.y
            observer?.invoke(ScorePopupFrame(event.id, p, alpha, scaleX, translationY, color,
                translationX, anchor, size, popupStyle.fontSize, numberRight))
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
