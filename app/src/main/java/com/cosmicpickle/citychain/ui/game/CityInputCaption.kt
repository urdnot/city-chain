package com.cosmicpickle.citychain.ui.game

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.cosmicpickle.citychain.ui.theme.LocalCitiesSemanticColors

internal fun highlightedCaption(
    display: String, quotedLetter: String?, letter: String?, accent: Color?,
): AnnotatedString = buildAnnotatedString {
    append(display)
    if (!letter.isNullOrEmpty() && quotedLetter != null && display.endsWith(quotedLetter)) {
        val offset = quotedLetter.indexOf(letter)
        if (offset >= 0) {
            val start = display.length - quotedLetter.length + offset
            if (accent != null) addStyle(SpanStyle(color = accent), start, start + letter.length)
            if (letter == "*") addStyle(centeredActionStar, start, start + letter.length)
        }
    }
}

/** The editor supplies the full accessible name; this caption only masks the top outline. */
@Composable
internal fun CityInputCaption(
    fullLabel: String,
    quotedLetter: String?,
    letter: String?,
    modifier: Modifier = Modifier,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val style = MaterialTheme.typography.labelMedium
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    // Reserve the same outer clearance on both sides, including the background's padding.
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        val textWidth = (constraints.maxWidth - with(density) { 4.dp.roundToPx() } * 2).coerceAtLeast(0)
        val display = remember(fullLabel, quotedLetter, textWidth, style, density, direction, measurer) {
            shortenInputCaption(fullLabel, quotedLetter) { candidate ->
                measurer.measure(candidate, style, softWrap = false, maxLines = 1).size.width <= textWidth
            }
        }
        val accent = LocalCitiesSemanticColors.current.captionLetter?.copy(alpha = color.alpha)
        val caption = remember(display, quotedLetter, letter, accent) {
            highlightedCaption(display, quotedLetter, letter, accent)
        }
        Text(caption,
            Modifier.background(MaterialTheme.colorScheme.background).padding(horizontal = 4.dp)
                .clearAndSetSemantics { testTag = "city-input-label" },
            style = style, color = color,
            maxLines = 1, softWrap = false, onTextLayout = onTextLayout)
    }
}
