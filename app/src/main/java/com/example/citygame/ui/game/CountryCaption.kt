package com.example.citygame.ui.game

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import java.text.BreakIterator
import java.util.Locale

/** Literal ASCII dots, not the single U+2026 produced by platform ellipsis. */
internal fun shortenCountryName(full: String, fits: (String) -> Boolean): String {
    if (fits(full)) return full
    val boundaries = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(full) }
    var end = boundaries.last()
    while (end != BreakIterator.DONE) {
        val candidate = full.substring(0, end) + "..."
        if (fits(candidate)) return candidate
        end = boundaries.previous()
    }
    return "..." // Degenerate width smaller than the suffix itself is clipped by Text.
}

@Composable
internal fun CountryCaption(fullName: String, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.bodyMedium.copy(textAlign = TextAlign.Center)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = constraints.maxWidth
        // Width is natural layout width, independent of the scrolling row's graphicsLayer scale.
        val display = remember(fullName, width, style, density, direction, measurer) {
            shortenCountryName(fullName) { candidate ->
                measurer.measure(candidate, style, softWrap = false, maxLines = 1).size.width <= width
            }
        }
        Text(display, modifier.fillMaxWidth().semantics { text = AnnotatedString(fullName) },
            style = style, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
    }
}
