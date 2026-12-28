package com.cosmicpickle.citychain.ui.scores

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.data.statistics.*
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.ui.awardCardColors
import com.cosmicpickle.citychain.ui.awardCardFrame
import com.cosmicpickle.citychain.ui.StartingRewardBadge
import com.cosmicpickle.citychain.ui.achievementState
import com.cosmicpickle.citychain.ui.localization.gameStrings
import java.text.NumberFormat
import java.util.Locale

internal val rankLabels = listOf(
    R.string.progress_rank_0, R.string.progress_rank_1, R.string.progress_rank_2, R.string.progress_rank_3,
    R.string.progress_rank_4, R.string.progress_rank_5, R.string.progress_rank_6, R.string.progress_rank_7,
    R.string.progress_rank_8, R.string.progress_rank_9, R.string.progress_rank_10,
)

@Composable
internal fun ProgressPage(
    read: StatisticsRead<PlayerProgress>,
    scroll: ScrollState,
    modifier: Modifier = Modifier,
) {
    val state by read.state.collectAsState()
    val resources = LocalContext.current.resources
    val rules = remember(resources) { ExperienceRules.from(resources) }
    val strings = gameStrings()
    val formatter = remember(strings.language) { NumberFormat.getIntegerInstance(Locale.forLanguageTag(strings.language.code)) }
    val player = state.value
    var selectedMode by rememberSaveable { mutableStateOf<Difficulty?>(null) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val level = player?.let { rules.at(it.totalXp) }
    val cards = remember(player?.achievements, player?.earnedOrder, level?.level) {
        player?.cards(requireNotNull(level).level).orEmpty()
    }
    Column(modifier.fillMaxSize().testTag("progress-page").verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ExperienceHeader(
            level,
            formatter,
            if (player == null && !state.failed) strings.text(R.string.progress_loading) else null,
        )
        Column(Modifier.fillMaxWidth()) {
            ModeCards(player, formatter, selectedMode.takeIf { expanded }) { difficulty ->
                expanded = !expanded || selectedMode != difficulty
                selectedMode = difficulty
            }
            if (player != null) {
                val mode = selectedMode ?: Difficulty.Easy
                val ink = MaterialTheme.colorScheme.onSurface
                AnimatedVisibility(expanded,
                    enter = expandVertically(tween(250), expandFrom = Alignment.Top),
                    exit = shrinkVertically(tween(200), shrinkTowards = Alignment.Top)) {
                    AnimatedContent(targetState = mode,
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp).testTag("mode-statistics-panel")
                            .border(1.dp, ink.copy(alpha = .5f), RoundedCornerShape(8.dp)),
                        transitionSpec = {
                            (fadeIn(tween(150)) togetherWith fadeOut(tween(150)))
                                .using(SizeTransform { _, _ -> tween(250) })
                        },
                        label = "mode statistics") { shown ->
                        ModeStatisticsDetails(shown, modeIcons[shown.ordinal], player.statisticsFor(shown), formatter,
                            if (shown == mode && expanded) Modifier else Modifier.clearAndSetSemantics {})
                    }
                }
            }
        }
        if (state.failed) {
            Text(strings.text(R.string.progress_read_failed))
            TextButton(onClick = read::retry, modifier = Modifier.testTag("progress-retry")) { Text(strings.text(R.string.retry)) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            cards.forEach { card -> key(card.definition.id) { AchievementRow(card, formatter) } }
        }
    }
}

@Composable
private fun ExperienceHeader(level: ExperienceLevel?, formatter: NumberFormat, loading: String?) {
    val strings = gameStrings()
    val ink = MaterialTheme.colorScheme.onSurface
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("progress-header").semantics {
        if (loading != null) stateDescription = loading
    }) {
        val emblemSize = (maxWidth * .28f).coerceIn(56.dp, 104.dp)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(painterResource(rankIcons[level?.rankIndex ?: 0]), null, Modifier.size(emblemSize), tint = ink)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(level?.let { strings.text(rankLabels[it.rankIndex]) } ?: "—", Modifier.testTag("progress-rank"),
                    style = MaterialTheme.typography.titleLarge)
                ExperienceLabels(level, formatter) {
                    Text(level?.let { strings.text(R.string.progress_level, it.level) } ?: "—",
                        Modifier.testTag("progress-level"), style = MaterialTheme.typography.bodyMedium)
                }
                ExperienceTrack(level?.fraction ?: 0f, level != null)
            }
        }
    }
}

