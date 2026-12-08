package com.cosmicpickle.citychain.domain.search

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class BoundedLevenshteinTest {
    @Test fun matchesFullDpForDeterministicPairsAndThresholds() {
        val random = Random(401)
        val words = listOf("", "а", "аб", "ба", "москва", "мосвка", "санкт-петербург") +
            List(80) { buildString { repeat(random.nextInt(0, 15)) { append("абвгд"[random.nextInt(5)]) } } }
        for (a in words) for (b in words) {
            val expected = fullDistance(a, b)
            for (k in 0..3) {
                val actual = BoundedLevenshtein.distance(a, b, k)
                assertEquals("$a / $b, k=$k", if (expected <= k) EditDistance.WithinLimit(expected) else EditDistance.ExceedsLimit, actual)
            }
        }
    }

    @Test fun operationsAndOrdinaryTransposition() {
        listOf(Triple("", "", 0), Triple("", "аб", 2), Triple("а", "", 1), Triple("москва", "моска", 1),
            Triple("москва", "масква", 1), Triple("моск", "мокс", 2), Triple("москва", "москва", 0)).forEach { (a, b, distance) ->
            assertEquals(EditDistance.WithinLimit(distance), BoundedLevenshtein.distance(a, b, distance))
        }
        assertEquals(EditDistance.ExceedsLimit, BoundedLevenshtein.distance("моск", "мокс", 1))
        assertEquals(EditDistance.WithinLimit(1), BoundedLevenshtein.distance("а", "б", Int.MAX_VALUE))
        assertThrows(IllegalArgumentException::class.java) { BoundedLevenshtein.distance("а", "б", -1) }
    }

    private fun fullDistance(a: String, b: String): Int {
        val matrix = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) matrix[i][0] = i
        for (j in 0..b.length) matrix[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) matrix[i][j] = minOf(matrix[i - 1][j] + 1,
            matrix[i][j - 1] + 1, matrix[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        return matrix[a.length][b.length]
    }
}
