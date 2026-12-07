package com.example.citygame.ui.scores

import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.MutableFloatState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.integerResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.citygame.R
import com.example.citygame.data.settings.AppThemeMode
import com.example.citygame.data.statistics.ChainStatistics
import com.example.citygame.session.SourceState
import com.example.citygame.ui.localization.gameStrings
import com.example.citygame.ui.theme.LocalAppTheme
import com.example.citygame.ui.theme.LocalCitiesSemanticColors
import kotlinx.coroutines.flow.collect


@Composable
internal fun StatisticsPage(repository: ChainStatistics?, position: MutableFloatState) {
    val strings = gameStrings()
    var attempt by remember { mutableIntStateOf(0) }

    val state by produceState<SourceState<List<Int>>>(SourceState.Loading, repository, attempt) {
        value = SourceState.Loading
        try {
            if (repository == null) value = SourceState.Ready(emptyList())
            else repository.history().collect { value = SourceState.Ready(it) }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            value = SourceState.Error(failure)
        }
    }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val scroll = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
    val chart: @Composable () -> Unit = {
        StatisticsHeading(strings.text(R.string.chain_chart_title), "chain-title")
        when (val current = state) {
            SourceState.Loading -> Unit
            is SourceState.Error -> {
                Text(strings.text(R.string.statistics_read_failed))
                TextButton(onClick = { attempt++ }) { Text(strings.text(R.string.retry)) }
            }
            is SourceState.Ready -> ChainChart(current.value, position)
        }
    }
    Column(scroll) {
        if (landscape) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f).align(androidx.compose.ui.Alignment.CenterVertically)
                    .semantics { isTraversalGroup = true }) { chart() }
                Column(Modifier.weight(1f).semantics { isTraversalGroup = true }) { CountryStatisticsSection(repository) }
            }
        } else {
            chart()
            Spacer(Modifier.height(24.dp))
            CountryStatisticsSection(repository)
        }
        Spacer(Modifier.height(24.dp))
        MilestonesSection(repository)
    }
}

@Composable
internal fun StatisticsHeading(title: String, tag: String) {
    val pageStyle = MaterialTheme.typography.titleLarge
    Text(
        title,
        modifier = Modifier.fillMaxWidth().testTag(tag).semantics { heading() },
        style = pageStyle.copy(fontSize = pageStyle.fontSize * .9f),
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun ChainChart(values: List<Int>, position: MutableFloatState) {
    val strings = gameStrings()
    val density = LocalDensity.current
    val height = dimensionResource(R.dimen.statistics_plot_height)
    val gap = with(density) { dimensionResource(R.dimen.statistics_label_gap).toPx() }
    val rules = with(density) {
        PlotRules(
            dimensionResource(R.dimen.statistics_bar_min).toPx(),
            dimensionResource(R.dimen.statistics_bar_max).toPx(),
            dimensionResource(R.dimen.statistics_preferred_step).toPx(),
            integerResource(R.integer.statistics_bar_percent) / 100f,
            integerResource(R.integer.statistics_visible_limit),
            integerResource(R.integer.statistics_peak_percent) / 100f,
        )
    }
    val color = when (LocalAppTheme.current) {
        AppThemeMode.Light -> Color.Black
        AppThemeMode.Dark -> Color.White
        AppThemeMode.Notebook -> LocalCitiesSemanticColors.current.historyLetter
    }
    val axis = MaterialTheme.colorScheme.onSurface
    val style = MaterialTheme.typography.labelMedium
    val measure = rememberTextMeasurer()
    val labels = remember(values, measure, style) {
        values.distinct().associateWith { measure.measure(it.toString(), style, softWrap = false) }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().height(height)) {
        val width = constraints.maxWidth
        val plot = remember(values, width, rules) { ChainPlot(values, width, rules) }
        val scale = remember(labels, plot, gap, constraints.maxHeight) {
            val maxWidth = (plot.step - gap).coerceAtLeast(1f)
            val maxHeight = (constraints.maxHeight * (1f - rules.peakFraction) - gap).coerceAtLeast(1f)
            labels.values.fold(1f) { factor, label ->
                minOf(factor, maxWidth / label.size.width, maxHeight / label.size.height)
            }
        }
        val scroll = plot.offset(position.floatValue)
        val range = plot.visible(scroll)
        val peak = plot.peak(range)
        val description = remember(strings, plot, range) {
            if (peak == null) strings.text(R.string.statistics_empty)
            else strings.text(R.string.statistics_values, range.joinToString { values[it].toString() }) + " " +
                strings.text(R.string.statistics_range, range.first + 1, range.last + 1, values.size, peak)
        }
        fun moveBy(delta: Float): Boolean {
            val current = plot.offset(position.floatValue)
            val next = (current + delta).coerceIn(0f, plot.limit)
            if (next == current) return false
            position.floatValue = plot.anchor(next)
            return true
        }
        val drag = rememberDraggableState { moveBy(-it) }
        Canvas(Modifier.fillMaxSize().clipToBounds().testTag("chain-chart")
            .draggable(drag, Orientation.Horizontal)
            .semantics {
                contentDescription = description
                if (plot.limit > 0) {
                    horizontalScrollAxisRange = ScrollAxisRange({ scroll }, { plot.limit })
                    scrollBy { x, _ -> moveBy(x) }
                }
            }) {
            if (peak != null) for (i in range) {
                val h = plot.height(i, peak, size.height)
                val top = size.height - h
                drawRect(color, Offset(plot.left(i) - scroll, top),
                    Size((plot.right(i) - plot.left(i)).toFloat(), h))
                val label = labels.getValue(values[i])
                val bottomCenter = Offset(plot.center(i) - scroll, top - gap)
                scale(scale, scale, bottomCenter) {
                    drawText(label, color = axis, topLeft = bottomCenter -
                        Offset(label.size.width / 2f, label.size.height.toFloat()))
                }
            }
            drawLine(axis, Offset(.5f, 0f), Offset(.5f, size.height))
            drawLine(axis, Offset(0f, size.height - .5f), Offset(size.width, size.height - .5f))
        }
    }
}
