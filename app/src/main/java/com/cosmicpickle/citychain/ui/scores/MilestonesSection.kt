package com.cosmicpickle.citychain.ui.scores

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.data.statistics.ChainStatistics
import com.cosmicpickle.citychain.data.statistics.Milestones
import com.cosmicpickle.citychain.session.SourceState
import com.cosmicpickle.citychain.ui.localization.gameStrings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToLong

@Composable
internal fun MilestonesSection(repository: ChainStatistics?) {
    val strings = gameStrings()
    var attempt by remember { mutableIntStateOf(0) }
    val state by produceState<SourceState<Milestones>>(SourceState.Loading, repository, attempt) {
        value = SourceState.Loading
        try {
            if (repository == null) value = SourceState.Ready(Milestones())
            else repository.milestones.collect { value = SourceState.Ready(it) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            value = SourceState.Error(failure)
        }
    }
    StatisticsHeading(strings.text(R.string.milestone_title), "milestones-title")
    when (val current = state) {
        SourceState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
        is SourceState.Error -> {
            Text(strings.text(R.string.statistics_read_failed))
            TextButton(onClick = { attempt++ }, modifier = Modifier.testTag("milestones-retry")) {
                Text(strings.text(R.string.retry))
            }
        }
        is SourceState.Ready -> MilestoneList(current.value)
    }
}

@Composable
internal fun MilestoneList(records: Milestones) {
    val strings = gameStrings()
    val rows = remember(records, strings) {
        val locale = Locale.forLanguageTag(strings.language.code)
        listOf(
            Triple(R.drawable.ic_milestone_chain, R.string.milestone_chain,
                records.chain?.let { strings.count(R.plurals.milestone_cities, it.toLong()) }),
            Triple(R.drawable.ic_milestone_bolt, R.string.milestone_speed,
                records.fastestNanos?.let { strings.text(R.string.milestone_seconds, String.format(locale, "%.1f", it / 1e9)) }),
            Triple(R.drawable.ic_country, R.string.milestone_countries,
                records.countries?.let { strings.count(R.plurals.milestone_nations, it.toLong()) }),
            Triple(R.drawable.ic_milestone_letters, R.string.milestone_name, records.name?.spelling),
            Triple(R.drawable.ic_milestone_trophy, R.string.milestone_score,
                records.score?.let { strings.count(R.plurals.milestone_points, it) }),
            Triple(R.drawable.ic_milestone_route, R.string.milestone_route,
                records.kilometers?.let { strings.text(R.string.milestone_km,
                    NumberFormat.getIntegerInstance(locale).format(it.roundToLong())) }),
        )
    }
    val ink = MaterialTheme.colorScheme.onSurface
    rows.forEachIndexed { index, (icon, label, value) ->
        if (index > 0) HorizontalDivider(color = ink.copy(alpha = .2f))
        Row(
            Modifier.fillMaxWidth().testTag("milestone-$index").semantics(mergeDescendants = true) {}
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(24.dp), tint = ink)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(strings.text(label), Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, color = ink.copy(alpha = .76f))
                Text(value ?: strings.text(R.string.milestone_empty), style = MaterialTheme.typography.titleMedium,
                    color = if (value == null) ink.copy(alpha = .76f) else ink,
                    modifier = Modifier.fillMaxWidth().testTag("milestone-value-$index"))
            }
        }
    }
}
