package com.example.citygame.ui.game

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import com.example.citygame.ui.localization.gameStrings
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.citygame.R

private val gap = 4.dp
private val spacing = Arrangement.spacedBy(gap, Alignment.CenterHorizontally)
private fun TextStyle.populationStyle() = copy(fontSize = fontSize * .7f, lineHeight = lineHeight * .7f)

// A taller second line can use the row's outer padding before it affects portrait scaling.
internal data class CaptionSpace(val country: Int, val population: Int, val padding: Int) {
    val total = maxOf(country + 2 * padding, population)
    fun outerPadding(inline: Boolean) = total - if (inline) maxOf(country, population) else country
}

internal fun captionSpace(measurer: TextMeasurer, city: TextStyle, caption: TextStyle, density: Density) =
    CaptionSpace(
        measurer.measure("Страна", caption, density = density).size.height,
        measurer.measure("1.2M", city.populationStyle(), density = density).size.height,
        with(density) { gap.roundToPx() },
    )

internal enum class PopulationLine { Name, Country, Separate }

internal fun populationLine(width: Int, nameWithStatus: Int, minimumCaption: Int, extra: Int) = when {
    nameWithStatus + extra <= width -> PopulationLine.Name
    minimumCaption + extra <= width -> PopulationLine.Country
    else -> PopulationLine.Separate
}

@Composable
internal fun HistoryDetails(city: PlayedCity, style: TextStyle, tag: (String) -> Modifier) {
    val colors = MaterialTheme.colorScheme
    val strings = gameStrings()
    // Leave contrast headroom for the carousel's 90% opacity and notebook grid.
    val muted = lerp(colors.onSurfaceVariant, colors.onSurface, .15f)
    val density = LocalDensity.current
    val caption = MaterialTheme.typography.bodyMedium
    val small = style.populationStyle()
    val measurer = rememberTextMeasurer()
    val compact = remember(city.population) { compactPopulation(city.population) }
    val name = playedText(city, colors.error)
    val icon = with(density) { style.fontSize.toDp() }
    val people = with(density) { small.fontSize.toDp() }
    val numberWidth = remember(compact, small, measurer) {
        compact?.let { measurer.measure(it, small, softWrap = false).size.width } ?: 0
    }
    val spaceForCaption = remember(measurer, style, caption, density) {
        captionSpace(measurer, style, caption, density)
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = constraints.maxWidth
        val line = remember(width, city, style, caption, density, measurer) {
            if (compact == null) null else with(density) {
                val space = gap.roundToPx()
                val prefix = if (city.status == null) 0 else icon.roundToPx() + space
                val nameWidth = measurer.measure(name, style, softWrap = false).size.width
                val minimum = minOf(measurer.measure(city.countryName, caption, softWrap = false).size.width,
                    measurer.measure("...", caption, softWrap = false).size.width)
                val suffix = numberWidth + people.roundToPx() + 2 * space
                populationLine(width, prefix + nameWidth, minimum, suffix)
            }
        }
        val population: @Composable () -> Unit = {
            if (compact != null) {
                val spoken = strings.text(R.string.history_population, city.population.toString())
                Row(horizontalArrangement = spacing, verticalAlignment = Alignment.CenterVertically) {
                    Text(compact, tag("population").width(with(density) { numberWidth.toDp() })
                        .semantics { text = AnnotatedString(spoken) },
                        style = small, color = muted, maxLines = 1)
                    Icon(painterResource(R.drawable.ic_population), null,
                        tag("people").size(people), tint = muted)
                }
            }
        }
        val padding = spaceForCaption.outerPadding(line == PopulationLine.Country)
        val outer = with(density) {
            Modifier.padding(top = (padding / 2).toDp(), bottom = (padding - padding / 2).toDp())
        }
        Column(Modifier.fillMaxWidth().then(outer), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(gap)) {
            Row(horizontalArrangement = spacing, verticalAlignment = Alignment.CenterVertically) {
                city.status?.let {
                    val capital = it == CityStatus.Capital
                    val label = strings.text(if (capital) R.string.history_capital else R.string.history_region)
                    Icon(painterResource(if (capital) R.drawable.ic_capital else R.drawable.ic_regional_center),
                        null, Modifier.align(Alignment.Top)
                            .padding(top = with(density) { (style.lineHeight.toDp() - icon) / 2 })
                            .then(tag("status")).size(icon).semantics { text = AnnotatedString(label) },
                        tint = colors.onSurface)
                }
                Text(name, tag("name").weight(1f, fill = false), style = style, color = colors.onSurface)
                if (line == PopulationLine.Name) population()
            }
            Row(horizontalArrangement = spacing,
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f, fill = false)) {
                    CountryCaption(city.countryName, tag("caption"), inline = line == PopulationLine.Country)
                }
                if (line == PopulationLine.Country) population()
            }
            if (line == PopulationLine.Separate) population()
        }
    }
}
