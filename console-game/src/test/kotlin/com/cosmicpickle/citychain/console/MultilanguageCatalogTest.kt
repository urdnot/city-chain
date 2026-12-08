package com.cosmicpickle.citychain.console

import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.testing.syntheticCatalogProfiles
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Path

class MultilanguageCatalogTest {
    @Test fun realEnglishRulesLoadTheProducerFixtureWithoutRawEnglishNames() {
        val path = Path.of("test-fixtures/catalog/english-stage22.sqlite")
        val english = ConsoleCatalogLoader.load(path, GameLanguage.English)
        val russian = ConsoleCatalogLoader.load(path, GameLanguage.Russian)
        assertEquals(setOf("1", "2", "3", "5", "7"), english.cities.map { it.id }.toSet())
        assertEquals("2", english.playerLookup.findExact("ascii fallback").single().name.cityId)
        assertEquals("1", english.playerLookup.findExact("autre").single().name.cityId)
        assertTrue(english.playerLookup.findExact("москва").isEmpty())
        assertEquals("1", russian.playerLookup.findExact("москва").single().name.cityId)
        assertEquals(GameLanguage.English, english.config(Difficulty.Easy).language)
        assertTrue(english.indicators.values.all { it.language == GameLanguage.English })
    }
    @Test fun sharedFormatTwoFixtureHasIndependentViewsAndNoNameFallback() {
        val path=Path.of("test-fixtures/catalog/synthetic-mixed.sqlite")
        val ru=ConsoleCatalogLoader.load(path,GameLanguage.Russian,syntheticCatalogProfiles())
        val other=ConsoleCatalogLoader.load(path,GameLanguage.English,syntheticCatalogProfiles())
        assertEquals(setOf("1","2"),ru.cities.map { it.id }.toSet())
        assertEquals(setOf("2","3"),other.cities.map { it.id }.toSet())
        assertEquals("1",ru.playerLookup.findExact("москва").single().name.cityId)
        assertEquals("2",other.playerLookup.findExact("москва").single().name.cityId)
        assertEquals("2",other.playerLookup.findSimilar("qxx",1,null).single().name.cityId)
        assertTrue(ru.playerLookup.findExact("qxxq").isEmpty())
        assertEquals("Qxxz",other.cities.first().countryNames["en"])
        assertEquals(GameLanguage.English,other.config(Difficulty.Easy).language)
        assertTrue(other.indicators.values.all { it.language == GameLanguage.English })
        assertThrows(IllegalArgumentException::class.java) { ConsoleCatalogLoader.load(path,GameLanguage.English) }
    }
}
