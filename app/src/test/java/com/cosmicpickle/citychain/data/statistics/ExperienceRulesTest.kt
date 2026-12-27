package com.cosmicpickle.citychain.data.statistics

import org.junit.Assert.*
import org.junit.Test

class ExperienceRulesTest {
    private val rules = ExperienceRules(1000, 1, 100, 1.03, 1.02, 50, 100)

    @Test fun thresholdsMatchApprovedTable() {
        val expected = listOf(
            0L, 1000L, 2000L, 3100L, 4200L, 5300L, 6500L, 7700L, 8900L, 10200L,
            11500L, 12800L, 14200L, 15600L, 17100L, 18600L, 20200L, 21800L, 23500L, 25200L,
            27000L, 28800L, 30700L, 32600L, 34600L, 36600L, 38700L, 40900L, 43100L, 45400L,
            47800L, 50200L, 52700L, 55300L, 58000L, 60700L, 63500L, 66400L, 69400L, 72500L,
            75700L, 79000L, 82400L, 85900L, 89500L, 93200L, 97000L, 100900L, 104900L, 109000L,
            113300L, 117600L, 122000L, 126500L, 131100L, 135800L, 140600L, 145500L, 150500L, 155600L,
            160800L, 166100L, 171500L, 177000L, 182600L, 188300L, 194100L, 200100L, 206200L, 212400L,
            218700L, 225200L, 231800L, 238500L, 245300L, 252300L, 259400L, 266700L, 274100L, 281700L,
            289400L, 297300L, 305300L, 313500L, 321800L, 330300L, 339000L, 347900L, 356900L, 366100L,
            375500L, 385100L, 394900L, 404900L, 415100L, 425500L, 436100L, 446900L, 457900L, 469100L,
        )
        assertEquals(expected, rules.thresholds)
        assertEquals(469100L, rules.thresholds.last())
        val costs = rules.thresholds.zipWithNext { a, b -> b - a }
        assertTrue(costs.all { it > 0 && it % 100 == 0L })
        assertEquals(1000L, costs[0])
        assertEquals(1000L, costs[1])
        assertEquals(4300L, costs[49])
        assertEquals(4300L, costs[50])
        assertEquals(11200L, costs.last())
    }

    @Test fun everyLevelAndRankHasOwnInterval() {
        rules.thresholds.forEachIndexed { index, threshold ->
            val level = index + 1
            val result = rules.at(threshold)
            assertEquals(level, result.level)
            assertEquals(level / 10, result.rankIndex)
            if (index < 99) {
                val required = rules.thresholds[index + 1] - threshold
                assertEquals(0f, result.fraction, 0f)
                assertEquals(0L, result.earnedInLevel)
                assertEquals(required, result.requiredForLevel)
                val beforeNext = rules.at(rules.thresholds[index + 1] - 1)
                assertEquals(level, beforeNext.level)
                assertEquals(required - 1, beforeNext.earnedInLevel)
                assertEquals(1L, beforeNext.remainingXp)
            }
        }
        assertEquals(ExperienceLevel(100, 10, 0, null), rules.at(Long.MAX_VALUE))
        assertEquals(1f, rules.at(rules.thresholds.last()).fraction, 0f)
        assertEquals(ExperienceLevel(1, 0, 620, 1000), rules.at(620))
        assertEquals(.62f, rules.at(620).fraction, 0f)
        assertEquals(ExperienceLevel(3, 0, 500, 1100), rules.at(2500))
    }
}
