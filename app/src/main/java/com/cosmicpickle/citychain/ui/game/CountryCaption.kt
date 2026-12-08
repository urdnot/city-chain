package com.cosmicpickle.citychain.ui.game

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.ui.components.shortenWithDots
import com.cosmicpickle.citychain.ui.localization.gameStrings
import kotlin.math.roundToInt

// Visible bottom in each 24-unit vector, including the globe's stroke.
private fun peopleBaseline(size: Int) = (size * 20.6f / 24).roundToInt()
private fun globeBaseline(size: Int) = (size * 23f / 24).roundToInt()

internal fun TextMeasurer.captionHeight(style: TextStyle, density: Density): Int {
    val text = measure("Страна", style, density = density)
    val baseline = text.firstBaseline.roundToInt()
    val size = with(density) { style.fontSize.roundToPx() }
    return maxOf(baseline, globeBaseline(size)) +
        maxOf(text.size.height - baseline, size - peopleBaseline(size))
}

internal fun TextMeasurer.captionTextWidth(text: String, style: TextStyle, density: Density) =
    measure(text, style, softWrap = false, maxLines = 1, density = density).size.width

internal fun Density.captionPrefixWidth(numberWidth: Int, style: TextStyle): Int {
    val iconAndGap = style.fontSize.roundToPx() + historyGap.roundToPx()
    return if (numberWidth == 0) iconAndGap else 2 * iconAndGap + historyGap.roundToPx() + numberWidth
}

@Composable
internal fun CountryCaption(fullName: String, population: Long?, tag: (String) -> Modifier) {
    val style = MaterialTheme.typography.bodyMedium
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val number = remember(population) { compactPopulation(population)?.plus(",") }
    val iconSize = with(density) { style.fontSize.toDp() }
    BoxWithConstraints {
        val width = constraints.maxWidth
        val numberWidth = remember(number, style, density, direction, measurer) {
            number?.let { measurer.captionTextWidth(it, style, density) } ?: 0
        }
        val available = (width - density.captionPrefixWidth(numberWidth, style)).coerceAtLeast(0)
        val (display, countryWidth) = remember(fullName, available, style, density, direction, measurer) {
            fun measure(text: String) = measurer.captionTextWidth(text, style, density)
            val shown = shortenWithDots(fullName) { measure(it) <= available }
            shown to measure(shown).coerceAtMost(available)
        }
        // Give each paragraph its measured width so its layout and clipping bounds agree.
        Row(horizontalArrangement = Arrangement.spacedBy(historyGap)) {
            if (number != null) {
                val spoken = gameStrings().text(R.string.history_population, population.toString())
                Icon(painterResource(R.drawable.ic_population), null,
                    tag("people").size(iconSize).alignBy { peopleBaseline(it.measuredHeight) }, tint = color)
                Text(number, tag("population").width(with(density) { numberWidth.toDp() })
                    .alignByBaseline().semantics { text = AnnotatedString(spoken) },
                    style = style, color = color, maxLines = 1, softWrap = false)
            }
            Icon(painterResource(R.drawable.ic_country), null,
                tag("country").size(iconSize).alignBy { globeBaseline(it.measuredHeight) }, tint = color)
            Text(display, tag("caption").width(with(density) { countryWidth.toDp() })
                .alignByBaseline().semantics { text = AnnotatedString(fullName) },
                style = style, color = color, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
        }
    }
}
