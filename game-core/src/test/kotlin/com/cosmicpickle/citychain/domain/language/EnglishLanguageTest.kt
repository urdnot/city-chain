package com.cosmicpickle.citychain.domain.language

import com.cosmicpickle.citychain.domain.scoring.ScoreTargets
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.search.*
import com.cosmicpickle.citychain.domain.catalog.*
import com.cosmicpickle.citychain.domain.ai.RandomSource
import com.cosmicpickle.citychain.domain.engine.*
import org.junit.Assert.*
import org.junit.Test

class EnglishLanguageTest {
    private val profile = GameLanguageProfiles.english
    @Test fun normalizationLettersAndOriginalRanges() {
        val examples = mapOf("Kraków" to "krakow", "Malmö" to "malmo", "Łódź" to "lodz", "New York" to "new york",
            "Mexico City" to "mexico city", "St. John's" to "st john's", "Aix-en-Provence" to "aix-en-provence",
            " ÆŒØŁẞÐÞ " to "aeoeolssdth", " SA\u0303O  –  Paulo " to "sao-paulo", "Ta`u" to "tau")
        examples.forEach { (input, key) -> assertEquals(input, NameNormalizationResult.Success(key), profile.normalizer.normalize(input)) }
        mapOf("Halifax" to 'a', "Bordeaux" to 'u', "Phoenix" to 'i', "foo-x" to 'o', "Nice" to 'e', "ABXX" to 'b').forEach { (s, letter) ->
            assertEquals(letter, (profile.letterRules.lastSymbol(s) as CitySymbolResult.Found).letter)
        }
        assertEquals(LetterRange(1, 3), (profile.letterRules.lastSymbol("Ae\u0301x") as CitySymbolResult.Found).range)
        assertEquals(CitySymbolResult.Found('e', LetterRange(0, 1)), profile.letterRules.lastSymbol("æ"))
        assertEquals('x', (profile.letterRules.firstSymbol("Xian") as CitySymbolResult.Found).letter)
        assertSame(CitySymbolResult.NoPlayableLetter, profile.letterRules.lastSymbol("XXX"))
        listOf("Paris123", "Paris١", "Москва", "Paris😀", "\u0301a", "---", "a\u200Bb").forEach {
            assertTrue(it, profile.normalizer.normalize(it) is NameNormalizationResult.InvalidName)
        }
        assertNotEquals(profile.normalizer.normalize("New York"), profile.normalizer.normalize("New-York"))
    }

    @Test fun englishSearchEngineAndContinueUseTheSameProfile() {
        val language = GameLanguage.English
        fun city(id: String, name: String, aliases: List<String> = emptyList()) = City(id, mapOf(language to CityNames(name, aliases)))
        val first = city("1", "Halifax", listOf("Halifaxe"))
        val human = city("2", "Ankara")
        val hard = city("3", "Athens")
        val cities = listOf(first, human, hard)
        val lookup = InMemoryPlayerCitiesLookup(cities, "en-test", language)
        val resolver = CityNameResolver(lookup, profile)
        assertEquals("1", (resolver.resolve("HALIFAXE") as NameResolution.Exact).candidates.first().name.cityId)
        assertTrue(resolver.resolve("Ankra", 'a') is NameResolution.Fuzzy)
        assertSame(NameResolution.NoMatch, resolver.resolve("Ankra", 'b'))
        val data = InMemoryAICitiesStore(cities.map { AICandidate(it, CityGameplayData(it.id, language, if (it.id == "3") 3 else 1, .9)) }, "en-test", language, profile)
        val engine = GameEngine(ScoreTargets(1, 1, 1), lookup, data, data, RandomSource { .999999 }, profile.rulesVersion, profile)
        val started = engine.startSession(CommandHeader("s", "en-test", 0), SessionConfig(language, Difficulty.Easy, profile.rulesVersion, "en-test")) as EngineResult.Applied
        assertEquals("1", started.snapshot.history.moves.single().city.id)
        val move = engine.submitHumanMove(CommandHeader("h", "en-test", started.snapshot.revision), "Ankara") as EngineResult.Applied
        val won = engine.makeAiMove(CommandHeader("a", "en-test", move.snapshot.revision)) as EngineResult.Applied
        assertSame(GameStatus.AwaitingFinishOrContinue, won.snapshot.status)
        val continued = engine.continueAfterVictory(CommandHeader("c", "en-test", won.snapshot.revision)) as EngineResult.Applied
        assertEquals(language, continued.snapshot.config.language)
        assertEquals(Difficulty.Hard, continued.snapshot.effectiveAiDifficulty)
        assertEquals("3", continued.snapshot.history.moves.last().city.id)
    }
}
