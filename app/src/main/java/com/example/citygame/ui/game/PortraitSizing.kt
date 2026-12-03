package com.example.citygame.ui.game

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Density
import com.example.citygame.domain.model.GameLanguage
import kotlin.math.roundToInt

internal val GameLanguage.portraitReference: String? get() = when (this) {
    GameLanguage.Russian -> "Андорра-ла-Велья"
    GameLanguage.English -> "Andorra la Vella"
    GameLanguage.Ukrainian -> "Андорра-да-Велья"
    GameLanguage.Spanish -> null
}

// GeoNames 3041563. The bundled catalogue test detects changes without doing IO during layout.
internal const val AndorraPopulation = 20_430L
private val referencePopulation = requireNotNull(compactPopulation(AndorraPopulation))

internal fun TextMeasurer.portraitReferenceWidth(name: String, style: TextStyle, density: Density): Int {
    val marks = historyMarks(style, density, hasStatus = true, population = referencePopulation)
    val emphasized = AnnotatedString.Builder(name).apply {
        addStyle(SpanStyle(textDecoration = TextDecoration.Underline), name.lastIndex, name.length)
    }.toAnnotatedString()
    return marks.prefix + measure(emphasized, style, softWrap = false, maxLines = 1, density = density).size.width +
        marks.suffix
}

/**
 * Each candidate width represents a density multiplier (available width / candidate).
 * Validate the physical text and section sizes before selecting the largest fitting multiplier.
 */
internal fun fittingContentWidth(width: Int, reference: Int, savedScale: Float?, fits: (Int) -> Boolean): Int {
    if (reference !in 1 until width || !fits(width)) return width
    // Validate a restored result on both sides, including wraps and system font changes.
    if (savedScale != null && savedScale.isFinite() && savedScale >= 1f) {
        val saved = (width / savedScale).roundToInt().coerceIn(reference, width)
        if (fits(saved) && (saved == reference || !fits(saved - 1))) return saved
    }
    if (fits(reference)) return reference
    var low = reference
    var high = width
    while (low < high) {
        val middle = low + (high - low) / 2
        if (fits(middle)) high = middle else low = middle + 1
    }
    return low
}
