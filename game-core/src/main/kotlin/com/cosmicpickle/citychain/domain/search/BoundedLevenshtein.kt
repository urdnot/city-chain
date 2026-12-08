package com.cosmicpickle.citychain.domain.search

import kotlin.math.abs

sealed interface EditDistance {
    data class WithinLimit(val value: Int) : EditDistance
    data object ExceedsLimit : EditDistance
}

/** Ordinary Levenshtein: adjacent transpositions have no special operation. */
object BoundedLevenshtein {
    fun distance(a: String, b: String, maxDistance: Int): EditDistance {
        require(maxDistance >= 0) { "maxDistance must be nonnegative" }
        if (abs(a.length - b.length) > maxDistance) return EditDistance.ExceedsLimit
        if (a.isEmpty()) return EditDistance.WithinLimit(b.length)
        if (b.isEmpty()) return EditDistance.WithinLimit(a.length)
        val limit = minOf(maxDistance, maxOf(a.length, b.length))
        val beyond = limit + 1
        var previous = IntArray(b.length + 1) { if (it <= limit) it else beyond }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current.fill(beyond)
            if (i <= limit) current[0] = i
            var rowMinimum = current[0]
            val bandEnd = minOf(b.length.toLong(), i.toLong() + limit).toInt()
            for (j in maxOf(1, i - limit)..bandEnd) {
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1,
                    previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1).coerceAtMost(beyond)
                rowMinimum = minOf(rowMinimum, current[j])
            }
            if (rowMinimum > limit) return EditDistance.ExceedsLimit
            val swap = previous; previous = current; current = swap
        }
        return previous[b.length].let { if (it <= limit) EditDistance.WithinLimit(it) else EditDistance.ExceedsLimit }
    }
}
