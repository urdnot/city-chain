package com.cosmicpickle.citychain.ui.game

import java.text.BreakIterator
import java.util.Locale

/** Keeps the quoted game letter intact; [fits] measures each complete candidate, including dots. */
internal fun shortenInputCaption(full: String, quotedLetter: String?, fits: (String) -> Boolean): String {
    if (fits(full)) return full
    val prefix = if (quotedLetter == null) full else {
        require(full.endsWith(quotedLetter))
        full.removeSuffix(quotedLetter).trimEnd()
    }
    val ending = if (quotedLetter == null) "..." else "... $quotedLetter"
    val boundaries = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(prefix) }
    var end = boundaries.last()
    while (end != BreakIterator.DONE) {
        val candidate = prefix.substring(0, end).trimEnd() + ending
        if (fits(candidate)) return candidate
        end = boundaries.previous()
    }
    // There is no fitting representation at this width. Never silently discard the game letter.
    return ending
}
