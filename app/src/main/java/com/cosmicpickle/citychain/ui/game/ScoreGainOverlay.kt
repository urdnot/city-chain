package com.cosmicpickle.citychain.ui.game

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.layout.*
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.integerResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import com.cosmicpickle.citychain.R
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.TextUnit
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.session.ScoreGainEvent
import com.cosmicpickle.citychain.ui.menu.MenuDesignTheme
import com.cosmicpickle.citychain.ui.theme.LocalAppTheme
import com.cosmicpickle.citychain.ui.theme.LocalCitiesSemanticColors

internal data class ScorePopupFrame(val id: String, val progress: Float, val alpha: Float,
    val scale: Float, val translationY: Float, val color: Color,
    val translationX: Float, val inputTop: Float, val spriteSize: IntSize, val fontSize: TextUnit)

@Composable
internal fun ScoreGainOverlay(
    events: List<ScoreGainEvent>, inputTop: () -> Float?, onFinished: (ScoreGainEvent) -> Unit,
    modifier: Modifier, shortSide: Dp, onFrame: ((ScorePopupFrame) -> Unit)? = null,
) {
    if (events.isEmpty()) return
    val rules = ScoreSpriteRules(integerResource(R.integer.score_sprite_percent),
        dimensionResource(R.dimen.score_sprite_min), dimensionResource(R.dimen.score_sprite_max),
        integerResource(R.integer.score_sprite_font_percent), integerResource(R.integer.score_sprite_min_sp),
        integerResource(R.integer.score_sprite_max_sp))
    val size = rules.size(shortSide)
    BoxWithConstraints(modifier.clipToBounds().clearAndSetSemantics { }) {
        val height = constraints.maxHeight
        val visible by remember(inputTop, height) {
            derivedStateOf { inputTop()?.let { it >= 0f && it < height } == true }
        }
        events.forEach { event -> key(event.id) {
            ScorePopupAnimation(event, inputTop, visible, size, rules.font(size), onFinished, onFrame)
        } }
    }
}

@Composable
private fun ScorePopupAnimation(
    event: ScoreGainEvent, inputTop: () -> Float?, visible: Boolean, base: Dp, font: TextUnit,
    onFinished: (ScoreGainEvent) -> Unit, onFrame: ((ScorePopupFrame) -> Unit)?,
) {
    val progress = remember(event.id) { Animatable(0f) }
    val finish by rememberUpdatedState(onFinished)
    val duration = integerResource(R.integer.score_sprite_duration_ms)
    val disabled = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor == 0f
    // Allow one placement pass. A hidden field must never replay a stale event.
    LaunchedEffect(event.id, disabled, visible) {
        withFrameNanos { }
        if (visible && !disabled) {
            val remaining = (duration * (1f - progress.value)).toInt()
            progress.animateTo(1f, tween(remaining, easing = LinearEasing))
        }
        finish(event)
    }
    if (!visible || disabled) return
    val travel = with(LocalDensity.current) { dimensionResource(R.dimen.score_sprite_travel).toPx() }
    val padding = dimensionResource(R.dimen.score_sprite_padding)
    val colors = LocalCitiesSemanticColors.current
    val color = if (event.points < 0) colors.hintPenalty else colors.scoreGain
    val style = MaterialTheme.typography.headlineSmall.copy(
        fontSize = font, lineHeight = TextUnit.Unspecified, fontWeight = FontWeight.Bold)
    // Both layers use the same pulse and width budget.
    Layout(content = {
        val labels = if (event.battleDoubled) listOf(event.label to color, "x2" to colors.scoreDouble)
            else listOf(event.label to color)
        for ((label, tint) in labels) {
            Box(Modifier.sizeIn(minWidth = base, minHeight = base).padding(padding),
                contentAlignment = Alignment.BottomCenter) {
                Text(label, Modifier.clearAndSetSemantics { }, color = tint,
                    style = style, maxLines = 1, softWrap = false)
            }
        }
    }) { children, constraints ->
        val sprites = children.map { it.measure(Constraints()) }
        val gap = if (event.battleDoubled) 4.dp.roundToPx() else 0
        val groupWidth = sprites.sumOf { it.width } + gap
        val width = constraints.maxWidth
        layout(width, constraints.maxHeight) {
            sprites.forEachIndexed { index, sprite ->
                val multiplier = index == 1
                val measured = IntSize(sprite.width, sprite.height)
                val centreOffset = when {
                    !event.battleDoubled -> 0f
                    multiplier -> (sprites[0].width + gap) / 2f
                    else -> -(sprites[1].width + gap) / 2f
                }
                sprite.placeWithLayer(0, 0) {
                    // Read placement in the layer so a scroll need not recompose the game.
                    val top = inputTop() ?: run { alpha = 0f; return@placeWithLayer }
                    val clock = progress.value
                    val p = if (multiplier) (clock * 2f).coerceAtMost(1f) else clock
                    val origin = spritePosition(width, top, measured, travel, p)
                    transformOrigin = TransformOrigin(.5f, 1f)
                    scaleX = spriteScale(groupWidth, width, clock)
                    scaleY = scaleX
                    alpha = 1f - p
                    translationX = origin.x + centreOffset * scaleX
                    translationY = origin.y
                    val id = if (multiplier) "${event.id}:x2" else event.id
                    onFrame?.invoke(ScorePopupFrame(id, p, alpha, scaleX, translationY,
                        if (multiplier) colors.scoreDouble else color, translationX, top, measured, font))
                }
            }
        }
    }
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
            ScoreGainOverlay(listOf(ScoreGainEvent("preview", 1, 50)), { 160f }, {}, Modifier.size(280.dp, 180.dp), 180.dp)
        }
    }
}
