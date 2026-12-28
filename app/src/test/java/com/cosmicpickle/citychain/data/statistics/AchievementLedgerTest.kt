package com.cosmicpickle.citychain.data.statistics

import androidx.datastore.preferences.core.*
import com.cosmicpickle.citychain.domain.model.Difficulty
import org.junit.Assert.*
import org.junit.Test

class AchievementLedgerTest {
    private val prefs = mutablePreferencesOf()
    private var cards: Map<String, AchievementProgress> = emptyMap()
    private fun card(number: Int) = cards[achievementCatalog[number - 1].id] ?: AchievementProgress()
    private fun finish(mode: Difficulty = Difficulty.Easy, party: PartyAchievements = PartyAchievements(),
                       cities: AchievementCities = AchievementCities(), outcome: SessionOutcome = SessionOutcome.Victory,
                       lives: Int = 3, score: Long = 0, ending: Long = 0, length: Long = 0, country: Long = 0) {
        cards = AchievementLedger.merge(prefs, cards, AchievementResult(party, cities, lives),
            ModeSessionResult(mode, 0, 0, cities.count, lives == 3, 0, 0, 0, ending, length, country, 0, 0),
            SessionReward(score, outcome, 0, emptyList(), null, 0))
    }

    private fun cities(vararg pairs: Pair<String, Int>, offset: Int = 0) = AchievementCities().apply {
        for ((code, count) in pairs) repeat(count) { i ->
            add("$code-${i + offset}", XpAnswer(code, true, if (i%2 == 0) 9999L else 1000000L,
                ('a' + i%20), 'z', if (i%2 == 0) 4 else 10, true, 0, false),
                mapOf("PL" to XpContinent.Europe, "AU" to XpContinent.Oceania, "CA" to XpContinent.Americas,
                    "JP" to XpContinent.Asia, "NG" to XpContinent.Africa))
        }
    }

    @Test fun firstLongSurvivalGameAwardsAllReachedTiersAndKeepsLaterRecordsLocked() {
        finish(Difficulty.Medium, cities = cities("PL" to 150))
        val endurance = achievementCatalog.filter { it.metric == Metric.Endurance }
        val awards = newlyEarnedAchievementIds(emptyMap(), 1, cards, 1)
        assertEquals(listOf(40, 41), endurance.filter { it.id in awards }.map { it.number })
        val rows = PlayerProgress(achievements = cards).cards(1).associateBy { it.definition.number }
        for (number in 42..43) assertEquals(AchievementState.Hidden, rows.getValue(number).state)
        finish(Difficulty.Medium, cities = cities("PL" to 150))
        assertFalse(card(42).earned)
        finish(Difficulty.Medium, cities = cities("PL" to 300))
        assertTrue(card(42).earned)
        assertFalse(card(43).earned)
    }

    @Test fun independentVictoryTotalsAndStreaks() {
        repeat(4) { finish() }
        finish(Difficulty.Medium, outcome = SessionOutcome.Defeat)
        assertFalse(card(33).earned)
        finish()
        assertTrue(card(33).earned)
        assertFalse(card(27).earned)
        finish(outcome = SessionOutcome.Completed)
        repeat(24) { finish() }
        assertFalse(card(27).earned)
        finish()
        assertTrue(card(27).earned)
        assertEquals(1L, card(5).amount)
        finish(Difficulty.Medium, lives = 1)
        assertTrue(card(37).earned)
        assertFalse(card(36).earned)
        finish(Difficulty.Hard)
        assertTrue(card(5).earned)
        repeat(17) { finish(Difficulty.Medium) }
        assertFalse(card(2).earned)
        finish(Difficulty.Medium)
        assertTrue(card(2).earned)
        assertEquals(50L, card(3).amount)
    }

    @Test fun uniqueIdsAndBestCountryAreSharedAcrossSessions() {
        repeat(2) { finish(cities = cities("PL" to 15, "AU" to 12)) }
        assertEquals(27L, card(14).amount)
        assertEquals(15L, card(18).amount)
        assertEquals(54L, card(4).amount)
        finish(cities = cities("PL" to 50, "AU" to 49))
        assertEquals(99L, card(14).amount)
        assertFalse(card(14).earned)
        finish(cities = cities("AU" to 50))
        assertTrue(card(14).earned)
        finish(cities = cities("PL" to 99, "AU" to 99))
        assertFalse(card(18).earned)
        finish(cities = cities("AU" to 100))
        assertTrue(card(18).earned)
        assertEquals(100L, card(19).amount)
        finish(cities = cities("PL" to 100, offset = 99))
        assertFalse(card(19).earned)
        assertEquals(199L, card(19).amount)
        finish(cities = cities("PL" to 1, offset = 199))
        assertTrue(card(19).earned)
        assertFalse(prefs.asMap().keys.any { it.name.contains("local_") })
    }

    @Test fun geographicAndLengthRecordsNeverAddAcrossGames() {
        fun world(n: Int) = cities("PL" to 3, "AU" to 3, "JP" to 3, "NG" to 3, "CA" to n)
        repeat(2) { finish(cities = world(2)) }
        assertFalse(card(9).earned)
        finish(cities = world(3))
        assertTrue(card(9).earned)
        // The helper alternates short small towns and long million-plus cities, all capitals.
        for ((target, count) in listOf(22 to 20, 13 to 25, 23 to 29, 17 to 39, 15 to 60, 16 to 100)) {
            finish(cities = cities("PL" to count - 1))
            assertFalse("before $target", card(target).earned)
            finish(cities = cities("PL" to count))
            assertTrue("at $target", card(target).earned)
        }
    }

