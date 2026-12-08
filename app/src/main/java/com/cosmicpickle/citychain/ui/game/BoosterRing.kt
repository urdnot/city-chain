package com.cosmicpickle.citychain.ui.game

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.domain.scoring.ScoreBooster
import com.cosmicpickle.citychain.ui.localization.gameStrings
import com.cosmicpickle.citychain.ui.theme.LocalAppTheme
import com.cosmicpickle.citychain.ui.theme.LocalCitiesSemanticColors
import com.cosmicpickle.citychain.ui.theme.scoreTrackColor

@Composable
internal fun BoosterRing(
    booster: ScoreBooster,
    clock: () -> Long,
    style: TextStyle,
    modifier: Modifier = Modifier,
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
    val description = gameStrings().text(R.string.booster_description, level)
    val ink = MaterialTheme.colorScheme.onSurface
    val track = MaterialTheme.colorScheme.scoreTrackColor(LocalAppTheme.current)
    val arc = LocalCitiesSemanticColors.current.historyLetter
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val labels = remember(measurer, density, style, ink, booster.rules) {
        val factor = if (booster.rules.maximum < 10) .42f else .30f
        val labelStyle = style.copy(color = ink, fontSize = style.fontSize * factor, lineHeight = style.lineHeight * factor)
        (1..booster.rules.maximum).map { measurer.measure("×$it", labelStyle, softWrap = false) }
    }
    val stroke = remember(style, density) { Stroke(with(density) { style.lineHeight.toPx() * .08f }) }
    Canvas(modifier.testTag("score-booster").semantics { contentDescription = description }) {
        val reserve = if (animate) booster.visual(now.longValue) else booster.visualTarget(now.longValue)
        val label = labels[booster.rules.visualLevel(reserve) - 1]
        val inset = stroke.width / 2
        val diameter = size.minDimension - stroke.width
        drawCircle(track, diameter / 2, style = stroke)
        drawArc(arc, -90f, 360f * booster.rules.fraction(reserve), false,
            Offset(inset, inset), Size(diameter, diameter), style = stroke)
        drawText(label, topLeft = center - Offset(label.size.width / 2f, label.size.height / 2f))
    }
}
