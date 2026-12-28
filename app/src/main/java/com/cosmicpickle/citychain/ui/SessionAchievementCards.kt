package com.cosmicpickle.citychain.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.data.statistics.AchievementDefinition
import com.cosmicpickle.citychain.ui.localization.gameStrings
import java.text.NumberFormat

@Composable
internal fun RewardSectionTitle(title: String, tag: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        HorizontalDivider(Modifier.weight(1f), 1.5.dp, AwardGold)
        Text(title, modifier = Modifier.testTag(tag).semantics { heading() },
            textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium,
            fontSize = 16.sp, lineHeight = 20.sp, color = MaterialTheme.colorScheme.onSurface)
        HorizontalDivider(Modifier.weight(1f), 1.5.dp, AwardGold)
    }
}

@Composable
internal fun SessionAchievementCards(
    achievements: List<AchievementDefinition>,
    visibleCount: Int,
    numbers: NumberFormat,
    activeCard: Modifier,
    modifier: Modifier = Modifier,
) {
    val strings = gameStrings()
    val colors = awardCardColors()
    BoxWithConstraints(modifier) {
        val compact = maxWidth < 290.dp || LocalDensity.current.fontScale > 1.3f
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            RewardSectionTitle(strings.text(R.string.results_achievements), "results-achievements-title",
                Modifier.fillMaxWidth())
            val earned = strings.text(R.string.progress_earned)
            repeat(visibleCount) { index ->
                val definition = achievements[index]
                val args = definition.arguments().map { numbers.format(it) }.toTypedArray()
                val (inset, gap) = when {
                    !compact -> 10.dp to 12.dp
                    definition.reward != null -> 6.dp to 4.dp
                    else -> 7.dp to 6.dp
                }
                Row(Modifier.fillMaxWidth()
                    .then(if (index == visibleCount - 1) activeCard else Modifier)
                    .testTag("results-achievement-${definition.id}")
                    .semantics(mergeDescendants = true) { stateDescription = strings.achievementState(earned, definition.reward) }
                    .frameStar().awardCardFrame(colors).padding(inset),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(gap)) {
                    Icon(painterResource(definition.icon), null, Modifier.size(57.2.dp), tint = colors.ink)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(strings.text(definition.title), style = MaterialTheme.typography.titleMedium,
                            color = colors.ink, fontSize = 16.sp, lineHeight = 20.sp)
                        Text(strings.text(definition.description, *args), style = MaterialTheme.typography.bodyMedium,
                            color = colors.description, fontSize = 12.sp, lineHeight = 16.sp)
                    }
                    definition.reward?.let {
                        StartingRewardBadge(it, Modifier.align(Alignment.Top).padding(top = 12.dp - inset))
                    }
                }
            }
        }
    }
}

// Straddle the top edge outside the card's clip without reserving a text column.
private fun Modifier.frameStar() = drawWithCache {
    val x = size.width - 18.dp.toPx()
    val y = .5.dp.toPx()
    val dx = 8.dp.toPx()
    val dy = 10.dp.toPx()
    val star = Path().apply {
        moveTo(x, y - dy)
        quadraticTo(x + .1f * dx, y - .1f * dy, x + dx, y)
        quadraticTo(x + .1f * dx, y + .1f * dy, x, y + dy)
        quadraticTo(x - .1f * dx, y + .1f * dy, x - dx, y)
        quadraticTo(x - .1f * dx, y - .1f * dy, x, y - dy)
        close()
    }
    onDrawWithContent {
        drawContent()
        drawPath(star, AwardGold)
    }
}
