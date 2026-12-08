package com.cosmicpickle.citychain.ui.scores

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.data.statistics.ChainStatistics
import com.cosmicpickle.citychain.session.SourceState
import com.cosmicpickle.citychain.ui.localization.gameStrings
import com.cosmicpickle.citychain.ui.theme.LocalCitiesSemanticColors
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
    StatisticsHeading(strings.text(R.string.country_map_title), "country-title")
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
    val scaleModel = remember(counts) { CountryScale(counts) }
    val fills = remember(shapes, counts, palette) {
        shapes.map { scaleModel.color(it.code?.let(counts::get) ?: 0L, palette) }
    }
    val description = strings.text(R.string.country_map_description) +
        if (scaleModel.maximum == 0L) " " + strings.text(R.string.country_map_empty) else ""
    Canvas(Modifier.fillMaxWidth().aspectRatio(2f).border(2.dp, MaterialTheme.colorScheme.onSurface).testTag("country-map")
        .semantics { contentDescription = description }) {
        val padding = 2.dp.toPx() + .5.dp.toPx()
        val factor = minOf((size.width - 2 * padding) / 360f, (size.height - 2 * padding) / 180f)
        if (factor <= 0f) return@Canvas
        val outline = Stroke(width = .45.dp.toPx() / factor)
        translate((size.width - 360f * factor) / 2, (size.height - 180f * factor) / 2) {
            scale(factor, factor, Offset.Zero) {
                shapes.forEachIndexed { i, shape -> drawPath(shape.path, fills[i]) }
                shapes.forEach { drawPath(it.path, palette.border, style = outline) }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    CountryLegend(scaleModel)
}

private data class Tick(val label: TextLayoutResult, val left: Float, val row: Int)

@Composable
private fun CountryLegend(model: CountryScale) {
    val palette = LocalCitiesSemanticColors.current.countries
    val strings = gameStrings()
    val populated = model.maximum > 0
    val zero = strings.text(R.string.country_map_zero)
    val ink = MaterialTheme.colorScheme.onSurface
    val style = MaterialTheme.typography.labelMedium
    val measure = rememberTextMeasurer()
    val density = LocalDensity.current
    val gradient = remember(model, palette) {
        if (populated) Brush.horizontalGradient(List(65) { model.colorAt(it / 64f, palette) }) else null
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = constraints.maxWidth
        if (width <= 0) return@BoxWithConstraints
        val gap = with(density) { 6.dp.toPx() }
        val bar = with(density) { 14.dp.toPx() }
        val zeroLabel = remember(measure, style) { measure.measure("0", style) }
        val neutral = maxOf(bar * 1.6f, zeroLabel.size.width + gap)
        val start = neutral + gap
        val ticks = remember(model, measure, style, width, gap, start) {
            fun layout(marks: List<CountryScale.Mark>): List<Tick> {
                var row = 0
                var end = neutral
                return marks.map { mark ->
                    val text = mark.count.toString()
                    var label = measure.measure(text, style)
                    if (label.size.width > width) {
                        val ratio = width.toFloat() / label.size.width * .98f
                        label = measure.measure(text, style.copy(fontSize = style.fontSize * ratio,
                            letterSpacing = 0.sp), maxLines = 1)
                    }
                    val x = start + (width - start) * mark.position
                    val anchor = if (mark.position == 0f) start else x - label.size.width / 2f
                    val left = anchor.coerceIn(0f, (width - label.size.width).coerceAtLeast(0).toFloat())
                    if (left < end + gap) row++
                    end = left + label.size.width
                    Tick(label, left, row)
                }
            }
            val all = layout(model.marks)
            if (all.any { it.row > 1 }) layout(listOf(model.marks.first(), model.marks.last())) else all
        }
        val description = if (populated) zero + " " + strings.text(R.string.country_map_legend,
            ticks.joinToString(", ") { it.label.layoutInput.text.text }) else zero
        Column(Modifier.fillMaxWidth().testTag("country-legend")
            .clearAndSetSemantics { contentDescription = description }) {
            val line = maxOf(zeroLabel.size.height, ticks.maxOfOrNull { it.label.size.height } ?: 0) + gap
            val rows = 1 + (ticks.maxOfOrNull { it.row } ?: 0)
            val height = with(density) { (bar + gap + rows * line).toDp() }
            Canvas(Modifier.fillMaxWidth().height(height)) {
                val radius = CornerRadius(4.dp.toPx())
                drawRoundRect(palette.neutral, size = Size(neutral, bar), cornerRadius = radius)
                if (gradient != null && size.width > start) {
                    // Resolve the brush against the colored strip, excluding the neutral swatch.
                    inset(start, 0f, 0f, size.height - bar) {
                        drawRoundRect(gradient, cornerRadius = radius)
                    }
                }
                drawText(zeroLabel, color = ink, topLeft = Offset((neutral - zeroLabel.size.width) / 2, bar + gap))
                ticks.forEach {
                    drawText(it.label, color = ink, topLeft = Offset(it.left, bar + gap + line * it.row))
                }
            }
            if (populated) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(strings.text(R.string.country_map_none), Modifier.weight(1f), style = style, color = ink)
                Text(strings.text(R.string.country_map_more), Modifier.weight(1f), style = style,
                    color = ink, textAlign = TextAlign.End)
            }
        }
    }
}
