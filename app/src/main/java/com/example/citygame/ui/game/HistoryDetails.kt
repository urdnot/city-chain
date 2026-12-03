package com.example.citygame.ui.game

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import com.example.citygame.ui.localization.gameStrings
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.citygame.R

internal val historyGap = 4.dp
private val spacing = Arrangement.spacedBy(historyGap, Alignment.CenterHorizontally)
private const val PopulationScale = .4f

private fun TextStyle.populationStyle() =
    copy(fontSize = fontSize * PopulationScale, lineHeight = lineHeight * PopulationScale)

internal data class HistoryMarks(val status: Int, val number: Int, val people: Int, val gap: Int) {
    val prefix get() = if (status > 0) status + gap else 0
    val suffix get() = if (people > 0) number + people + 2 * gap else 0
}

internal fun TextMeasurer.historyMarks(
    style: TextStyle, density: Density, hasStatus: Boolean, population: String?,
): HistoryMarks = with(density) {
    val small = style.populationStyle()
    HistoryMarks(
        if (hasStatus) (style.fontSize * .5f).roundToPx() else 0,
        population?.let { measure(it, small, softWrap = false, density = density).size.width } ?: 0,
        if (population != null) small.fontSize.roundToPx() else 0,
        historyGap.roundToPx(),
    )
}

@Composable
internal fun HistoryDetails(city: PlayedCity, style: TextStyle, tag: (String) -> Modifier) {
    val colors = MaterialTheme.colorScheme
    val strings = gameStrings()
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val compact = remember(city.population) { compactPopulation(city.population) }
    val name = playedText(city, colors.error)
    val marks = remember(style, density, city.status, compact, measurer) {
        measurer.historyMarks(style, density, city.status != null, compact)
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = constraints.maxWidth
        val ends = remember(width, name, marks, style, density, measurer) {
            if (marks.prefix == 0 && marks.suffix == 0) listOf(name.length)
            else historyLineEnds(name.text, width, marks.prefix, marks.suffix) { start, end ->
                measurer.measure(name.subSequence(start, end).trimEdges(), style, softWrap = false).size.width
            }
        }
        Column(Modifier.fillMaxWidth().padding(vertical = historyGap),
            horizontalAlignment = Alignment.CenterHorizontally) {
            ends.forEachIndexed { index, end ->
                val start = if (index == 0) 0 else ends[index - 1]
                val part = name.subSequence(start, end).trimEdges()
                Row(horizontalArrangement = spacing, verticalAlignment = Alignment.CenterVertically) {
                    if (index == 0) city.status?.let {
                        val capital = it == CityStatus.Capital
                        val label = strings.text(if (capital) R.string.history_capital else R.string.history_region)
                        Icon(painterResource(if (capital) R.drawable.ic_capital else R.drawable.ic_regional_center),
                            null, tag("status").size(with(density) { marks.status.toDp() })
                                .semantics { text = AnnotatedString(label) }, tint = colors.onSurface)
                    }
                    if (part.isNotEmpty()) {
                        // Announce the complete original name once, regardless of visual line breaks.
                        val modifier = when {
                            ends.size == 1 -> tag("name")
                            index == 0 -> tag("name").semantics { text = name }
                            else -> tag("name-line-$index").clearAndSetSemantics {}
                        }
                        Text(part, modifier.weight(1f, fill = false), style = style, color = colors.onSurface)
                    }
                    if (index == ends.lastIndex && compact != null) {
                        val spoken = strings.text(R.string.history_population, city.population.toString())
                        Text(compact, tag("population").width(with(density) { marks.number.toDp() })
                            .semantics { text = AnnotatedString(spoken) },
                            style = style.populationStyle(), color = colors.onSurfaceVariant, maxLines = 1)
                        Icon(painterResource(R.drawable.ic_population), null,
                            tag("people").size(with(density) { marks.people.toDp() }), tint = colors.onSurfaceVariant)
                    }
                }
            }
            Box(Modifier.padding(top = historyGap)) { CountryCaption(city.countryName, tag("caption")) }
        }
    }
}

private fun AnnotatedString.trimEdges(): AnnotatedString {
    val start = text.indexOfFirst { !it.isWhitespace() }
    return if (start < 0) AnnotatedString("") else subSequence(start, text.indexOfLast { !it.isWhitespace() } + 1)
}
