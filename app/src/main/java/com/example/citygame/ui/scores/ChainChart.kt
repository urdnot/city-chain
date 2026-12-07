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
import androidx.compose.ui.graphics.drawscope.clipRect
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
import kotlin.math.roundToInt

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
                Column(Modifier.weight(1f).semantics { isTraversalGroup = true }) { chart() }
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
    val bar = dimensionResource(R.dimen.statistics_bar_width)
    val gap = dimensionResource(R.dimen.statistics_bar_gap)
    val height = dimensionResource(R.dimen.statistics_plot_height)
    val fraction = integerResource(R.integer.statistics_peak_percent) / 100f
    val plot = remember(values, density, bar, gap, fraction) {
        with(density) { ChainPlot(values, bar.toPx(), gap.toPx(), fraction) }
    }
    val color = when (LocalAppTheme.current) {
        AppThemeMode.Light -> Color.Black
        AppThemeMode.Dark -> Color.White
        AppThemeMode.Notebook -> LocalCitiesSemanticColors.current.historyLetter
    }
    val guideColor = when (LocalAppTheme.current) {
        AppThemeMode.Light -> Color(0xFF666666)
        AppThemeMode.Dark -> Color(0xFFAAAAAA)
        AppThemeMode.Notebook -> Color(0xFF5C5C5C)
    }.copy(alpha = .7f)
    val axis = MaterialTheme.colorScheme.onSurface
    val style = MaterialTheme.typography.labelMedium
    val measure = rememberTextMeasurer()
    val labels = remember(values, measure, style) {
        values.distinct().associateWith { measure.measure(it.toString(), style) }
    }
    val gutter = remember(labels, density) {
        (labels.values.maxOfOrNull { it.size.width } ?: 0) + with(density) { 8.dp.roundToPx() }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().height(height)) {
        val width = (constraints.maxWidth - gutter).coerceAtLeast(0)
        val limit = (plot.width - width).coerceAtLeast(0).toFloat()
        val scroll = position.floatValue.coerceIn(0f, limit)
        val offset = scroll.roundToInt()
        val range = plot.visible(offset, width)
        val maximum = plot.peak(range, offset)
        val peak = maximum?.value
        val description = if (peak == null) strings.text(R.string.statistics_empty)
            else strings.text(R.string.statistics_range, range.first + 1, range.last + 1, values.size, peak)
        // Keep the newest result visible when rotation or a larger label changes the viewport.
        fun moveTo(offset: Float) {
            position.floatValue = if (offset >= limit) Float.MAX_VALUE else offset.coerceAtLeast(0f)
        }
        val drag = rememberDraggableState { delta ->
            val current = position.floatValue.coerceIn(0f, limit)
            moveTo(current - delta)
        }
        Canvas(Modifier.fillMaxSize().clipToBounds().testTag("chain-chart")
            .draggable(drag, Orientation.Horizontal)
            .semantics {
                contentDescription = description
                if (limit > 0) {
                    horizontalScrollAxisRange = ScrollAxisRange({ scroll }, { limit })
                    scrollBy { x, _ ->
                        val next = (scroll + x).coerceIn(0f, limit)
                        moveTo(next)
                        next != scroll
                    }
                }
            }) {
            val origin = gutter.toFloat()
            val baseline = size.height
            val top = baseline - baseline * fraction
            if (peak != null) {
                val label = labels.getValue(peak)
                drawText(label, color = axis, topLeft = Offset(origin - 8.dp.toPx() - label.size.width,
                    (top - label.size.height / 2f).coerceAtLeast(0f)))
            }
            clipRect(left = origin) {
                if (maximum != null && maximum.guideWidth > 0) {
                    // Hardware-accelerated drawLine can ignore dashed path effects on API 24.
                    val end = origin + maximum.guideWidth
                    val dash = 4.dp.toPx()
                    val step = dash + 3.dp.toPx()
                    val stroke = 1.dp.toPx()
                    var x = origin
                    while (x < end) {
                        drawLine(guideColor, Offset(x, top), Offset(minOf(x + dash, end), top), stroke)
                        x += step
                    }
                }
                if (peak != null) for (i in range) {
                    val h = plot.height(i, peak, baseline)
                    drawRect(color, Offset(origin + plot.left(i) - offset, baseline - h),
                        Size((plot.right(i) - plot.left(i)).toFloat(), h))
                }
            }
            drawLine(axis, Offset(origin - 1, 0f), Offset(origin - 1, baseline))
            drawLine(axis, Offset(origin, baseline - .5f), Offset(size.width, baseline - .5f))
        }
    }
}
