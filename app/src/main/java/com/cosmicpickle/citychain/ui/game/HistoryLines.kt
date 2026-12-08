package com.cosmicpickle.citychain.ui.game

import java.text.BreakIterator
import java.util.Locale

/** End offsets in the original name. */
internal fun historyLineEnds(
    name: String, width: Int, prefix: Int,
    measure: (start: Int, end: Int) -> Int,
): List<Int> {
    val end = name.length
    if (end == 0 || prefix + measure(0, end) <= width) return listOf(end)

    val chars = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(name) }
    val breaks = BreakIterator.getLineInstance(Locale.ROOT).apply { setText(name) }
    val boundaries = generateSequence(chars.first()) { chars.next().takeUnless { it == BreakIterator.DONE } }.toList()
    val result = mutableListOf<Int>()
    var start = 0
    while (start < end) {
        val room = width - if (start == 0) prefix else 0
        if (measure(start, end) <= room) break
        val first = boundaries.binarySearch(start) + 1
        var low = first
        var high = boundaries.lastIndex
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (measure(start, boundaries[mid]) <= room) low = mid else high = mid - 1
        }
        val split = (low downTo first).asSequence().map { boundaries[it] }
            .firstOrNull { breaks.isBoundary(it) || name[it - 1] == '-' } ?: boundaries[low]
        result.add(split)
        start = split
        while (start < end && name[start].isWhitespace()) start = chars.following(start)
    }
    if (result.lastOrNull() != end) result.add(end)
    return result
}
