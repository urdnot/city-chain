package com.cosmicpickle.citychain.ui.game

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Density
import com.cosmicpickle.citychain.domain.model.GameLanguage
import kotlin.math.roundToInt

internal val GameLanguage.portraitReference: String? get() = when (this) {
    GameLanguage.Russian -> "Андорра-ла-Велья"
    GameLanguage.English -> "Andorra la Vella"
    GameLanguage.Ukrainian -> "Андорра-да-Велья"
    GameLanguage.Spanish -> null
}

internal val GameLanguage.referenceCountry: String get() = when (this) {
    GameLanguage.English -> "Andorra"
    GameLanguage.Russian, GameLanguage.Ukrainian -> "Андорра"
    GameLanguage.Spanish -> error("No portrait reference for Spanish")
}

// GeoNames 3041563. The bundled catalogue test detects changes without doing IO during layout.
internal const val AndorraPopulation = 20_430L
private val referencePopulation = requireNotNull(compactPopulation(AndorraPopulation)) + ","

internal fun referenceWidth(city: Int, caption: Int) = maxOf(city, caption)

internal fun TextMeasurer.portraitReferenceWidth(
    language: GameLanguage, style: TextStyle, captionStyle: TextStyle, density: Density,
): Int {
    val name = language.portraitReference ?: return 0
    val emphasized = AnnotatedString.Builder(name).apply {
        addStyle(SpanStyle(textDecoration = TextDecoration.Underline), name.lastIndex, name.length)
    }.toAnnotatedString()
    val prefix = with(density) { playerMoveMarkerSize(style) + historyGap.roundToPx() }
    val city = prefix + measure(emphasized, style, softWrap = false, density = density).size.width
    val numberWidth = captionTextWidth(referencePopulation, captionStyle, density)
    val caption = density.captionPrefixWidth(numberWidth, captionStyle) +
        captionTextWidth(language.referenceCountry, captionStyle, density)
    return referenceWidth(city, caption)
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
