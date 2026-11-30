package com.example.citygame.ui.game

import com.example.citygame.domain.model.GameLanguage
import kotlin.math.roundToInt

internal val GameLanguage.portraitReference: String? get() = when (this) {
    GameLanguage.Russian -> "Андорра-ла-Велья"
    GameLanguage.English -> "Andorra la Vella"
    GameLanguage.Ukrainian -> "Андорра-да-Велья"
    GameLanguage.Spanish -> null
}

/**
 * Measure the sections in their original units at a narrower content width, then enlarge
 * them uniformly to fill the real width. Each integer width is one distinct layout.
 */
internal fun fittingContentWidth(width: Int, reference: Int, savedScale: Float?, fits: (Int) -> Boolean): Int {
    if (reference !in 1 until width || !fits(width)) return width
    // Validate a restored result on both sides, including wraps and system font changes.
    if (savedScale != null && savedScale.isFinite() && savedScale >= 1f) {
        val saved = (width / savedScale).roundToInt().coerceIn(reference, width)
        if (fits(saved) && (saved == reference || !fits(saved - 1))) return saved
    }
    var low = reference
    var high = width
    while (low < high) {
        val middle = low + (high - low) / 2
        if (fits(middle)) high = middle else low = middle + 1
    }
    return low
}
