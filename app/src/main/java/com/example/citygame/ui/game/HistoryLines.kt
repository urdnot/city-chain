package com.example.citygame.ui.game

import java.text.BreakIterator
import java.util.Locale

/** End offsets in the original name. A final empty range is the last-resort population row. */
internal fun historyLineEnds(
    name: String, width: Int, prefix: Int, suffix: Int,
    measure: (start: Int, end: Int) -> Int,
): List<Int> {
    val end = name.length
    if (end == 0 || prefix + measure(0, end) + suffix <= width) return listOf(end)

    val chars = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(name) }
    val breaks = BreakIterator.getLineInstance(Locale.ROOT).apply { setText(name) }
    val boundaries = generateSequence(chars.first()) { chars.next().takeUnless { it == BreakIterator.DONE } }.toList()
    val letters = boundaries.dropLast(1).filter { Character.isLetter(name.codePointAt(it)) }
    val tail = letters.takeLast(2).firstOrNull() ?: boundaries[maxOf(0, boundaries.lastIndex - 2)]
    val last = letters.lastOrNull() ?: boundaries[boundaries.lastIndex - 1]
    val result = mutableListOf<Int>()
    var start = 0
    while (start < end) {
        val room = width - if (start == 0) prefix else 0
        val remaining = measure(start, end)
        if (remaining + suffix <= room) break

        // Reserve two letters for the population whenever they fit on a fresh line.
        val keep = when {
            suffix == 0 -> end
            tail > start && measure(tail, end) + suffix <= width -> tail
            last > start && measure(last, end) + suffix <= width -> last
            else -> end
        }
        // Only the population overflows: the split is already known. Otherwise find
        // the longest fitting fragment, preferring a natural break within it.
        val split = if (remaining <= room) keep else {
            val first = boundaries.binarySearch(start) + 1
            var low = first
            var high = boundaries.binarySearch(keep)
            while (low < high) {
                val mid = (low + high + 1) / 2
                if (measure(start, boundaries[mid]) <= room) low = mid else high = mid - 1
            }
            (low downTo first).asSequence().map { boundaries[it] }
                .firstOrNull { breaks.isBoundary(it) || name[it - 1] == '-' } ?: boundaries[low]
        }
        result.add(split)
        start = split
        while (start < end && name[start].isWhitespace()) start = chars.following(start)
    }
    if (result.lastOrNull() != end || suffix > 0) result.add(end)
    return result
}