private val modeCardGap = 8.dp
private val modeCardSidePadding = 5.dp
private val modeMedalGap = 4.dp
private val modeMedalSize = 17.dp
private const val MODE_MEDAL_FONT_GROWTH = .5f
private const val MODE_MEDAL_MAX_SCALE = 1.5f

private data class ModeCardText(val title: String, val count: String, val rate: String)

private data class ModeCardRows(
    val titleHeight: Dp,
    val countHeight: Dp,
    val rateHeight: Dp,
    val medalSize: Dp,
    val medalLineHeight: Dp,
    val countTopPadding: Dp,
)

@Composable
private fun ModeCards(player: PlayerProgress?, formatter: NumberFormat, selected: Difficulty?,
    onSelect: (Difficulty) -> Unit) {
    val strings = gameStrings()
    val labels = Difficulty.entries.map { difficulty ->
        val statistics = player?.statisticsFor(difficulty)
        val count = statistics?.let { "${formatter.format(it.wins)}/${formatter.format(it.starts)}" } ?: "—"
        val rate = statistics?.let { modePercent(it.wins, it.starts, formatter) }
        ModeCardText(strings.difficulty(difficulty), count,
            rate?.let { strings.text(R.string.mode_stats_card_percent, it) }.orEmpty())
    }
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val body = MaterialTheme.typography.bodyMedium
    val small = MaterialTheme.typography.bodySmall
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val rows = with(density) {
            val cardWidth = (maxWidth.roundToPx() - modeCardGap.roundToPx() * (labels.size - 1)) / labels.size
            val textWidth = (cardWidth - 2 * modeCardSidePadding.roundToPx()).coerceAtLeast(0)
            val scale = (1f + MODE_MEDAL_FONT_GROWTH * (fontScale - 1f)).coerceIn(1f, MODE_MEDAL_MAX_SCALE)
            val medal = minOf(modeMedalSize * scale, (textWidth / 3).toDp())
            val countWidth = (textWidth - medal.roundToPx() - modeMedalGap.roundToPx()).coerceAtLeast(0)
            val titleHeight = labels.maxOf {
                measurer.measure(it.title, body, constraints = Constraints(maxWidth = textWidth)).size.height
            }.toDp()
            val countHeight = labels.maxOf {
                measurer.measure(it.count, body, constraints = Constraints(maxWidth = countWidth)).size.height
            }.toDp()
            val rateHeight = labels.maxOf {
                measurer.measure(it.rate, small, constraints = Constraints(maxWidth = textWidth)).size.height
            }.toDp()
            val lineHeight = measurer.measure("0", body).size.height.toDp()
            val countTop = ((medal - lineHeight) / 2).coerceAtLeast(0.dp)
            ModeCardRows(titleHeight, maxOf(medal, countHeight + countTop), rateHeight,
                medal, maxOf(medal, lineHeight), countTop)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(modeCardGap)) {
            Difficulty.entries.forEachIndexed { index, difficulty ->
                ModeCard(labels[index], modeIcons[index], rows, player != null, selected == difficulty,
                    Modifier.weight(1f).testTag("progress-mode-$index")) { onSelect(difficulty) }
            }
        }
    }
}

