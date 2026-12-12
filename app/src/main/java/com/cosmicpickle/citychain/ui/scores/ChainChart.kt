package com.cosmicpickle.citychain.ui.scores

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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextLayoutResult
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
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.data.statistics.ChainStatistics
import com.cosmicpickle.citychain.session.SourceState
import com.cosmicpickle.citychain.ui.localization.gameStrings
import com.cosmicpickle.citychain.ui.theme.LocalAppTheme
import com.cosmicpickle.citychain.ui.theme.LocalCitiesSemanticColors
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
        AppThemeMode.Light, AppThemeMode.Dark -> MaterialTheme.colorScheme.onSurface
        AppThemeMode.Notebook -> LocalCitiesSemanticColors.current.historyLetter
    }
    val axis = MaterialTheme.colorScheme.onSurface
    val games = strings.text(R.string.chain_axis_games)
    val cities = strings.text(R.string.chain_axis_cities)
    val style = MaterialTheme.typography.labelMedium
    val measure = rememberTextMeasurer()
    val labels = remember(values, measure, style) {
        values.distinct().associateWith { measure.measure(it.toString(), style, softWrap = false) }
    }
    val xLabel = measure.measure(games, style, softWrap = false)
    val yLabel = measure.measure(cities, style, softWrap = false)
    val zero = measure.measure("0", style, softWrap = false)
    val numberWidth = remember(labels, zero) { labels.values.maxOfOrNull { it.size.width } ?: zero.size.width }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val axes = ChartAxes(constraints.maxWidth, with(density) { height.roundToPx() }, gap,
            rules.peakFraction, zero.size.height)
        val plot = remember(values, axes.plotWidth, rules) {
            ChainPlot(values, axes.plotWidth, rules)
        }
        val scale = axes.textScale(plot.step, numberWidth, xLabel.size.width, yLabel.size.width)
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
        Canvas(Modifier.fillMaxWidth().height(with(density) { axes.totalHeight.toDp() }).clipToBounds().testTag("chain-chart")
            .draggable(drag, Orientation.Horizontal)
            .semantics {
                contentDescription = "X — $games, Y — $cities. $description"
                if (plot.limit > 0) {
                    horizontalScrollAxisRange = ScrollAxisRange({ scroll }, { plot.limit })
                    scrollBy { x, _ -> moveBy(x) }
                }
            }) {
            if (axes.plotWidth == 0) return@Canvas
            if (peak != null) clipRect(axes.left, axes.top, axes.right, axes.bottom) {
                for (i in range) {
                    val h = plot.height(i, peak, axes.height.toFloat())
                    val top = axes.bottom - h
                    drawRect(color, Offset(axes.left + plot.left(i) - scroll, top),
                        Size((plot.right(i) - plot.left(i)).toFloat(), h))
                    val label = labels.getValue(values[i])
                    val bottomCenter = Offset(axes.left + plot.center(i) - scroll, top - gap)
                    scale(scale, scale, bottomCenter) {
                        drawText(label, color = axis, topLeft = bottomCenter -
                            Offset(label.size.width / 2f, label.size.height.toFloat()))
                    }
                }
            }
            drawAxes(axes, axis, scale, xLabel, yLabel)
        }
    }
}

private fun DrawScope.drawAxes(a: ChartAxes, color: Color, factor: Float, x: TextLayoutResult, y: TextLayoutResult) {
    val width = a.arrowWidth(factor)
    val half = width / 2
    val length = width * .75f
    val xBase = a.right + a.gap
    val yBase = a.top - a.gap
    drawLine(color, Offset(a.left - a.stroke / 2, a.bottom), Offset(xBase, a.bottom), a.stroke)
    drawLine(color, Offset(a.left, a.bottom), Offset(a.left, yBase), a.stroke)
    drawPath(Path().apply {
        moveTo(xBase, a.bottom - half)
        lineTo(xBase + length, a.bottom)
        lineTo(xBase, a.bottom + half)
        close()
        moveTo(a.left - half, yBase)
        lineTo(a.left, yBase - length)
        lineTo(a.left + half, yBase)
        close()
    }, color)
    val inset = a.gap + a.stroke / 2
    translate(a.right - x.size.width * factor, a.bottom + inset) {
        scale(factor, factor, Offset.Zero) { drawText(x, color = color, topLeft = Offset.Zero) }
    }
    translate(a.left - inset - y.size.height * factor, a.top + y.size.width * factor) {
        rotate(-90f, Offset.Zero) {
            scale(factor, factor, Offset.Zero) { drawText(y, color = color, topLeft = Offset.Zero) }
        }
    }
}
