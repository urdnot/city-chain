package com.cosmicpickle.citychain.ui.scores

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.data.statistics.ModeStatistics
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.ui.localization.GameStrings
import com.cosmicpickle.citychain.ui.localization.gameStrings
import java.text.NumberFormat
import kotlin.math.roundToInt

internal fun modePercent(part: Long, total: Long, formatter: NumberFormat): String? =
    if (total == 0L) null else formatter.format((part.toDouble() / total * 100).roundToInt())

@Composable
internal fun ModeStatisticsDetails(
    mode: Difficulty,
    icon: Int,
    data: ModeStatistics,
    formatter: NumberFormat,
    modifier: Modifier = Modifier,
) {
    val strings = gameStrings()
    Column(modifier.fillMaxWidth().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(painterResource(icon), null, Modifier.size(28.dp))
            Text(strings.difficulty(mode), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        }
        HorizontalDivider(Modifier.padding(vertical = 10.dp))
        if (data.starts == 0L) {
            Text(strings.text(R.string.mode_stats_empty), style = MaterialTheme.typography.bodyMedium)
        } else {
            StatisticRows(listOf(
                strings.text(R.string.mode_stats_starts) to formatter.format(data.starts),
                strings.text(R.string.mode_stats_wins) to formatter.format(data.wins),
                strings.text(R.string.mode_stats_points) to formatter.format(data.points),
                strings.text(R.string.mode_stats_time) to duration(data.activeNanos, strings, formatter),
                strings.text(R.string.mode_stats_cities) to formatter.format(data.cities),
            ))
            if (mode == Difficulty.Medium) {
                StatisticRows(listOf(
                    strings.text(R.string.mode_stats_no_life_loss) to formatter.format(data.noLifeLossWins),
                ))
            }
            if (mode == Difficulty.Hard) {
                val accuracy = modePercent(data.matches, data.attacks, formatter)
                StatisticRows(listOf(
                    strings.text(R.string.mode_stats_damage) to formatter.format(data.damage),
                    strings.text(R.string.mode_stats_accuracy) to
                        (accuracy?.let { strings.text(R.string.mode_stats_percent, it) } ?: "—"),
                    strings.text(R.string.mode_stats_ending_shields) to formatter.format(data.endingShields),
                    strings.text(R.string.mode_stats_length_shields) to formatter.format(data.lengthShields),
                    strings.text(R.string.mode_stats_country_shields) to formatter.format(data.countryShields),
                    strings.text(R.string.mode_stats_average_shield_time) to
                        (data.averageShieldRemovalNanos?.let { duration(it, strings, formatter) } ?: "—"),
                ))
            }
        }
    }
}

@Composable
private fun StatisticRows(rows: List<Pair<String, String>>) {
    rows.forEach { (label, value) ->
        Row(Modifier.fillMaxWidth().heightIn(min = 32.dp).semantics(mergeDescendants = true) {}
            .padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val rowStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = MaterialTheme.typography.bodyLarge.fontFamily)
            Text(label, Modifier.weight(.64f), style = rowStyle)
            Text(value, Modifier.weight(.36f), style = rowStyle,
                fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
        }
    }
}

private fun duration(nanos: Long, strings: GameStrings, number: NumberFormat): String {
    val seconds = nanos / 1_000_000_000L
    return buildList {
        if (seconds >= 3600) add(strings.text(R.string.mode_stats_hours, number.format(seconds / 3600)))
        if (seconds / 60 % 60 > 0) add(strings.text(R.string.mode_stats_minutes, number.format(seconds / 60 % 60)))
        if (seconds % 60 > 0 || isEmpty()) add(strings.text(R.string.mode_stats_seconds, number.format(seconds % 60)))
    }.joinToString(" ")
}
