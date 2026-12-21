package com.cosmicpickle.citychain.ui.game

import java.text.BreakIterator
import java.util.Locale

/** End offsets in the original name. */
internal fun historyLineEnds(
    name: String, width: Int, prefix: Int, gameLetterStart: Int,
    measure: (start: Int, end: Int) -> Int,
): List<Int> {
    val end = name.length
    if (end == 0 || prefix + measure(0, end) <= width) return listOf(end)

    val chars = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(name) }
    val breaks = BreakIterator.getLineInstance(Locale.ROOT).apply { setText(name) }
    val boundaries = generateSequence(chars.first()) { chars.next().takeUnless { it == BreakIterator.DONE } }.toList()
    val separator = name.indexOfLast { it.isWhitespace() || it.isHistoryHyphen() }
    val tailStart = if (separator >= 0) {
        boundaries.first { it > separator }
    } else {
        boundaries.lastOrNull { it < gameLetterStart && Character.isLetter(name.codePointAt(it)) } ?: 0
    }
    val wrapEnd = tailStart.takeIf {
        it in 1 until end && name.substring(0, it).isNotBlank() && name.substring(it).isNotBlank() &&
            measure(it, end) <= width
    } ?: end
    val result = mutableListOf<Int>()
    var start = 0
    val finalBoundary = boundaries.binarySearch(wrapEnd)
    while (start < wrapEnd) {
        val room = width - if (start == 0) prefix else 0
        if (measure(start, wrapEnd) <= room) break
        val first = boundaries.binarySearch(start) + 1
        var low = first
        var high = finalBoundary
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (measure(start, boundaries[mid]) <= room) low = mid else high = mid - 1
        }
        val split = (low downTo first).asSequence().map { boundaries[it] }
            .firstOrNull { breaks.isBoundary(it) || name[it - 1].isHistoryHyphen() } ?: boundaries[low]
        result.add(split)
        start = split
        while (start < wrapEnd && name[start].isWhitespace()) start = chars.following(start)
    }
    if (wrapEnd != end && result.lastOrNull() != wrapEnd) result.add(wrapEnd)
    if (result.lastOrNull() != end) result.add(end)
    return result
}

private fun Char.isHistoryHyphen() = this == '-' || this == '\u2010' || this == '\u2011'
