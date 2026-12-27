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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.ui.localization.gameStrings
import com.cosmicpickle.citychain.ui.theme.LocalCitiesSemanticColors
import com.cosmicpickle.citychain.domain.model.SurvivalState
import com.cosmicpickle.citychain.domain.model.BattleState
import com.cosmicpickle.citychain.domain.scoring.ScoreBooster
import java.text.BreakIterator
import java.util.Locale

private val CompactRowHeight = 30.dp
private val CompactTrackHeight = 4.dp
private val CompactSurvivalRowHeight = 24.dp
private val CompactSurvivalRingSize = 24.dp
private val CompactSurvivalRingGap = 4.dp
private val CompactSurvivalLivesWidth = CompactSurvivalHeartSize * 5 + SurvivalHeartSpacing * 4
private val CompactSurvivalRowOffset = CompactTrackHeight / 2 + SurvivalHeartsGap + CompactSurvivalHeartSize / 2
private val CompactBattleTopRowHeight = 20.dp
private val CompactBattleHeartsRowTop = CompactBattleTopRowHeight + CompactBattleBarHeight + SurvivalHeartsGap
private val CompactBattleContentHeight = CompactBattleHeartsRowTop + CompactSurvivalRowHeight
internal val BattleToolbarHeight = 72.dp
internal val LandscapeFeedbackToolbarHeight = CompactRowHeight * 2 + CompactTrackHeight
internal val SurvivalToolbarExtraHeight = CompactSurvivalRowHeight * 2 +
    maxOf(CompactTrackHeight + CompactSurvivalHeartSize + SurvivalHeartsGap, CompactSurvivalRingSize) -
    LandscapeFeedbackToolbarHeight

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
    survival: SurvivalState? = null,
    booster: ScoreBooster? = null,
    clock: () -> Long = System::nanoTime,
    urgentSeconds: Int = 10,
    onFeedbackOverflow: (Boolean) -> Unit = {}) {
    if (survival != null && feedback != null) {
        CompactSurvivalSummary(city, score, goal, progress, action, feedback, applyHint, announceFeedback,
            survival, booster, clock, urgentSeconds, onFeedbackOverflow)
        return
    }
    val withFeedback = feedback != null
    val rowHeight = if (survival == null) CompactRowHeight else CompactSurvivalRowHeight
    Column(Modifier.fillMaxWidth().testTag("landscape-summary"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (withFeedback) 0.dp else 3.dp)) {
        if (action == null) {
            CompactHistoryCity(city, Modifier.then(if (withFeedback) Modifier.height(rowHeight) else Modifier))
        } else {
            ActionHistoryRow(0, action.event, Modifier.height(rowHeight), compact = true)
        }
        if (survival == null) {
            ScoreBar(score, goal, progress, Modifier, trackHeight = if (withFeedback) CompactTrackHeight else 8.dp)
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Column(Modifier.weight(1f)) {
                    ScoreBar(score, goal, progress, Modifier, trackHeight = CompactTrackHeight)
                    Spacer(Modifier.height(SurvivalHeartsGap))
                    SurvivalHearts(survival, compact = true)
                }
                booster?.let {
                    val style = MaterialTheme.typography.titleMedium.copy(fontSize = 28.sp, lineHeight = 29.sp)
                    BoosterRing(it, clock, style, Modifier.size(CompactSurvivalRingSize), urgentSeconds)
                }
            }
        }
        if (feedback != null) {
            CompactFeedback(feedback, applyHint, announceFeedback, onFeedbackOverflow, rowHeight)
        }
    }
}

@Composable
private fun CompactSurvivalSummary(city: PlayedCity, score: Long, goal: Long, progress: () -> Float,
    action: PlayedHistoryAction?, feedback: String, applyHint: (() -> Unit)?, announceFeedback: Boolean,
    survival: SurvivalState, booster: ScoreBooster?, clock: () -> Long, urgentSeconds: Int,
    onFeedbackOverflow: (Boolean) -> Unit) {
    val ringReserve = CompactSurvivalRingSize + CompactSurvivalRingGap
    val entryHeight = CompactSurvivalRowOffset * 2 - CompactTrackHeight
    val contentHeight = CompactSurvivalRowOffset * 2 + CompactSurvivalRowHeight
    Box(Modifier.fillMaxWidth().height(contentHeight).testTag("landscape-summary")) {
        Box(Modifier.align(Alignment.CenterStart).offset(y = -CompactSurvivalRowOffset)
            .fillMaxWidth().padding(end = ringReserve).height(entryHeight).testTag("landscape-summary-entry"),
            contentAlignment = Alignment.Center) {
            if (action == null) CompactHistoryCity(city, Modifier.fillMaxHeight())
            else ActionHistoryRow(0, action.event, Modifier.fillMaxHeight(), compact = true)
        }
        Box(Modifier.align(Alignment.CenterStart).fillMaxWidth().padding(end = ringReserve)) {
            ScoreBar(score, goal, progress, Modifier, trackHeight = CompactTrackHeight)
        }
        Row(Modifier.align(Alignment.CenterStart).offset(y = CompactSurvivalRowOffset)
            .fillMaxWidth().padding(end = ringReserve).height(CompactSurvivalRowHeight),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(CompactSurvivalLivesWidth).testTag("survival-lives-reserved"),
                contentAlignment = Alignment.CenterStart) {
                SurvivalHearts(survival, compact = true)
            }
            Spacer(Modifier.width(CompactSurvivalRingGap))
            CompactFeedback(feedback, applyHint, announceFeedback, onFeedbackOverflow, CompactSurvivalRowHeight,
                Modifier.weight(1f), CompactSurvivalHeartSize)
            Spacer(Modifier.width(CompactSurvivalLivesWidth + CompactSurvivalRingGap))
        }
        booster?.let {
            val style = MaterialTheme.typography.titleMedium.copy(fontSize = 28.sp, lineHeight = 29.sp)
            BoosterRing(it, clock, style, Modifier.align(Alignment.CenterEnd).size(CompactSurvivalRingSize), urgentSeconds)
        }
    }
}

