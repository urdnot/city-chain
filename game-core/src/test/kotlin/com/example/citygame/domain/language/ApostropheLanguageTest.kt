package com.example.citygame.domain.language

import com.example.citygame.domain.ai.RandomSource
import com.example.citygame.domain.catalog.*
import com.example.citygame.domain.engine.*
import com.example.citygame.domain.model.*
import com.example.citygame.domain.search.*
import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class ApostropheLanguageTest {
    @Test fun glyphsSpacesRepetitionsAndOriginalRanges() {
        for (profile in listOf(GameLanguageProfiles.russian, GameLanguageProfiles.english)) {
            val a = if (profile.language == GameLanguage.Russian) "А" else "A"
            val b = if (profile.language == GameLanguage.Russian) "Б" else "B"
            fun key(input: String) = (profile.normalizer.normalize(input) as NameNormalizationResult.Success).key
            for (glyph in listOf("'", "’", "ʼ")) {
                assertEquals("${a.lowercase()}'${b.lowercase()}", key(" $a $glyph $b "))
                assertEquals(a.lowercase(), key(" $glyph $a $glyph "))
                assertEquals("${a.lowercase()}'${b.lowercase()}", key("$a$glyph$glyph$b"))
                assertEquals("${a.lowercase()}-'${b.lowercase()}", key("$a - $glyph $b"))
                assertEquals(key("$a$glyph$b"), key(key("$a$glyph$b")))
                assertEquals(CitySymbolResult.Found(a.lowercase(Locale.ROOT).single(), LetterRange(1, 2)), profile.letterRules.firstSymbol("$glyph$a$glyph"))
            }
            assertEquals(4, listOf("$a'$b", "$a-$b", "$a $b", "$a$b").map(::key).distinct().size)
            assertTrue(profile.normalizer.normalize(" ' - ’ ʼ ") is NameNormalizationResult.InvalidName)
            val original = Locale.getDefault()
            try {
                Locale.setDefault(Locale.forLanguageTag("tr-TR"))
                assertEquals("${a.lowercase(Locale.ROOT)}'${b.lowercase(Locale.ROOT)}", key("$a’$b"))
            } finally { Locale.setDefault(original) }
        }
        assertEquals(CitySymbolResult.Found('р', LetterRange(3, 4)), GameLanguageProfiles.russian.letterRules.lastSymbol("Тверь’"))
        assertEquals(CitySymbolResult.Found('а', LetterRange(2, 3)), GameLanguageProfiles.russian.letterRules.lastSymbol("А’аьъыйʼ"))
        assertEquals(CitySymbolResult.Found('е', LetterRange(2, 4)), GameLanguageProfiles.russian.letterRules.lastSymbol("А’е\u0308"))
        assertEquals(CitySymbolResult.Found('a', LetterRange(5, 6)), GameLanguageProfiles.english.letterRules.lastSymbol("Halifaxʼ"))
        assertEquals(CitySymbolResult.Found('s', LetterRange(2, 3)), GameLanguageProfiles.english.letterRules.lastSymbol("Æ’ßx"))
        assertEquals(NameNormalizationResult.Success("tau"), GameLanguageProfiles.english.normalizer.normalize("Ta`u"))
        assertTrue(GameLanguageProfiles.russian.normalizer.normalize("А‘Б") is NameNormalizationResult.InvalidName)
    }

    @Test fun versionsStoredKeysAndUnknownPairsAreExplicit() {
        val profiles = GameLanguageProfiles.production
        assertEquals(listOf(GameLanguage.Russian, GameLanguage.English, GameLanguage.Ukrainian), profiles.languages)
        assertEquals(NameNormalizationResult.Success("johns"), GameLanguageProfiles.legacyEnglish.normalizer.normalize("John’s"))
        assertEquals(NameNormalizationResult.Success("john's"), profiles.require(GameLanguage.English).normalizer.normalize("John’s"))
        assertTrue(GameLanguageProfiles.legacyRussian.normalizer.normalize("А'Б") is NameNormalizationResult.InvalidName)
        assertSame(GameLanguageProfiles.legacyEnglish, profiles.require(GameLanguage.English, GameLanguageProfiles.LEGACY_ENGLISH_VERSION, GameLanguageProfiles.LEGACY_ENGLISH_VERSION))
        assertThrows(IllegalArgumentException::class.java) { profiles.require(GameLanguage.English, GameLanguageProfiles.LEGACY_ENGLISH_VERSION, GameLanguageProfiles.ENGLISH_VERSION) }
        assertThrows(IllegalArgumentException::class.java) { profiles.require(GameLanguage.Russian, "unknown", "unknown") }
        validateStoredName(GameLanguageProfiles.legacyEnglish, "John’s", "johns", "j", "s", 5, 6)
        validateStoredName(GameLanguageProfiles.english, "John’s", "john's", "j", "s", 5, 6)
        assertThrows(IllegalArgumentException::class.java) { validateStoredName(GameLanguageProfiles.legacyEnglish, "John’s", "corrupt", "j", "s", 5, 6) }
    }

    @Test fun exactFuzzyAndEngineUseOneProfileAndPreservePlayedDisplay() {
        for (profile in listOf(GameLanguageProfiles.russian, GameLanguageProfiles.english)) {
            val language = profile.language
            val display = if (language == GameLanguage.Russian) "А’Б" else "A’B"
            val start = City("1", mapOf(language to CityNames(if (language == GameLanguage.Russian) "Москва" else "Ankara")))
            val alias = display + if (language == GameLanguage.Russian) "вгд" else "cde"
            val human = City("2", mapOf(language to CityNames(display, listOf(alias))))
            val cities = listOf(start, human)
            val lookup = InMemoryPlayerCitiesLookup(cities, "apostrophe", language, profile)
            val resolver = CityNameResolver(lookup, profile)
            for (glyph in listOf("'", "’", "ʼ")) assertEquals("2", (resolver.resolve(display.replace("’", glyph)) as NameResolution.Exact).candidates.single().name.cityId)
            assertSame(NameResolution.NoMatch, resolver.resolve(display.replace("’", "")))
            assertTrue(resolver.resolve(alias.replace("’", "")) is NameResolution.Fuzzy)
            val data = cities.associate { it.id to CityGameplayData(it.id, language, 1, .8) }
            val gameplay = object : CityGameplayLookup {
                override val language = profile.language
                override val catalogVersion = "apostrophe"
                override fun find(cityId: String) = data[cityId]
            }
            val ai = InMemoryAICitiesStore(listOf(AICandidate(start, data.getValue("1"))), "apostrophe", language, profile)
            val engine = GameEngine(lookup, gameplay, ai, RandomSource { 0.0 }, profile.rulesVersion, profile)
            val started = engine.startSession(CommandHeader("start", "s", 0), SessionConfig(language, Difficulty.Easy, profile.rulesVersion, "apostrophe")) as EngineResult.Applied
            val move = engine.submitHumanMove(CommandHeader("human", "s", started.snapshot.revision), display.replace("’", "ʼ")) as EngineResult.Applied
            assertEquals(display, move.snapshot.history.moves.last().playedName)
            assertEquals(LetterRange(2, 3), move.snapshot.history.moves.last().letterRange)
        }
    }
}
