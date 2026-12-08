package com.cosmicpickle.citychain.benchmark

import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.search.InMemoryPlayerCitiesLookup
import com.cosmicpickle.citychain.testing.syntheticCatalogProfiles
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Path

class MultilanguageCatalogTest {
    @Test fun realEnglishRulesReadTheSameProducerFixture() {
        val path = Path.of(System.getProperty("cityGameRoot")).resolve("test-fixtures/catalog/english-stage22.sqlite")
        val catalog = loadCatalog(path, GameLanguage.English)
        assertEquals(setOf("1", "2", "3", "5", "7"), catalog.cities.map { it.city.id }.toSet())
        val lookup = InMemoryPlayerCitiesLookup(catalog.cities.map { it.city }, catalog.version, GameLanguage.English, catalog.profile)
        assertEquals("2", lookup.findExact("ascii fallback").single().name.cityId)
        assertEquals("1", lookup.findExact("autre").single().name.cityId)
        assertTrue(lookup.findExact("москва").isEmpty())
        assertEquals("Russia", catalog.cities.first { it.city.id == "1" }.city.countryNames["en"])
    }
    @Test fun sameProducerFixtureLoadsSelectedNamesIndicatorsAndCountryBatch() {
        val root=Path.of(System.getProperty("cityGameRoot"))
        val path=root.resolve("test-fixtures/catalog/synthetic-mixed.sqlite")
        val ru=loadCatalog(path,GameLanguage.Russian,syntheticCatalogProfiles())
        val other=loadCatalog(path,GameLanguage.English,syntheticCatalogProfiles())
        assertEquals(setOf("1","2"),ru.cities.map { it.city.id }.toSet())
        assertEquals(setOf("2","3"),other.cities.map { it.city.id }.toSet())
        assertEquals(3,other.nameCount)
        val lookup=InMemoryPlayerCitiesLookup(other.cities.map { it.city },other.version,GameLanguage.English,other.profile)
        assertEquals("2",lookup.findExact("москва").single().name.cityId)
        assertEquals("2",lookup.findSimilar("qxx",1,null).single().name.cityId)
        assertEquals("Qxxz",other.cities.first().city.countryNames["en"])
        assertTrue(other.cities.all { it.familiarityRank in 0.0..1.0 && it.difficulty in 1..3 })
        assertThrows(IllegalArgumentException::class.java) { loadCatalog(path,GameLanguage.English) }
    }
}
