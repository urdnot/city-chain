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
                       lives: Int = 3, ending: Long = 0, length: Long = 0, country: Long = 0) {
        cards = AchievementLedger.merge(prefs, cards, AchievementResult(party, cities, lives),
            ModeSessionResult(mode, 0, 0, cities.count, lives == 3, 0, 0, 0, ending, length, country, 0, 0), outcome)
    }

    private fun cities(vararg pairs: Pair<String, Int>, offset: Int = 0) = AchievementCities().apply {
        for ((code, count) in pairs) repeat(count) { i ->
            add("$code-${i + offset}", XpAnswer(code, true, if (i%2 == 0) 9999L else 1000000L,
                ('a' + i%20), 'z', if (i%2 == 0) 4 else 10, true, 0, false),
                mapOf("PL" to XpContinent.Europe, "AU" to XpContinent.Oceania, "CA" to XpContinent.Americas,
                    "JP" to XpContinent.Asia, "NG" to XpContinent.Africa))
        }
    }

    @Test fun independentVictoryTotalsAndStreaks() {
        repeat(4) { finish() }
        finish(Difficulty.Medium, outcome = SessionOutcome.Defeat)
        assertFalse(card(33).earned)
        finish()
        assertTrue(card(33).earned)
        assertFalse(card(27).earned)
        finish(outcome = SessionOutcome.Completed)
        repeat(5) { finish() }
        assertTrue(card(2).earned && card(27).earned)
        assertEquals(1L, card(5).amount)
        finish(Difficulty.Medium, lives = 1)
        assertTrue(card(37).earned)
        assertFalse(card(36).earned)
        finish(Difficulty.Medium)
        assertTrue(card(36).earned)
        finish(Difficulty.Hard)
        assertTrue(card(5).earned)
        assertEquals(13L, card(3).amount)
    }

    @Test fun uniqueIdsAndBestCountryAreSharedAcrossSessions() {
        repeat(2) { finish(cities = cities("PL" to 15, "AU" to 12)) }
        assertEquals(27L, card(14).amount)
        assertEquals(15L, card(18).amount)
        assertEquals(54L, card(4).amount)
        finish(cities = cities("PL" to 49, "AU" to 49))
        assertEquals(49L, card(18).amount)
        assertTrue(card(14).earned)
        finish(cities = cities("AU" to 50))
        assertTrue(card(18).earned)
        assertEquals(50L, card(19).amount)
        finish(cities = cities("PL" to 51, offset = 49))
        assertTrue(card(19).earned)
        assertFalse(prefs.asMap().keys.any { it.name.contains("local_") })
    }

    @Test fun onePartyConditionsAndRestrictedWins() {
        finish(party = PartyAchievements(peak = 10000).hint(true).change('a').copy(answeredChange = true))
        assertTrue(card(30).earned && card(31).earned && card(32).earned)
        assertFalse(card(28).earned)
        finish(Difficulty.Hard, length = 2, country = 1)
        finish(Difficulty.Hard, ending = 1)
        assertEquals(2L, card(54).amount)
        assertEquals(4L, card(55).amount)
        finish(Difficulty.Hard, ending = 1, length = 1, country = 1)
        assertTrue(card(54).earned)
        finish(Difficulty.Medium, cities = cities("PL" to 100))
        finish(Difficulty.Medium, cities = cities("PL" to 90))
        assertEquals(100L, card(43).amount)
        assertFalse(card(42).earned)
        assertTrue(card(41).earned)
    }

    @Test fun reachEveryNonLevelGoalAndKeepItAcrossDefeats() {
        assertTrue(cards.isEmpty())
        val party = PartyAchievements(best = metricLimits.mapValues { it.value.toInt() }, peak = 10000, answeredChange = true)
        val all = cities("PL" to 1000, "CA" to 1, "AU" to 1, "JP" to 1, "NG" to 1,
            *(1..21).map { "c$it" to 1 }.toTypedArray())
        finish(party = party, cities = all)
        finish(party = party.hint(true))
        repeat(10) { finish() }
        finish(Difficulty.Medium, party, all)
        repeat(10) { finish(Difficulty.Medium, lives = 1) }
        finish(Difficulty.Hard, party, ending = 1, length = 1, country = 1)
        repeat(250) { finish(Difficulty.Hard, length = 4) }
        val earned = cards
        for (def in achievementCatalog.filter { it.metric != Metric.Level }) {
            assertTrue(def.id, cards[def.id]?.earned == true)
        }
        finish(outcome = SessionOutcome.Defeat)
        assertEquals(earned, cards)
    }
}
