package com.cosmicpickle.citychain.domain.ai

import com.cosmicpickle.citychain.domain.catalog.testCity

import com.cosmicpickle.citychain.domain.catalog.*
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.search.*
import com.cosmicpickle.citychain.domain.validation.*
import org.junit.Assert.*
import org.junit.Test

class DifficultyProfileTest {
    @Test fun explicitProfilesProduceNestedSetsIncludingExactUpperBoundary() {
        val entries = (1..3).map { rankedCity("$it", difficulty = it) }
        val store = InMemoryAICitiesStore(entries, "v1")
        val expected = listOf(
            Triple(Difficulty.Easy, 1, 6600L),
            Triple(Difficulty.Medium, 2, 9900L),
            Triple(Difficulty.Hard, 3, 16500L),
        )
        expected.forEach { (mode, max, targets) ->
            val profile = DifficultyProfile.forDifficulty(mode)
            assertEquals(max, profile.maxCityDifficulty)
            assertEquals(targets, testScoreTargets.targetFor(mode))
            val selected = buildList {
                store.visitCandidates(AICandidateQuery('м', profile.maxCityDifficulty)) { add(it.cityId) }
            }
            assertEquals((1..max).map { "$it" }, selected)
        }
    }

    @Test fun homonymsKeepSeparateIdentities() {
        val store = InMemoryAICitiesStore(listOf(
            rankedCity("a", difficulty = 2), rankedCity("b", difficulty = 3),
        ), "v1")
        val selected = buildList { store.visitCandidates(AICandidateQuery('м', 3)) { add(it.cityId) } }
        assertEquals(listOf("a", "b"), selected)
    }

    @Test fun easyAiLimitDoesNotRestrictHumanValidation() {
        val rare = rankedCity("athens", "Афины", difficulty = 3, rank = 0.1)
        val store = InMemoryAICitiesStore(listOf(rare), "v1")
        var aiCandidates = 0
        store.visitCandidates(AICandidateQuery('а', DifficultyProfile.forDifficulty(Difficulty.Easy).maxCityDifficulty)) {
            aiCandidates++
        }
        assertEquals(0, aiCandidates)
        val config = SessionConfig(GameLanguage.Russian, Difficulty.Easy, "rules-4", "v1")
        val moscow = rankedCity("moscow").testCity()
        val session = GameSession.newGame("session", config).withAcceptedHistory(listOf(
            Move(Player.App, moscow, config.language, 'а', LetterRange(5, 6)),
        ))
        val validator = PlayerMoveValidator(
            CityNameResolver(InMemoryPlayerCitiesLookup(listOf(rare.testCity()), "v1")), "rules-4",
        )
        val result = validator.validate("Афины", ValidationContext(session, 0))
        assertTrue(result is ValidationResult.AcceptedCandidate)
        assertEquals("athens", (result as ValidationResult.AcceptedCandidate).candidate.cityId)
        assertEquals(0L, session.humanScore)
    }
}
