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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.ui.localization.gameStrings
import com.cosmicpickle.citychain.ui.theme.LocalCitiesSemanticColors

@Composable
internal fun CountryStatisticsSection(read: StatisticsRead<CountryMapData>) {
    val strings = gameStrings()
    val state by read.state.collectAsState()
    val current = state
    val data = current.value
    val scale = remember(data?.counts) { data?.counts?.let(::CountryScale) }
    StatisticsHeading(strings.text(R.string.country_map_title), "country-title")
    val loading = strings.text(R.string.statistics_loading)
    Box(Modifier.fillMaxWidth().aspectRatio(2f).border(2.dp, MaterialTheme.colorScheme.onSurface)
        .testTag("country-map-frame")) {
        if (data != null && scale != null) {
            CountryMap(data, scale, Modifier.matchParentSize())
        } else if (!current.failed) {
            Spacer(Modifier.matchParentSize().semantics { contentDescription = loading })
        }
    }
    Spacer(Modifier.height(8.dp))
    CountryLegend(scale)
    if (current.failed) {
        Text(strings.text(R.string.country_map_failed))
        TextButton(onClick = read::retry, modifier = Modifier.testTag("country-retry")) {
            Text(strings.text(R.string.retry))
        }
    }
}

@Composable
private fun CountryMap(data: CountryMapData, scaleModel: CountryScale, modifier: Modifier) {
    val (shapes, counts) = data
    val strings = gameStrings()
    val palette = LocalCitiesSemanticColors.current.countries
    val fills = remember(shapes, counts, palette) {
        shapes.map { scaleModel.color(it.code?.let(counts::get) ?: 0L, palette) }
    }
    val description = strings.text(R.string.country_map_description) +
        if (scaleModel.maximum == 0L) " " + strings.text(R.string.country_map_empty) else ""
    Canvas(modifier.testTag("country-map")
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
}

private data class Tick(val label: TextLayoutResult, val left: Float, val row: Int)

@Composable
private fun CountryLegend(model: CountryScale?) {
    val palette = LocalCitiesSemanticColors.current.countries
    val strings = gameStrings()
    val zero = strings.text(R.string.country_map_zero)
    val ink = MaterialTheme.colorScheme.onSurface
    val style = MaterialTheme.typography.labelMedium
    val measure = rememberTextMeasurer()
    val density = LocalDensity.current
    val zeroLabel = remember(measure, style) { measure.measure("0", style) }
    val populated = model != null && model.maximum > 0
    val gradient = remember(model, palette) {
        model?.takeIf { it.maximum > 0 }?.let { scale ->
            Brush.horizontalGradient(List(65) { scale.colorAt(it / 64f, palette) })
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = constraints.maxWidth
        if (width <= 0) return@BoxWithConstraints
        val gap = with(density) { 6.dp.toPx() }
        val bar = with(density) { 14.dp.toPx() }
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
            val marks = model?.marks.orEmpty()
            val all = layout(marks)
            if (all.any { it.row > 1 }) layout(listOf(marks.first(), marks.last())) else all
        }
        val description = if (populated) zero + " " + strings.text(R.string.country_map_legend,
            ticks.joinToString(", ") { it.label.layoutInput.text.text }) else zero
        val captionsGap = 8.dp
        val captionsStart = strings.text(R.string.country_map_none)
        val captionsEnd = strings.text(R.string.country_map_more)
        val captionWidth = with(density) { ((width - captionsGap.roundToPx()) / 2).coerceAtLeast(1) }
        val captionHeight = remember(measure, style, captionsStart, captionsEnd, captionWidth) {
            val limit = Constraints(maxWidth = captionWidth)
            maxOf(measure.measure(captionsStart, style, constraints = limit).size.height,
                measure.measure(captionsEnd, style, constraints = limit).size.height)
        }
        val captionsMinHeight = with(density) { captionHeight.toDp() }
        val legend = if (model == null) Modifier else Modifier.testTag("country-legend")
            .clearAndSetSemantics { contentDescription = description }
        Column(legend.fillMaxWidth()) {
            val line = maxOf(zeroLabel.size.height, ticks.maxOfOrNull { it.label.size.height } ?: 0) + gap
            val rows = 1 + (ticks.maxOfOrNull { it.row } ?: 0)
            val height = with(density) { (bar + gap + rows * line).toDp() }
            Canvas(Modifier.fillMaxWidth().height(height)) {
                if (model == null) return@Canvas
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
            if (populated) {
                Row(Modifier.fillMaxWidth().heightIn(min = captionsMinHeight),
                    horizontalArrangement = Arrangement.spacedBy(captionsGap)) {
                    Text(captionsStart, Modifier.weight(1f), style = style, color = ink)
                    Text(captionsEnd, Modifier.weight(1f), style = style, color = ink, textAlign = TextAlign.End)
                }
            } else {
                Spacer(Modifier.height(captionsMinHeight))
            }
            // A second tick line may be needed at narrow widths or for long counts.
            Spacer(Modifier.height(with(density) { ((2 - rows) * line).toDp() }))
        }
    }
}
