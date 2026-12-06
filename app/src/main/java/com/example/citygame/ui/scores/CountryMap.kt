package com.example.citygame.ui.scores

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.citygame.R
import com.example.citygame.data.statistics.ChainStatistics
import com.example.citygame.session.SourceState
import com.example.citygame.ui.localization.gameStrings
import com.example.citygame.ui.theme.LocalCitiesSemanticColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect

@Composable
internal fun CountryStatisticsSection(repository: ChainStatistics?) {
    val strings = gameStrings()
    val assets = LocalContext.current.applicationContext.assets
    var attempt by remember { mutableIntStateOf(0) }
    val state by produceState<SourceState<Pair<List<CountryShape>, Map<String, Long>>>>(
        SourceState.Loading, repository, assets, attempt
    ) {
        value = SourceState.Loading
        try {
            val shapes = CountryGeometry.load(assets)
            if (repository == null) value = SourceState.Ready(shapes to emptyMap())
            else repository.countries.collect { value = SourceState.Ready(shapes to it) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            value = SourceState.Error(failure)
        }
    }
    Text(strings.text(R.string.country_map_title),
        Modifier.fillMaxWidth().testTag("country-title").semantics { heading() },
        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center)
    Spacer(Modifier.height(8.dp))
    when (val current = state) {
        SourceState.Loading -> Spacer(Modifier.fillMaxWidth().aspectRatio(2f))
        is SourceState.Error -> {
            Text(strings.text(R.string.country_map_failed))
            TextButton(onClick = { attempt++ }, modifier = Modifier.testTag("country-retry")) {
                Text(strings.text(R.string.retry))
            }
        }
        is SourceState.Ready -> CountryMap(current.value.first, current.value.second)
    }
}

@Composable
internal fun CountryMap(shapes: List<CountryShape>, counts: Map<String, Long>) {
    val strings = gameStrings()
    val palette = LocalCitiesSemanticColors.current.countries
    val fills = remember(shapes, counts, palette) {
        shapes.map { CountryScale.color(it.code?.let(counts::get) ?: 0L, palette) }
    }
    val description = strings.text(R.string.country_map_description) +
        if (counts.values.none { it > 0 }) " " + strings.text(R.string.country_map_empty) else ""
    Canvas(Modifier.fillMaxWidth().aspectRatio(2f).testTag("country-map")
        .semantics { contentDescription = description }) {
        val factor = size.width / 360f
        if (factor <= 0f) return@Canvas
        val outline = Stroke(width = .45.dp.toPx() / factor)
        scale(factor, factor, Offset.Zero) {
            shapes.forEachIndexed { i, shape -> drawPath(shape.path, fills[i]) }
            shapes.forEach { drawPath(it.path, palette.border, style = outline) }
        }
    }
    Spacer(Modifier.height(8.dp))
    CountryLegend()
}

private data class Tick(val label: TextLayoutResult, val x: Float, val left: Float, val row: Int)

@Composable
private fun CountryLegend() {
    val palette = LocalCitiesSemanticColors.current.countries
    val description = gameStrings().text(R.string.country_map_legend)
    val ink = MaterialTheme.colorScheme.onSurface
    val style = MaterialTheme.typography.labelMedium
    val measure = rememberTextMeasurer()
    val density = LocalDensity.current
    val labels = remember(measure, style) {
        CountryScale.marks.map { measure.measure(CountryScale.label(it), style) }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = constraints.maxWidth.toFloat()
        val gap = with(density) { 4.dp.toPx() }
        val neutralWidth = (labels[0].size.width + labels[1].size.width + 2 * gap).coerceAtMost(width / 4)
        val first = CountryScale.intensity(1)
        fun position(n: Long) = if (n == 0L) neutralWidth / 2 else
            neutralWidth + (width - neutralWidth) * (CountryScale.intensity(n) - first) / (1 - first)
        // Stagger nearby labels on narrow screens without changing their scale positions.
        val ticks = remember(labels, width, gap) {
            val ends = mutableListOf<Float>()
            CountryScale.marks.mapIndexed { i, n ->
                val label = labels[i]
                val x = position(n)
                val left = (x - label.size.width / 2f).coerceIn(0f, (width - label.size.width).coerceAtLeast(0f))
                val row = ends.indexOfFirst { it + gap <= left }.let { if (it < 0) ends.size else it }
                if (row == ends.size) ends.add(0f)
                ends[row] = left + label.size.width
                Tick(label, x, left, row)
            }
        }
        val rowHeight = labels.maxOf { it.size.height } + gap
        val height = 12.dp + with(density) { (gap + rowHeight * (ticks.maxOf { it.row } + 1)).toDp() }
        val gradient = remember(palette, width, neutralWidth) {
            Brush.horizontalGradient(*CountryScale.marks.drop(1).map { n ->
                (CountryScale.intensity(n) - first) / (1 - first) to CountryScale.color(n, palette)
            }.toTypedArray(), startX = neutralWidth, endX = width)
        }
        Canvas(Modifier.fillMaxWidth().height(height).testTag("country-legend")
            .semantics { contentDescription = description }) {
            val bar = 12.dp.toPx()
            drawRect(palette.neutral, size = Size(neutralWidth, bar))
            drawRect(gradient, topLeft = Offset(neutralWidth, 0f), size = Size(width - neutralWidth, bar))
            drawRect(palette.border, size = Size(width, bar), style = Stroke(.5.dp.toPx()))
            for (tick in ticks) {
                drawLine(ink, Offset(tick.x, bar), Offset(tick.x, bar + gap), 1.dp.toPx())
                drawText(tick.label, color = ink, topLeft = Offset(tick.left, bar + gap + rowHeight * tick.row))
            }
        }
    }
}