    @Test fun fiftyDifferentCountries() {
        finish(cities = cities(*(1..49).map { "c$it" to 1 }.toTypedArray()))
        finish(cities = cities("c49" to 1))
        assertFalse(card(10).earned)
        finish(cities = cities("c50" to 1))
        assertTrue(card(10).earned)
    }

    @Test fun scorePeakAndPaidHintVictoryUseDifferentBalances() {
        val assisted = PartyAchievements(peak = 25_000).hint(true)
        finish(party = assisted, score = 24_800, outcome = SessionOutcome.Completed)
        assertTrue(card(30).earned)
        assertFalse(card(32).earned)
        finish(party = assisted, score = 14_990)
        finish(party = PartyAchievements().hint(false), score = 15_000)
        assertFalse(card(32).earned)
        finish(party = assisted, score = 15_000)
        assertTrue(card(32).earned)
    }

    @Test fun threeAnsweredChangesMustBelongToOneGame() {
        finish(party = PartyAchievements(answeredChanges = 2))
        finish(party = PartyAchievements(answeredChanges = 1))
        assertFalse(card(31).earned)
        finish(party = PartyAchievements(answeredChanges = 3), outcome = SessionOutcome.Completed)
        assertTrue(card(31).earned)
    }

    @Test fun qualifyingWinsAccumulateDespiteInterruptions() {
        repeat(9) { finish() }
        finish(party = PartyAchievements().hint(false))
        finish(party = PartyAchievements().hint(true))
        finish(party = PartyAchievements().change('a'))
        finish(outcome = SessionOutcome.Completed)
        repeat(14) { finish(Difficulty.Medium) }
        finish(Difficulty.Medium, lives = 2)
        finish(Difficulty.Medium, outcome = SessionOutcome.Defeat)
        assertEquals(AchievementProgress(9), card(28))
        assertEquals(AchievementProgress(14), card(36))
        finish()
        finish(Difficulty.Medium)
        assertTrue(card(28).earned && card(36).earned)
    }

    @Test fun survivalUsesTheBestSingleSession() {
        for ((n, goal) in listOf(40 to 50, 41 to 150, 42 to 300, 43 to 1000)) {
            finish(Difficulty.Medium, cities = cities("PL" to goal - 1))
            assertFalse(card(n).earned)
            finish(Difficulty.Medium, cities = cities("PL" to goal))
            assertTrue(card(n).earned)
        }
    }

    @Test fun shieldTypesAccumulateEvenOnDefeatButAllTypesRequireOneVictory() {
        repeat(19) { finish(Difficulty.Hard, ending = 1, length = 1, country = 1, outcome = SessionOutcome.Defeat) }
        for (i in 51..53) assertEquals(AchievementProgress(19), card(i))
        finish(Difficulty.Hard, ending = 1, length = 1, country = 1, outcome = SessionOutcome.Defeat)
        for (i in 51..53) assertTrue(card(i).earned)
        finish(Difficulty.Hard, length = 2, country = 1)
        finish(Difficulty.Hard, ending = 2)
        assertEquals(AchievementProgress(2), card(54))
        assertEquals(65L, card(55).amount)
        finish(Difficulty.Hard, ending = 1, length = 1, country = 1)
        assertTrue(card(54).earned)
        assertEquals(68L, card(55).amount)
    }

    @Test fun shieldAndHitThresholdsAreIndependent() {
        for ((n, target) in listOf(48 to 3, 49 to 15, 50 to 50)) {
            fun hits(count: Int) = PartyAchievements(best = mapOf(Metric.Hits to count))
            finish(Difficulty.Hard, hits(target - 1))
            assertFalse(card(n).earned)
            finish(Difficulty.Hard, hits(target))
            assertTrue(card(n).earned)
        }
        for (total in 1..1000) {
            finish(Difficulty.Hard, ending = 1)
            assertEquals(total >= 75, card(55).earned)
            assertEquals(total >= 200, card(56).earned)
            assertEquals(total == 1000, card(57).earned)
        }
    }

    @Test fun reachEveryNonLevelGoalAndKeepItAcrossDefeats() {
        assertTrue(cards.isEmpty())
        val streaks = setOf(Metric.DifferentCountries, Metric.SameCountry, Metric.SameEnding,
            Metric.Growing, Metric.Loops, Metric.Unaided, Metric.Fast, Metric.Unbroken, Metric.Hits)
        val party = PartyAchievements(best = streaks.associateWith { metricLimits.getValue(it).toInt() },
            peak = 25_000, answeredChanges = 3)
        val all = cities("PL" to 1000, "CA" to 3, "AU" to 3, "JP" to 3, "NG" to 3,
            *(1..45).map { "c$it" to 1 }.toTypedArray())
        finish(party = party, cities = all)
        finish(party = party.hint(true), score = 15_000)
        repeat(30) { finish() }
        finish(Difficulty.Medium, party, all)
        repeat(30) { finish(Difficulty.Medium) }
        finish(Difficulty.Medium, lives = 1)
        repeat(334) { finish(Difficulty.Hard, party, ending = 1, length = 1, country = 1) }
        val earned = cards
        for (def in achievementCatalog.filter { it.metric != Metric.Level }) {
            assertTrue(def.id, cards[def.id]?.earned == true)
        }
        finish(outcome = SessionOutcome.Defeat)
        assertEquals(earned, cards)
    }
}
