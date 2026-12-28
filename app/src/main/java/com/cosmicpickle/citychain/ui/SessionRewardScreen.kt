package com.cosmicpickle.citychain.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.data.statistics.*
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.ui.completion.DialogAction
import com.cosmicpickle.citychain.ui.localization.gameStrings
import com.cosmicpickle.citychain.ui.menu.MainMenuContent
import com.cosmicpickle.citychain.ui.menu.MenuDesignTheme
import com.cosmicpickle.citychain.ui.scores.ExperienceTrack
import com.cosmicpickle.citychain.ui.scores.ExperienceLabels
import com.cosmicpickle.citychain.ui.scores.achievementCardBorder
import com.cosmicpickle.citychain.ui.scores.achievementCardShape
import com.cosmicpickle.citychain.ui.scores.rankLabels
import com.cosmicpickle.citychain.ui.theme.LocalThemeToggle
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.flow.first

@Composable
internal fun SessionRewardScreen(
    result: SessionResults,
    difficulty: Difficulty,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
) {
    val strings = gameStrings()
    val resources = LocalContext.current.resources
    val rules = remember(resources) { SessionXpRules.from(resources) }
    val newAchievements = remember(result.newAchievementIds) {
        achievementCatalog.filter { it.id in result.newAchievementIds }
    }
    val (frame, skip, stop) = rememberRewardPresentation(result, newAchievements.size, rules.levels, animate)
    val themeToggle = LocalThemeToggle.current
    val skipLabel = strings.text(R.string.results_skip)
    val skipInteraction = if (!frame.dealingCards) Modifier else Modifier.semantics {
        customActions = listOf(CustomAccessibilityAction(skipLabel) { skip(); true })
    }.pointerInput(skip) { detectTapGestures { skip() } }
    MenuDesignTheme {
        MainMenuContent(
            difficulty = strings.difficulty(difficulty),
            canPrevious = false, canNext = false, canStart = false, canOpenScores = false,
            onPrevious = {}, onNext = {}, onStart = {}, onScores = {}, onRetry = {},
            modifier = modifier.then(skipInteraction),
            languageDisplay = strings.text(com.cosmicpickle.citychain.ui.localization.LocalGamePresentation.current.displayName),
            resultsTitle = strings.text(R.string.results_title),
            resultsContent = { anchor ->
                RewardContent(result, newAchievements, frame, anchor, rules) {
                    stop()
                    onExit()
                }
            },
            resultsThemeToggle = {
                if (frame.dealingCards) skip()
                themeToggle()
            },
        )
    }
}

internal fun resultsNumberFormat(language: GameLanguage): NumberFormat =
    if (language == GameLanguage.English) {
        DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(Locale.ENGLISH).apply {
            groupingSeparator = '\u00A0'
        })
    } else {
        NumberFormat.getIntegerInstance(Locale.forLanguageTag(language.code))
    }

