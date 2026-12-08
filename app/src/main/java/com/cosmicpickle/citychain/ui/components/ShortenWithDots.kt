package com.cosmicpickle.citychain.ui.components

import java.text.BreakIterator
import java.util.Locale

/** Literal ASCII dots, not the single U+2026 produced by platform ellipsis. */
internal fun shortenWithDots(full: String, fits: (String) -> Boolean): String {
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
