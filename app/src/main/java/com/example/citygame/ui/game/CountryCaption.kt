package com.example.citygame.ui.game

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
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
import com.example.citygame.ui.components.shortenWithDots

@Composable
internal fun CountryCaption(fullName: String, modifier: Modifier = Modifier, inline: Boolean = false) {
    val style = MaterialTheme.typography.bodyMedium.copy(textAlign = TextAlign.Center)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    BoxWithConstraints {
        val width = constraints.maxWidth
        // Width is natural layout width, independent of the scrolling row's graphicsLayer scale.
        val display = remember(fullName, width, style, density, direction, measurer) {
            shortenWithDots(fullName) { candidate ->
                measurer.measure(candidate, style, softWrap = false, maxLines = 1).size.width <= width
            }
        }
        val size = if (inline) {
            val pixels = measurer.measure(display, style, softWrap = false).size.width
            Modifier.width(with(density) { pixels.toDp() })
        } else Modifier.fillMaxWidth()
        Text(display, modifier.then(size).semantics { text = AnnotatedString(fullName) },
            style = style, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
    }
}