@Composable
internal fun CompactBattleSummary(city: PlayedCity, action: PlayedHistoryAction?, battle: BattleState,
    survival: SurvivalState, score: Long, progress: () -> Float, feedback: String,
    applyHint: (() -> Unit)?, announceFeedback: Boolean, booster: ScoreBooster?, clock: () -> Long,
    urgentSeconds: Int, onFeedbackOverflow: (Boolean) -> Unit) {
    val ringReserve = CompactSurvivalRingSize + CompactSurvivalRingGap
    val trackCenter = CompactBattleTopRowHeight + CompactBattleBarHeight / 2
    val messageCenterInset = CompactSurvivalLivesWidth + CompactSurvivalRingGap
    Box(Modifier.fillMaxWidth().height(BattleToolbarHeight).testTag("landscape-summary")
        .padding(vertical = (BattleToolbarHeight - CompactBattleContentHeight) / 2)) {
        Row(Modifier.fillMaxWidth().padding(end = ringReserve).height(CompactBattleTopRowHeight),
            verticalAlignment = Alignment.CenterVertically) {
            BattleScoreText(score, Modifier.weight(.26f).fillMaxHeight(), compact = true)
            Box(Modifier.weight(.48f).fillMaxHeight().testTag("landscape-summary-entry"), contentAlignment = Alignment.Center) {
                if (action == null) CompactHistoryCity(city, Modifier.fillMaxHeight())
                else ActionHistoryRow(0, action.event, Modifier.fillMaxHeight(), compact = true)
            }
            BattleAttackTitle(battle, Modifier.weight(.26f), compact = true)
        }
        BattleHealthBar(battle, progress, Modifier.offset(y = CompactBattleTopRowHeight)
            .fillMaxWidth().padding(end = ringReserve), compact = true)
        Row(Modifier.offset(y = CompactBattleHeartsRowTop).fillMaxWidth().padding(end = ringReserve)
            .height(CompactSurvivalRowHeight), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(CompactSurvivalLivesWidth).testTag("survival-lives-reserved"), contentAlignment = Alignment.CenterStart) {
                SurvivalHearts(survival, compact = true)
            }
            Spacer(Modifier.width(CompactSurvivalRingGap))
            CompactFeedback(feedback, applyHint, announceFeedback, onFeedbackOverflow, CompactSurvivalRowHeight,
                Modifier.weight(1f), CompactSurvivalHeartSize,
                centerInset = messageCenterInset)
        }
        booster?.let {
            val style = MaterialTheme.typography.titleMedium.copy(fontSize = 28.sp, lineHeight = 29.sp)
            BoosterRing(it, clock, style, Modifier.align(Alignment.TopEnd)
                .offset(y = trackCenter - CompactSurvivalRingSize / 2).size(CompactSurvivalRingSize), urgentSeconds)
        }
    }
}

@Composable
private fun CompactFeedback(text: String, applyHint: (() -> Unit)?, announce: Boolean, onOverflow: (Boolean) -> Unit,
    rowHeight: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier,
    visualHeight: Dp = rowHeight, centerInset: Dp = 0.dp) {
    val configuration = LocalViewConfiguration.current
    val compactConfiguration = remember(configuration, rowHeight) {
        object : ViewConfiguration by configuration {
            override val minimumTouchTargetSize = DpSize(configuration.minimumTouchTargetSize.width, rowHeight)
        }
    }
    val click = if (applyHint == null) Modifier else Modifier.clickable(
        role = Role.Button, onClickLabel = gameStrings().text(R.string.apply_hint), onClick = applyHint,
    )
    val insetPx = with(LocalDensity.current) { centerInset.roundToPx() }
    val messageAlignment = if (insetPx == 0) Alignment.Center else Alignment { content, parent, _ ->
        // Keep short messages under the city. Longer text can use the space on the right.
        IntOffset(((parent.width - content.width - insetPx) / 2).coerceAtLeast(0),
            (parent.height - content.height) / 2)
    }
    CompositionLocalProvider(LocalViewConfiguration provides compactConfiguration) {
        Box(modifier.fillMaxWidth().height(rowHeight)
            .testTag(if (applyHint == null) "game-message" else "game-hint")
            .then(if (announce && text.isNotEmpty()) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier)
            .then(click), contentAlignment = messageAlignment) {
            if (text.isNotEmpty()) {
                val base = MaterialTheme.typography.bodyMedium
                val density = LocalDensity.current
                val style = with(density) {
                    val scale = ((visualHeight - 2.dp).toPx() / base.lineHeight.toPx()).coerceAtMost(1f)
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
