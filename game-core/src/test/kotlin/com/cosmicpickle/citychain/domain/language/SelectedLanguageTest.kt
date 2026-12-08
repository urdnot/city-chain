package com.cosmicpickle.citychain.domain.language

import com.cosmicpickle.citychain.domain.scoring.ScoreTargets
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.search.*
import com.cosmicpickle.citychain.domain.catalog.*
import com.cosmicpickle.citychain.domain.ai.RandomSource
import com.cosmicpickle.citychain.domain.engine.*
import org.junit.Assert.*
import org.junit.Test

class SelectedLanguageTest {
    private val profile = syntheticProfile()
    private val language = profile.language
    private fun city(id: String, name: String) = City(id, mapOf(language to CityNames(name)))

    @Test fun exactFuzzyAliasesRangesAndLanguageIsolationUseInjectedProfile() {
        val source = City("1", mapOf(language to CityNames("Qxxq", listOf("Qxxqz"))))
        val ruOnly = City("2", mapOf(GameLanguage.Russian to CityNames("Москва")))
        val lookup = InMemoryPlayerCitiesLookup(listOf(source, ruOnly), "fixture", language, profile)
        val resolver = CityNameResolver(lookup, profile)
        val alias = (resolver.resolve(" qXxQz ") as NameResolution.Exact).candidates.single().name
        assertEquals("Qxxqz", alias.playedName)
        assertEquals('q', alias.lastSymbol.letter)
        assertEquals(LetterRange(3, 4), alias.lastSymbol.range)
        assertEquals("1", (resolver.resolve("Qxzqz", 'q') as NameResolution.Fuzzy).candidates.single().name.cityId)
        assertSame(NameResolution.NoMatch, resolver.resolve("Qxzqz", 'x'))
        assertTrue(resolver.resolve("Москва") is NameResolution.Invalid)
        assertTrue(lookup.findExact("москва").isEmpty())
        assertThrows(IllegalArgumentException::class.java) { CityNameResolver(lookup, GameLanguageProfiles.russian) }
        assertThrows(UnsupportedGameLanguage::class.java) { InMemoryPlayerCitiesLookup(listOf(source), "fixture", GameLanguage.Spanish) }
    }

    @Test fun engineUsesSelectedLettersIndicatorsAndPinsLanguage() {
        val first = city("1", "Qqqx")
        val next = city("2", "Xxxq")
        val hard = city("3", "Qxqx")
        val lookup = InMemoryPlayerCitiesLookup(listOf(first, next, hard), "fixture", language, profile)
        val data = InMemoryAICitiesStore(listOf(first, next, hard).map { AICandidate(it, CityGameplayData(it.id, language, if (it.id == "3") 3 else 1, .9)) },
            "fixture", language, profile)
        val engine = GameEngine(ScoreTargets(1, 1, 1), lookup, data, data, RandomSource { .999999 }, profile.rulesVersion, profile)
        val config = SessionConfig(language, Difficulty.Easy, profile.rulesVersion, "fixture")
        val started = engine.startSession(CommandHeader("start", "fixture", 0), config) as EngineResult.Applied
        assertEquals(language, started.snapshot.config.language)
        assertEquals('x', started.snapshot.requiredFirstLetter)
        val accepted = engine.submitHumanMove(CommandHeader("human", "fixture", started.snapshot.revision), "Xxxq") as EngineResult.Applied
        assertEquals(language, accepted.snapshot.config.language)
        assertEquals('q', accepted.snapshot.requiredFirstLetter)
        assertEquals(2, accepted.snapshot.history.moves.size)
        assertTrue(accepted.snapshot.humanScore > 0)
        val won = engine.makeAiMove(CommandHeader("ai", "fixture", accepted.snapshot.revision)) as EngineResult.Applied
        assertSame(GameStatus.AwaitingFinishOrContinue, won.snapshot.status)
        val continued = engine.continueAfterVictory(CommandHeader("continue", "fixture", won.snapshot.revision)) as EngineResult.Applied
        assertEquals(language, continued.snapshot.config.language)
        assertEquals(profile.rulesVersion, continued.snapshot.config.rulesVersion)
        assertEquals(Difficulty.Hard, continued.snapshot.effectiveAiDifficulty)
        assertEquals("3", continued.snapshot.history.moves.last().city.id)
    }

    @Test fun incompatibleProfileVersionCannotCreateSession() {
        val lookup = InMemoryPlayerCitiesLookup(emptyList(), "fixture", language, profile)
        val data = InMemoryAICitiesStore(emptyList(), "fixture", language, profile)
        val engine = GameEngine(ScoreTargets(1, 1, 1), lookup, data, data, RandomSource { error("No random call") }, "other", profile)
        val result = engine.startSession(CommandHeader("s", "fixture", 0), SessionConfig(language, Difficulty.Easy, "other", "fixture"))
        assertTrue(result is EngineResult.Failed)
        assertNull(engine.snapshot())
    }
}
