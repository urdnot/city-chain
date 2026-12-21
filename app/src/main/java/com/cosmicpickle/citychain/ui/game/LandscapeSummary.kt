package com.cosmicpickle.citychain.ui.game

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.ui.localization.gameStrings
import com.cosmicpickle.citychain.ui.theme.LocalCitiesSemanticColors
import java.text.BreakIterator
import java.util.Locale

private val CompactRowHeight = 30.dp
private val CompactTrackHeight = 4.dp
internal val LandscapeFeedbackToolbarHeight = CompactRowHeight * 2 + CompactTrackHeight

internal fun compactCityName(name: AnnotatedString, letterStart: Int,
    fits: (AnnotatedString) -> Boolean): AnnotatedString {
    if (fits(name)) return name
    val chars = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(name.text) }
    val tail = if (chars.isBoundary(letterStart)) letterStart else chars.preceding(letterStart)
    val first = chars.following(0)
    if (first < 1 || tail <= first) return name
    val suffix = name.subSequence(tail, name.length)
    fun shortened(end: Int) = name.subSequence(0, end) + AnnotatedString("...") + suffix
    var end = chars.preceding(tail)
    while (end > first && !fits(shortened(end))) end = chars.preceding(end)
    return shortened(end)
}

@Composable
internal fun LandscapeSummary(city: PlayedCity, score: Long, goal: Long, progress: () -> Float,
    action: PlayedHistoryAction? = null, feedback: String? = null, applyHint: (() -> Unit)? = null,
    announceFeedback: Boolean = true,
    onFeedbackOverflow: (Boolean) -> Unit = {}) {
    val withFeedback = feedback != null
    Column(Modifier.fillMaxWidth().testTag("landscape-summary"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (withFeedback) 0.dp else 3.dp)) {
        if (action == null) {
            CompactHistoryCity(city, Modifier.then(if (withFeedback) Modifier.height(CompactRowHeight) else Modifier))
        } else {
            ActionHistoryRow(0, action.event, Modifier.height(CompactRowHeight), compact = true)
        }
        ScoreBar(score, goal, progress, Modifier, trackHeight = if (withFeedback) CompactTrackHeight else 8.dp)
        if (feedback != null) {
            CompactFeedback(feedback, applyHint, announceFeedback, onFeedbackOverflow)
        }
    }
}

@Composable
private fun CompactFeedback(text: String, applyHint: (() -> Unit)?, announce: Boolean, onOverflow: (Boolean) -> Unit) {
    val configuration = LocalViewConfiguration.current
    val compactConfiguration = remember(configuration) {
        object : ViewConfiguration by configuration {
            override val minimumTouchTargetSize = DpSize(configuration.minimumTouchTargetSize.width, CompactRowHeight)
        }
    }
    val click = if (applyHint == null) Modifier else Modifier.clickable(
        role = Role.Button, onClickLabel = gameStrings().text(R.string.apply_hint), onClick = applyHint,
    )
    CompositionLocalProvider(LocalViewConfiguration provides compactConfiguration) {
        Box(Modifier.fillMaxWidth().height(CompactRowHeight)
            .testTag(if (applyHint == null) "game-message" else "game-hint")
            .then(if (announce && text.isNotEmpty()) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier)
            .then(click), contentAlignment = Alignment.Center) {
            if (text.isNotEmpty()) {
                val base = MaterialTheme.typography.bodyMedium
                val density = LocalDensity.current
                val style = with(density) {
                    val scale = (28.dp.toPx() / base.lineHeight.toPx()).coerceAtMost(1f)
                    base.copy(fontSize = base.fontSize * scale, lineHeight = base.lineHeight * scale)
                }
                Text(text, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    onTextLayout = { onOverflow(it.hasVisualOverflow || it.isLineEllipsized(0)) })
            }
        }
    }
}

@Composable
private fun CompactHistoryCity(city: PlayedCity, modifier: Modifier) {
    val density = LocalDensity.current
    val strings = gameStrings()
    val base = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 22.sp)
    val name = playedText(city, LocalCitiesSemanticColors.current.historyLetter)
    val measure = rememberTextMeasurer()
    val mark = if (city.status == null) 0.dp else 12.dp
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val labelWidth = (constraints.maxWidth -
            with(density) { (if (mark > 0.dp) mark + historyGap else 0.dp).roundToPx() }).coerceAtLeast(1)
        val labelHeight = constraints.maxHeight.coerceAtMost(with(density) { 40.dp.roundToPx() })
        val (shown, style) = remember(name, city.letterRange, base, labelWidth, labelHeight, density, measure) {
            fun fit(candidate: Float): AnnotatedString {
                val style = base.copy(fontSize = base.fontSize * candidate, lineHeight = base.lineHeight * candidate)
                return compactCityName(name, city.letterRange.startInclusive) { text ->
                    measure.measure(text, style, maxLines = 1, softWrap = false).size.width <= labelWidth
                }
            }
            fun fits(text: AnnotatedString, scale: Float) = measure.measure(text,
                base.copy(fontSize = base.fontSize * scale, lineHeight = base.lineHeight * scale),
                maxLines = 1, softWrap = false).size.let { it.width <= labelWidth && it.height <= labelHeight }
            var scale = 1f
            val compact = fit(scale)
            if (!fits(compact, scale)) {
                var low = .01f
                var high = 1f
                repeat(10) {
                    val mid = (low + high) / 2f
                    if (fits(fit(mid), mid)) low = mid else high = mid
                }
                scale = low
            }
            fit(scale) to base.copy(fontSize = base.fontSize * scale, lineHeight = base.lineHeight * scale)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(historyGap), verticalAlignment = Alignment.CenterVertically) {
            city.status?.let {
                val capital = it == CityStatus.Capital
                Icon(painterResource(if (capital) R.drawable.ic_capital else R.drawable.ic_regional_center),
                    strings.text(if (capital) R.string.history_capital else R.string.history_region),
                    Modifier.size(mark).testTag("landscape-summary-status"))
            }
            Text(shown, style = style, maxLines = 1, softWrap = false,
                modifier = Modifier.testTag("landscape-summary-city").clearAndSetSemantics {
                    text = AnnotatedString(city.playedName)
                })
        }
    }
}
