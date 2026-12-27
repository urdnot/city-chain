package com.cosmicpickle.citychain.ui.game

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.domain.scoring.ScoreBooster
import com.cosmicpickle.citychain.ui.localization.gameStrings
import com.cosmicpickle.citychain.ui.theme.LocalAppTheme
import com.cosmicpickle.citychain.ui.theme.LocalCitiesSemanticColors
import com.cosmicpickle.citychain.ui.theme.scoreTrackColor
import com.cosmicpickle.citychain.ui.theme.survivalRed
import kotlin.math.hypot

internal const val SurvivalHeartbeatPeak = 1.76f
internal const val SurvivalHeartbeatDurationMs = 180

@Composable
internal fun BoosterRing(
    booster: ScoreBooster,
    clock: () -> Long,
    style: TextStyle,
    modifier: Modifier = Modifier,
    urgentSeconds: Int = 10,
) {
    val owner = LocalLifecycleOwner.current
    val now = remember(booster, clock) { mutableLongStateOf(clock()) }
    val animate = (rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f) > 0f
    var level by remember(booster, now) { mutableIntStateOf(booster.level(now.longValue)) }
    LaunchedEffect(owner, booster, clock, animate) {
        // The reserve runs on real elapsed time, independently of Compose transition playback.
        val frames = checkNotNull(AndroidUiDispatcher.Main[MonotonicFrameClock])
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            do {
                val at = clock()
                now.longValue = at
                level = booster.level(at)
                if (!booster.needsFrame(at)) break
                frames.withFrameNanos { }
            } while (true)
        }
    }
    val seconds = booster.seconds(now.longValue)
    val description = if (seconds == null) gameStrings().text(R.string.booster_description, level)
        else gameStrings().text(R.string.survival_seconds, seconds)
    val ink = MaterialTheme.colorScheme.onSurface
    val track = MaterialTheme.colorScheme.scoreTrackColor(LocalAppTheme.current)
    val arc = LocalCitiesSemanticColors.current.historyLetter
    val urgent = seconds != null && seconds in 1 until urgentSeconds
    val urgentColor = survivalRed(LocalAppTheme.current)
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val labels = remember(measurer, density, style, ink, booster.rules) {
        val factor = if (booster.rules.maximum < 10) .42f else .30f
        val labelStyle = style.copy(color = ink, fontSize = style.fontSize * factor, lineHeight = style.lineHeight * factor)
        (1..booster.rules.maximum).map { measurer.measure("×$it", labelStyle, softWrap = false) }
    }
    val stroke = remember(style, density) { Stroke(with(density) { style.lineHeight.toPx() * .08f }) }
    val pulse = remember { Animatable(1f) }
    var previousSeconds by remember { mutableStateOf(seconds) }
    LaunchedEffect(seconds, animate, booster.running, urgent) {
        val previous = previousSeconds
        previousSeconds = seconds
        if (animate && booster.running && urgent && previous != null && seconds < previous) {
            pulse.snapTo(SurvivalHeartbeatPeak)
            pulse.animateTo(1f, tween(SurvivalHeartbeatDurationMs))
        } else pulse.snapTo(1f)
    }
    var ringSize by remember { mutableStateOf(IntSize.Zero) }
    val countdownText = seconds?.toString()
    val countdownPaint = if (countdownText == null) null else {
        val font = LocalFontFamilyResolver.current.resolve(style.fontFamily, style.fontWeight ?: FontWeight.Normal,
            style.fontStyle ?: FontStyle.Normal, style.fontSynthesis ?: FontSynthesis.All).value as Typeface
        val textSizePx = with(density) { (style.fontSize * .42f).toPx() }
        val countdownDigits = countdownText.length
        val countdownColor = (if (urgent) urgentColor else ink).toArgb()
        val peak = if (urgent) SurvivalHeartbeatPeak else 1f
        remember(ringSize, stroke, font, textSizePx, countdownDigits, countdownColor, peak) {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = font
                textSize = textSizePx
                color = countdownColor
                if (ringSize != IntSize.Zero) {
                    val bounds = ('0'..'9').map { digit ->
                        val sample = digit.toString().repeat(countdownDigits)
                        Rect().also { getTextBounds(sample, 0, sample.length, it) }
                    }
                    val largest = hypot(bounds.maxOf { it.width() }.toFloat(), bounds.maxOf { it.height() }.toFloat())
                    val inner = (minOf(ringSize.width, ringSize.height) - 2 * stroke.width - 2f).coerceAtLeast(1f)
                    textSize *= (inner / (largest * peak)).coerceAtMost(1f)
                }
            }
        }
    }
    val countdownInk = remember(countdownText, countdownPaint) {
        if (countdownText == null || countdownPaint == null) null else Rect().also {
            countdownPaint.getTextBounds(countdownText, 0, countdownText.length, it)
        }
    }
    Canvas(modifier.onSizeChanged { ringSize = it }.testTag("score-booster").semantics { contentDescription = description }) {
        val reserve = when {
            seconds != null -> booster.visualTarget(now.longValue)
            booster.survival && animate -> booster.visual(now.longValue).coerceAtLeast(booster.rules.survivalReserve + .001)
            else -> if (animate) booster.visual(now.longValue) else booster.visualTarget(now.longValue)
        }
        val inset = stroke.width / 2
        val diameter = size.minDimension - stroke.width
        drawCircle(track, diameter / 2, style = stroke)
        drawArc(if (urgent) urgentColor else arc, -90f, 360f * booster.fraction(reserve), false,
            Offset(inset, inset), Size(diameter, diameter), style = stroke)
        if (countdownText != null && countdownPaint != null && countdownInk != null) {
            scale(if (urgent && booster.running && animate) pulse.value else 1f, pivot = center) {
                drawContext.canvas.nativeCanvas.drawText(countdownText,
                    center.x - countdownInk.exactCenterX(), center.y - countdownInk.exactCenterY(), countdownPaint)
            }
        } else {
            val visualLevel = booster.visualLevel(reserve)
            val label = labels[(if (booster.survival) visualLevel.coerceAtLeast(2) else visualLevel) - 1]
            drawText(label, topLeft = center - Offset(label.size.width / 2f, label.size.height / 2f))
        }
    }
}
