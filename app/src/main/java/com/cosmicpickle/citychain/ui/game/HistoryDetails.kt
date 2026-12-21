package com.cosmicpickle.citychain.ui.game

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import com.cosmicpickle.citychain.ui.localization.gameStrings
import com.cosmicpickle.citychain.ui.theme.LocalCitiesSemanticColors
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.getTextLayoutResult
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.cosmicpickle.citychain.R
import kotlin.math.ceil
import kotlin.math.sqrt

internal val historyGap = 4.dp
private val spacing = Arrangement.spacedBy(historyGap, Alignment.CenterHorizontally)
internal fun Density.statusSize(style: TextStyle) = (style.fontSize * .5f).roundToPx()

internal fun Density.playerMoveMarkerSize(style: TextStyle): Int =
    ceil(statusSize(style) * sqrt(2.0) + 2 * 1.dp.toPx()).toInt()

@Composable
internal fun HistoryDetails(city: PlayedCity, style: TextStyle, open: (() -> Unit)?,
    tag: (String) -> Modifier) {
    val colors = MaterialTheme.colorScheme
    val strings = gameStrings()
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val historyColors = LocalCitiesSemanticColors.current
    val name = playedText(city, historyColors.historyLetter)
    val showPlayerMarker = city.independentAnswer
    val status = with(density) { statusSize(style).toDp() }
    val marker = with(density) {
        when {
            showPlayerMarker -> playerMoveMarkerSize(style)
            city.status != null -> status.roundToPx()
            else -> 0
        }
    }
    val prefix = if (marker == 0) 0 else marker + with(density) { historyGap.roundToPx() }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = constraints.maxWidth
        val ends = remember(width, name, prefix, city.letterRange, style, density, measurer) {
            historyLineEnds(name.text, width, prefix, city.letterRange.startInclusive) { start, end ->
                measurer.measure(name.subSequence(start, end).trimEdges(), style, softWrap = false).size.width
            }
        }
        val layouts = remember(name, ends) { mutableStateMapOf<Int, TextLayoutResult>() }
        val last = layouts[ends.lastIndex]
        val mark = remember(last, open != null, width, prefix, density) {
            if (open == null || last == null) null else with(density) {
                linkMarkBounds(last, width, if (ends.size == 1) prefix else 0, ends.size == 1)
            }
        }
        Column(Modifier.fillMaxWidth().padding(bottom = historyGap),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Box {
                Column(Modifier.fillMaxWidth().padding(vertical = historyGap),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    ends.forEachIndexed { index, end ->
                        val start = if (index == 0) 0 else ends[index - 1]
                        val part = name.subSequence(start, end).trimEdges()
                        Row(horizontalArrangement = spacing, verticalAlignment = Alignment.CenterVertically) {
                            if (index == 0 && marker > 0) {
                                val size = Modifier.size(with(density) { marker.toDp() })
                                val markerModifier = if (showPlayerMarker) {
                                    tag("player-marker").then(size).background(historyColors.playerMoveMarker, CircleShape)
                                } else size
                                Box(markerModifier, contentAlignment = Alignment.Center) {
                                    city.status?.let {
                                        val capital = it == CityStatus.Capital
                                        val label = strings.text(if (capital) R.string.history_capital else R.string.history_region)
                                        Icon(painterResource(if (capital) R.drawable.ic_capital else R.drawable.ic_regional_center),
                                            null, tag("status").size(status).semantics { text = AnnotatedString(label) },
                                            tint = if (showPlayerMarker) Color.White else colors.onSurface)
                                    }
                                }
                            }
                            if (part.isNotEmpty()) {
                                // Announce the complete original name once, regardless of visual line breaks.
                                val modifier = when {
                                    ends.size == 1 -> tag("name")
                                    index == 0 -> tag("name").semantics { text = name }
                                    else -> tag("name-line-$index").clearAndSetSemantics {
                                        getTextLayoutResult { results ->
                                            layouts[index]?.let(results::add) ?: false
                                        }
                                    }
                                }
                                val target = modifier.weight(1f, fill = false)
                                val marked = if (index == ends.lastIndex && mark != null) target.historyLinkMark(
                                    painterResource(R.drawable.ic_external_link), LocalCitiesSemanticColors.current.historyLink, mark
                                ) else target
                                Text(part, marked, style = style, color = colors.onSurface,
                                    onTextLayout = { layouts[index] = it })
                            }
                        }
                    }
                }
                if (open != null) {
                    // The overlay is measured after the title and never participates in wrapping.
                    Box(Modifier.matchParentSize()
                        .titleFrameLayout(layouts, prefix, ends.lastIndex, mark)
                        .then(tag("hold")).historyHold(city.cityId, open))
                }
            }
            CountryCaption(city.countryName, city.population, tag)
        }
    }
}

private fun AnnotatedString.trimEdges(): AnnotatedString {
    val start = text.indexOfFirst { !it.isWhitespace() }
    return if (start < 0) AnnotatedString("") else subSequence(start, text.indexOfLast { !it.isWhitespace() } + 1)
}
