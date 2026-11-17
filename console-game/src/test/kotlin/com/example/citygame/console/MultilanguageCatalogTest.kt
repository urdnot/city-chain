package com.example.citygame.console

import com.example.citygame.domain.model.*
import com.example.citygame.testing.syntheticCatalogProfiles
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Path

class MultilanguageCatalogTest {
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
