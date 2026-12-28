package com.cosmicpickle.citychain.data.statistics

import com.cosmicpickle.citychain.domain.model.Difficulty
import org.junit.Assert.*
import org.junit.Test

class PlayerProgressTest {
    @Test fun initialProgressIsIndependentOfGameScores() {
        val progress = PlayerProgress()
        assertEquals(0L, progress.totalXp)
        assertTrue(Difficulty.entries.all { progress.sessionsFor(it) == 0L })
        assertEquals((1..57).toList(), progress.cards(1).map { it.definition.number })
        assertTrue(progress.cards(1).all { it.state == AchievementState.Hidden && it.fraction == null })
    }

    @Test fun sortByStateAndPreserveCompleteProgress() {
        val progress = PlayerProgress(1000, achievements = mapOf(
            "wins_10" to AchievementProgress(3), "first_step" to AchievementProgress(1, true),
            "cities_1000" to AchievementProgress(1001, true),
        ))
        val cards = progress.cards(2)
        val leading = listOf(2, 6, 7, 8, 1, 4)
        assertEquals(leading + ((1..57) - leading.toSet()), cards.map { it.definition.number })
        assertEquals(listOf(.3f, .2f, .04f, .02f, null, 1f, null), cards.take(7).map { it.fraction })
        assertEquals(1000L, cards[5].visibleAmount)
        assertEquals(4, progress.cards(50).count { it.state == AchievementState.Earned })
        assertEquals(5, progress.cards(100).count { it.state == AchievementState.Earned })
    }

    @Test fun comparesExactRatiosAndBreaksTiesByCatalogNumber() {
        fun order(cities: Long) = PlayerProgress(achievements = mapOf(
            "easy_wins_10" to AchievementProgress(3),
            "cities_1000" to AchievementProgress(cities),
            "wins_100" to AchievementProgress(30),
        )).cards(1).take(3).map { it.definition.number }
        assertEquals(listOf(4, 3, 27), order(301))
        assertEquals(listOf(3, 4, 27), order(300))
        assertEquals(listOf(3, 27, 4), order(299))
    }

    @Test fun knownAwardsPrecedeOlderAwardsWithoutRevealingOtherCards() {
        val progress = PlayerProgress(achievements = mapOf(
            "first_step" to AchievementProgress(1, true),
            "wins_10" to AchievementProgress(10, true),
            "cities_1000" to AchievementProgress(1000, true),
            "wins_100" to AchievementProgress(10),
        ), earnedOrder = listOf("unknown", "wins_100", "level_50", "cities_1000", "all_modes", "wins_10", "cities_1000"))
        fun earned(level: Int) = progress.cards(level).filter { it.state == AchievementState.Earned }
            .map { it.definition.number }
        assertEquals(listOf(4, 2, 1, 6), earned(10))
        assertEquals(listOf(7, 4, 2, 1, 6), earned(50))
        assertEquals(AchievementState.Hidden, progress.cards(10).single { it.definition.number == 5 }.state)
        assertEquals(AchievementState.Started, progress.cards(10).single { it.definition.number == 3 }.state)
    }
}