@Composable
private fun ModeCard(text: ModeCardText, icon: Int, rows: ModeCardRows, enabled: Boolean, selected: Boolean,
    modifier: Modifier = Modifier, onClick: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    val shape = RoundedCornerShape(8.dp)
    val fill by animateColorAsState(ink.copy(alpha = if (selected) .11f else 0f), tween(150), label = "mode selection")
    val border by animateColorAsState(ink.copy(alpha = if (selected) .9f else .5f), tween(150), label = "mode border")
    Column(modifier.clip(shape).background(fill).border(1.dp, border, shape)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .semantics { this.selected = selected }
        .padding(horizontal = modeCardSidePadding, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.heightIn(min = rows.titleHeight), contentAlignment = Alignment.TopCenter) {
            Text(text.title, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        }
        Icon(painterResource(icon), null, Modifier.size(42.dp).testTag("progress-mode-icon"), tint = ink)
        Row(Modifier.heightIn(min = rows.countHeight),
            horizontalArrangement = Arrangement.spacedBy(modeMedalGap, Alignment.CenterHorizontally)) {
            Box(Modifier.height(rows.medalLineHeight), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_mode_medal), null,
                    Modifier.size(rows.medalSize).testTag("progress-mode-medal"), tint = ink)
            }
            Text(text.count,
                modifier = Modifier.weight(1f, fill = false).padding(top = rows.countTopPadding)
                    .testTag("progress-mode-count"),
                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        }
        Box(Modifier.heightIn(min = rows.rateHeight), contentAlignment = Alignment.TopCenter) {
            Text(text.rate, modifier = Modifier.testTag("progress-mode-rate"),
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AchievementRow(card: AchievementCard, formatter: NumberFormat) {
    val strings = gameStrings()
    val hidden = card.state == AchievementState.Hidden
    val earned = card.state == AchievementState.Earned
    val reward = card.definition.reward.takeIf { earned }
    val colors = awardCardColors()
    val ink = if (earned) colors.ink else MaterialTheme.colorScheme.onSurface
    val status = strings.text(when (card.state) {
        AchievementState.Earned -> R.string.progress_earned
        AchievementState.Started -> R.string.progress_started
        AchievementState.Hidden -> R.string.progress_hidden
    })
    Row(Modifier.fillMaxWidth().testTag("achievement-${card.definition.id}")
        .then(if (earned) Modifier.awardCardFrame(colors) else Modifier.achievementCardBorder(ink))
        .semantics(mergeDescendants = true) { stateDescription = strings.achievementState(status, reward) }.padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(painterResource(if (hidden) R.drawable.ic_achievement_locked else card.definition.icon),
            null, Modifier.size(57.2.dp).testTag("achievement-icon"), tint = ink)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            val definition = card.definition
            if (hidden) {
                Text(strings.text(R.string.ach_hidden), style = MaterialTheme.typography.bodyLarge)
                return@Column
            }
            Text(strings.text(definition.title), style = MaterialTheme.typography.titleMedium,
                color = ink, fontSize = 14.sp, lineHeight = 18.sp)
            val args = definition.arguments().map { formatter.format(it) }.toTypedArray()
            Text(strings.text(definition.description, *args), style = MaterialTheme.typography.bodyMedium,
                color = if (earned) colors.description else ink, fontSize = 12.sp, lineHeight = 16.sp)
            if (reward == null) card.fraction?.let { fraction ->
                Text(strings.text(R.string.ach_progress, formatter.format(card.visibleAmount),
                    formatter.format(definition.goal)), style = MaterialTheme.typography.labelLarge, color = ink)
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth(),
                    color = colors.fill, trackColor = colors.track)
            }
        }
        if (reward != null) StartingRewardBadge(reward, Modifier.align(Alignment.Top))
    }
}

internal val achievementCardShape = RoundedCornerShape(8.dp)

internal fun Modifier.achievementCardBorder(ink: Color): Modifier =
    border(1.dp, ink.copy(alpha = .45f), achievementCardShape)