@Composable
private fun RewardContent(
    result: SessionResults,
    newAchievements: List<AchievementDefinition>,
    frame: RewardFrame,
    anchor: Dp,
    rules: SessionXpRules,
    onExit: () -> Unit,
) {
    val strings = gameStrings()
    val numbers = remember(strings.language) { resultsNumberFormat(strings.language) }
    val reward = result.reward
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Column(Modifier.fillMaxSize().testTag("results-screen"),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().heightIn(min = (anchor * 2).coerceIn(48.dp, 160.dp)),
            contentAlignment = Alignment.Center) {
            val label = strings.text(R.string.results_score)
            val formattedScore = numbers.format(result.score)
            Text(formattedScore, style = MaterialTheme.typography.titleLarge,
                fontSize = if (landscape) 32.sp else 44.sp, lineHeight = if (landscape) 38.sp else 50.sp,
                fontWeight = FontWeight.Bold, letterSpacing = 0.036.em,
                textAlign = TextAlign.Center, modifier = Modifier.testTag("results-score").semantics {
                    contentDescription = "$label $formattedScore"
                })
        }
        if (reward != null) {
            Column(Modifier.rewardBlockWidth()) {
                RewardLevel(rules.levels.at(frame.cumulativeXp), frame, numbers, landscape)
            }
        }
        val scroll = rememberScrollState()
        var followCards by remember(result.sessionId) { mutableStateOf(true) }
        LaunchedEffect(scroll, result.sessionId) {
            scroll.interactionSource.interactions.first { it is DragInteraction.Start }
            followCards = false
        }
        val visibleAwards = (frame.rows - (reward?.bonusRowCount ?: 0)).coerceAtLeast(0)
        val padding = 12.dp
        val awardSpacing = if (visibleAwards > 0) 4.dp else 0.dp
        // The star sits 10 dp above the border and reaches 12 dp during the pulse.
        val topInset = if (visibleAwards > 0) padding else 0.dp
        val insets = with(LocalDensity.current) { (topInset + padding + awardSpacing).roundToPx() }
        var cardHeight by remember(frame.rows) { mutableIntStateOf(0) }
        val activeCard = if (!frame.dealingCards) Modifier else Modifier
            .onSizeChanged { cardHeight = it.height }
            .zIndex(1f)
            .graphicsLayer {
                val tight = cardHeight * (1f + REWARD_CARD_PULSE_AMPLITUDE / 2) + insets > scroll.viewportSize
                transformOrigin = if (tight) TransformOrigin(.5f, 0f) else TransformOrigin.Center
                scaleX = frame.cardScale
                scaleY = frame.cardScale
            }
        LaunchedEffect(frame.rows, cardHeight, frame.dealingCards, followCards) {
            if (followCards && frame.dealingCards && cardHeight > 0) {
                // Keep the beginning readable even when a card is taller than the viewport.
                val overflow = (cardHeight + insets - scroll.viewportSize).coerceAtLeast(0)
                scroll.scrollTo((scroll.maxValue - overflow).coerceAtLeast(0))
            }
        }
        Column(Modifier.widthIn(max = 690.dp).fillMaxWidth().weight(1f)
            .testTag("results-rewards").verticalScroll(scroll).padding(vertical = padding),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (reward == null) {
                Text(strings.text(R.string.results_unsaved), style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp))
            } else {
                if (frame.rows > 0) {
                    RewardSectionTitle(strings.text(R.string.results_bonuses), "results-bonuses-title",
                        Modifier.rewardBlockWidth())
                    RewardBreakdown(reward, frame.rows, rules, numbers, activeCard)
                }
                if (visibleAwards > 0) {
                    SessionAchievementCards(newAchievements, visibleAwards, numbers, activeCard,
                        Modifier.rewardBlockWidth().padding(bottom = awardSpacing))
                }
                if (!frame.dealingCards) {
                    val earned = strings.text(R.string.results_earned)
                    val amount = strings.text(R.string.results_xp_amount, numbers.format(reward.totalXp))
                    Text("$earned  $amount", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("results-xp").clearAndSetSemantics {
                            contentDescription = "$earned $amount"
                            liveRegion = LiveRegionMode.Polite
                        })
                }
            }
            if (!frame.dealingCards && result.outcome != SessionOutcome.Victory) {
                val label = when (result.outcome) {
                    SessionOutcome.Completed -> R.string.results_completed
                    SessionOutcome.Defeat -> R.string.results_defeat
                    SessionOutcome.Victory -> error("Victory uses the reward card")
                }
                Text(strings.text(label), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Column(Modifier.widthIn(max = 320.dp).fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            DialogAction(strings.text(R.string.exit), true, onExit, "results-exit")
        }
    }
}

// Reserve matching space on either side for the card pulse at its maximum scale.
private fun Modifier.rewardBlockWidth(): Modifier =
    fillMaxWidth(1f / (1f + REWARD_CARD_PULSE_AMPLITUDE))
        .wrapContentWidth()
        .widthIn(max = 432.dp)
        .fillMaxWidth()

@Composable
private fun RewardLevel(level: ExperienceLevel, frame: RewardFrame, numbers: NumberFormat, landscape: Boolean) {
    val strings = gameStrings()
    val color = MaterialTheme.colorScheme.onSurface
    val rankPulse = frame.levelPulse.takeIf { frame.rankPulse }
    Row(Modifier.fillMaxWidth().testTag("results-level").padding(vertical = if (landscape) 0.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PulseOverlay(rankPulse, centered = true) { pulse ->
            Icon(painterResource(rankIcons[level.rankIndex]), null, pulse.size(if (landscape) 38.dp else 48.dp), tint = color)
        }
        Column(Modifier.weight(1f)) {
            PulseOverlay(rankPulse) { pulse ->
                Text(strings.text(rankLabels[level.rankIndex]), pulse, style = MaterialTheme.typography.titleMedium, color = color)
            }
            ExperienceLabels(level, numbers, trackFull = frame.trackFull) {
                PulseOverlay(frame.levelPulse) { pulse ->
                    Text(strings.text(R.string.progress_level, level.level), pulse, style = MaterialTheme.typography.bodyMedium)
                }
            }
            ExperienceTrack(if (frame.trackFull) 1f else level.fraction, true)
        }
    }
}

@Composable
private fun PulseOverlay(progress: Float?, centered: Boolean = false, content: @Composable (Modifier) -> Unit) {
    Box {
        content(Modifier)
        if (progress != null) {
            val scale = 1f + rewardPulse(progress)
            content(Modifier.graphicsLayer {
                transformOrigin = if (centered) TransformOrigin.Center else TransformOrigin(0f, .5f)
                scaleX = scale
                scaleY = scale
                alpha = 1f - progress
            }.clearAndSetSemantics { hideFromAccessibility() })
        }
    }
}

private data class BonusArtwork(val title: Int, val description: Int, val icon: Int)

private val bonusArtwork = mapOf(
    XpBonus.Country to BonusArtwork(R.string.results_bonus_country, R.string.results_bonus_country_detail, R.drawable.ic_country),
    XpBonus.World to BonusArtwork(R.string.results_bonus_world, R.string.results_bonus_world_detail, R.drawable.ic_milestone_route),
    XpBonus.Capitals to BonusArtwork(R.string.results_bonus_capitals, R.string.results_bonus_capitals_detail, R.drawable.ic_capital),
    XpBonus.Metropolises to BonusArtwork(R.string.results_bonus_metropolises, R.string.results_bonus_metropolises_detail, R.drawable.ic_regional_center),
    XpBonus.SmallTowns to BonusArtwork(R.string.results_bonus_small_towns, R.string.results_bonus_small_towns_detail, R.drawable.ic_population),
    XpBonus.SameLetter to BonusArtwork(R.string.results_bonus_same_letter, R.string.results_bonus_same_letter_detail, R.drawable.ic_milestone_letters),
    XpBonus.Alphabet to BonusArtwork(R.string.results_bonus_alphabet, R.string.results_bonus_alphabet_detail, R.drawable.ic_milestone_letters),
    XpBonus.LongNames to BonusArtwork(R.string.results_bonus_long_names, R.string.results_bonus_long_names_detail, R.drawable.ic_milestone_letters),
    XpBonus.Brevity to BonusArtwork(R.string.results_bonus_brevity, R.string.results_bonus_brevity_detail, R.drawable.ic_milestone_letters),
    XpBonus.Independence to BonusArtwork(R.string.results_bonus_independence, R.string.results_bonus_independence_detail, R.drawable.ic_milestone_chain),
    XpBonus.Lightning to BonusArtwork(R.string.results_bonus_lightning, R.string.results_bonus_lightning_detail, R.drawable.ic_milestone_bolt),
    XpBonus.Unstoppable to BonusArtwork(R.string.results_bonus_unstoppable, R.string.results_bonus_unstoppable_detail, R.drawable.ic_battle_swords),
    XpBonus.Excellence to BonusArtwork(R.string.results_bonus_excellence, R.string.results_bonus_excellence_detail, R.drawable.ic_milestone_trophy),
)

@Composable
private fun RewardBreakdown(reward: SessionReward, rows: Int, rules: SessionXpRules, numbers: NumberFormat,
    activeCard: Modifier) {
    val strings = gameStrings()
    fun pulse(row: Int) = if (row == rows) activeCard else Modifier
    AwardLine(strings.text(R.string.results_base), strings.text(R.string.results_base_detail),
        R.drawable.ic_milestone_chain, reward.baseXp, 1, numbers, pulse(1))
    reward.bonuses.take(rows - 1).forEachIndexed { index, bonus ->
        val art = bonusArtwork.getValue(bonus.type)
        val condition = rules.bonuses.getValue(bonus.type).count
        val detail = when (bonus.type) {
            XpBonus.Metropolises -> strings.text(art.description, condition, numbers.format(rules.metroPopulation))
            XpBonus.SmallTowns -> strings.text(art.description, condition, numbers.format(rules.smallPopulationExclusive))
            XpBonus.LongNames -> strings.text(art.description, condition, rules.longNameLetters)
            XpBonus.Brevity -> strings.text(art.description, condition, rules.shortNameLetters)
            XpBonus.Lightning -> strings.text(art.description, condition, rules.fastSecondsExclusive)
            else -> strings.text(art.description, condition)
        }
        AwardLine(strings.text(art.title), detail, art.icon, bonus.xp, bonus.count, numbers, pulse(index + 2))
    }
    if (reward.victoryXp != null && rows >= reward.bonusRowCount) {
        AwardLine(strings.text(R.string.results_win), strings.text(R.string.results_win_detail),
            R.drawable.ic_milestone_trophy, reward.victoryXp, 1, numbers, pulse(reward.bonusRowCount))
    }
}

@Composable
private fun AwardLine(
    title: String, description: String, icon: Int, xp: Long, count: Int, numbers: NumberFormat, modifier: Modifier,
) {
    val strings = gameStrings()
    val ink = MaterialTheme.colorScheme.onSurface
    Row(Modifier.rewardBlockWidth().then(modifier).testTag("results-reward-card")
        .background(MaterialTheme.colorScheme.surface, achievementCardShape)
        .achievementCardBorder(ink).semantics(mergeDescendants = true) {}.padding(8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(35.dp).achievementCardBorder(ink), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(21.dp), tint = ink)
        }
        Column(Modifier.weight(1f)) {
            Text(if (count > 1) "$title ${strings.text(R.string.results_award_count, numbers.format(count))}" else title,
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
            Text(description, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(strings.text(R.string.results_award_amount, numbers.format(xp)), Modifier.widthIn(max = 100.dp),
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
    }
}
