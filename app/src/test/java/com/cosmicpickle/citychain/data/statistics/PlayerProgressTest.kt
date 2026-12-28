package com.cosmicpickle.citychain.data.statistics

import com.cosmicpickle.citychain.domain.model.Difficulty
import org.junit.Assert.*
import org.junit.Test

class PlayerProgressTest {
    @Test fun rewardsUseTheEarnedStateAndActualLevel() {
        val partial = mapOf("no_borders" to AchievementProgress(49), "level_50" to AchievementProgress(50, true))
        assertTrue(startingRewards(emptyMap(), 1).isEmpty())
        assertTrue(startingRewards(partial, 9).isEmpty())
        for (level in listOf(10, 49)) {
            assertEquals(listOf(StartingReward.TextHint), startingRewards(partial, level))
        }
        val earned = achievementCatalog.associate { it.id to AchievementProgress(it.goal ?: 1L, true) }
        assertEquals(listOf(StartingReward.TextHint, StartingReward.Joker, StartingReward.Skip,
            StartingReward.ChangeLetter, StartingReward.Life, StartingReward.Life), startingRewards(earned, 50))
    }

    @Test fun initialProgressIsIndependentOfGameScores() {
        val progress = PlayerProgress()
        assertEquals(0L, progress.totalXp)
        assertTrue(Difficulty.entries.all { progress.sessionsFor(it) == 0L })
        assertEquals((1..57).toList(), progress.cards(1).map { it.definition.number })
        assertTrue(progress.cards(1).all { it.state == AchievementState.Hidden && it.fraction == null })
    }

    @Test fun sortByStateAndPreserveCompleteProgress() {
        val progress = PlayerProgress(1000, achievements = mapOf(
            "wins_10" to AchievementProgress(15), "first_step" to AchievementProgress(1, true),
            "cities_1000" to AchievementProgress(1001, true),
        ))
        val cards = progress.cards(2)
        val leading = listOf(2, 6, 1, 4)
        assertEquals(leading + ((1..57) - leading.toSet()), cards.map { it.definition.number })
        assertEquals(listOf(.3f, .2f, null, 1f, null), cards.take(5).map { it.fraction })
        assertEquals(1000L, cards[3].visibleAmount)
        assertEquals(4, progress.cards(50).count { it.state == AchievementState.Earned })
        assertEquals(5, progress.cards(100).count { it.state == AchievementState.Earned })
    }

    @Test fun comparesExactRatiosAndBreaksTiesByCatalogNumber() {
        fun order(cities: Long) = PlayerProgress(achievements = mapOf(
            "easy_wins_10" to AchievementProgress(9),
            "cities_1000" to AchievementProgress(cities),
            "wins_10" to AchievementProgress(15),
        )).cards(1).take(3).map { it.definition.number }
        assertEquals(listOf(4, 2, 27), order(301))
        assertEquals(listOf(2, 4, 27), order(300))
        assertEquals(listOf(2, 27, 4), order(299))
    }

    private fun cardsFor(vararg totals: Pair<Metric, Long>): List<AchievementCard> {
        val amounts = totals.toMap()
        val achievements = achievementCatalog.associate { definition ->
            val amount = amounts[definition.metric] ?: 0L
            val goal = definition.goal ?: 1L
            definition.id to AchievementProgress(minOf(amount, goal), amount >= goal)
        }
        return PlayerProgress(achievements = achievements).cards(1)
    }

    @Test fun onlyNearestCumulativeGoalIsRevealedEvenAtOneThousandth() {
        fun cards(wins: Long, local: Long, shields: Long) = cardsFor(
            Metric.Wins to wins, Metric.LocalCities to local, Metric.Shields to shields, Metric.Cities to 1L)
        fun started(cards: List<AchievementCard>) =
            cards.filter { it.state == AchievementState.Started }.map { it.definition.number }.toSet()
        val first = cards(49, 99, 74)
        assertEquals(setOf(2, 4, 18, 55), started(first))
        assertEquals(.001f, first.single { it.definition.number == 4 }.fraction)
        assertEquals(setOf(3, 4, 19, 56), started(cards(50, 100, 75)))
        assertEquals(setOf(4, 57), started(cards(100, 200, 200)))
        assertEquals(setOf(4), started(cards(100, 200, 1000)))
    }

    @Test fun battleWinsAdvanceIndependentlyFromShieldTypesAndTotal() {
        fun started(wins: Long) = cardsFor(Metric.BattleWins to wins, Metric.LengthShield to 1L, Metric.Shields to 1L)
            .filter { it.state == AchievementState.Started }.map { it.definition.number }.sorted()
        assertEquals(listOf(45, 52, 55), started(1))
        assertEquals(listOf(46, 52, 55), started(10))
        assertEquals(listOf(47, 52, 55), started(50))
        assertEquals(listOf(52, 55), started(100))
    }

    @Test fun levelsRevealOneGoalButAwardAllCrossedThresholds() {
        fun next(level: Int) = PlayerProgress().cards(level).singleOrNull { it.state == AchievementState.Started }
            ?.definition?.number
        assertEquals(listOf(null, 6, 7, 8, null), listOf(1, 2, 10, 50, 100).map(::next))
        assertEquals(listOf("level_10", "level_50", "level_100"),
            newlyEarnedAchievementIds(emptyMap(), 1, emptyMap(), 100))
    }

    @Test fun allRecordsAndBinaryGoalsStayLockedUntilEarned() {
        val incomplete = achievementCatalog.filter { it.kind != AchievementKind.Cumulative }
            .associate { it.id to AchievementProgress(it.goal?.minus(1) ?: 0) }
        val cards = PlayerProgress(achievements = incomplete).cards(1)
        assertEquals(57, cards.size)
        assertTrue(cards.all { it.state == AchievementState.Hidden && it.visibleAmount == null && it.fraction == null })
        val earned = PlayerProgress(achievements = incomplete.mapValues { it.value.copy(earned = true) }).cards(1)
        assertEquals(33, earned.count { it.state == AchievementState.Earned })
        for (number in listOf(31, 32, 33, 54)) {
            val card = earned.single { it.definition.number == number }
            assertEquals(AchievementState.Earned, card.state)
            assertEquals(if (number <= 32) null else 1f, card.fraction)
        }
    }

    @Test fun knownAwardsPrecedeOlderAwardsWithoutRevealingOtherCards() {
        val progress = PlayerProgress(achievements = mapOf(
            "first_step" to AchievementProgress(1, true),
            "wins_10" to AchievementProgress(50, true),
            "cities_1000" to AchievementProgress(1000, true),
            "wins_100" to AchievementProgress(50),
        ), earnedOrder = listOf("unknown", "wins_100", "level_50", "cities_1000", "all_modes", "wins_10", "cities_1000"))
        fun earned(level: Int) = progress.cards(level).filter { it.state == AchievementState.Earned }
            .map { it.definition.number }
        assertEquals(listOf(4, 2, 1, 6), earned(10))
        assertEquals(listOf(7, 4, 2, 1, 6), earned(50))
        assertEquals(AchievementState.Hidden, progress.cards(10).single { it.definition.number == 5 }.state)
        assertEquals(AchievementState.Started, progress.cards(10).single { it.definition.number == 3 }.state)
    }
}
