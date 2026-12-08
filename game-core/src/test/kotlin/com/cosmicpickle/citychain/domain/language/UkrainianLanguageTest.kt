package com.cosmicpickle.citychain.domain.language

import com.cosmicpickle.citychain.domain.scoring.ScoreTargets
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.catalog.*
import com.cosmicpickle.citychain.domain.search.*
import com.cosmicpickle.citychain.domain.engine.*
import com.cosmicpickle.citychain.domain.ai.RandomSource
import org.junit.Assert.*
import org.junit.Test

class UkrainianLanguageTest {
    private val profile = GameLanguageProfiles.ukrainian
    @Test fun ukrainianSearchAndGameUseTheSameProfile() {
        val language=GameLanguage.Ukrainian
        val cities=listOf("Київ","Варшава","Афіни").mapIndexed { i,name -> City("${i+1}",mapOf(language to CityNames(name))) }
        val lookup=InMemoryPlayerCitiesLookup(cities,"uk-fixture",language)
        val resolver=CityNameResolver(lookup,profile)
        assertTrue(resolver.resolve("КИЇВ") is NameResolution.Exact)
        assertTrue(resolver.resolve("Варшва",'в') is NameResolution.Fuzzy)
        assertSame(NameResolution.NoMatch,resolver.resolve("Варшва",'а'))
        val data=InMemoryAICitiesStore(cities.map { AICandidate(it,CityGameplayData(it.id,language,if(it.id=="3") 3 else 1,.9)) },"uk-fixture",language,profile)
        val engine=GameEngine(ScoreTargets(1, 1, 1), lookup,data,data,RandomSource { .999999 },profile.rulesVersion,profile)
        val started=engine.startSession(CommandHeader("s","uk-fixture",0),SessionConfig(language,Difficulty.Easy,profile.rulesVersion,"uk-fixture")) as EngineResult.Applied
        assertEquals("Київ",started.snapshot.history.moves.single().playedName)
        val human=engine.submitHumanMove(CommandHeader("h","uk-fixture",started.snapshot.revision),"Варшава") as EngineResult.Applied
        assertTrue(human.snapshot.history.moves.last().points>0)
        val won=engine.makeAiMove(CommandHeader("a","uk-fixture",human.snapshot.revision)) as EngineResult.Applied
        assertSame(GameStatus.AwaitingFinishOrContinue,won.snapshot.status)
        val continued=engine.continueAfterVictory(CommandHeader("c","uk-fixture",won.snapshot.revision)) as EngineResult.Applied
        assertEquals(Difficulty.Hard,continued.snapshot.effectiveAiDifficulty)
        assertEquals("Афіни",continued.snapshot.history.moves.last().playedName)
    }
    @Test fun normalizationAndOriginalRanges() {
        mapOf("Ґадяч" to "гадяч", "Київ" to "київ", "Чернівці" to "чернівці", "і\u0308" to "ї",
            "И\u0306" to "й", "--’’Львів’--" to "львів", "А--’’Б" to "а-'б", "А-'-Б" to "а-'-б",
            " А\u00a0 - Б " to "а-б").forEach { (raw, key) ->
            assertEquals(raw, NameNormalizationResult.Success(key), profile.normalizer.normalize(raw))
        }
        listOf("Київ2", "Орёл", "Олтинко`л", "Львовъ", "ABC", "Київ😀", "а\u0301", "--'' ").forEach {
            assertTrue(it, profile.normalizer.normalize(it) is NameNormalizationResult.InvalidName)
        }
        assertNotEquals(profile.normalizer.normalize("А-Б"), profile.normalizer.normalize("А'Б"))
        assertNotEquals(profile.normalizer.normalize("А Б"), profile.normalizer.normalize("А'Б"))
        assertEquals(CitySymbolResult.Found('ї', LetterRange(0, 2)), profile.letterRules.firstSymbol("І\u0308ва"))
        assertEquals(CitySymbolResult.Found('г', LetterRange(2, 3)), profile.letterRules.firstSymbol("’ Ґадяч"))
    }
    @Test fun playableLettersAndVersions() {
        mapOf("Стрий" to 'р', "Чернівці" to 'і', "Київ" to 'в', "Ґадяч" to 'ч').forEach { (raw, expected) ->
            assertEquals(expected, (profile.letterRules.lastSymbol(raw) as CitySymbolResult.Found).letter)
        }
        assertSame(CitySymbolResult.NoPlayableLetter, profile.letterRules.lastSymbol("Иїйь"))
        assertEquals('и', (profile.letterRules.firstSymbol("Иїйь") as CitySymbolResult.Found).letter)
        assertSame(profile, GameLanguageProfiles.production.require(GameLanguage.Ukrainian, profile.rulesVersion, profile.normalizationVersion))
        try {
            GameLanguageProfiles.production.require(GameLanguage.Ukrainian, profile.rulesVersion, "unknown")
            fail("Unsupported profile accepted")
        } catch (_: IllegalArgumentException) { }
    }
}
