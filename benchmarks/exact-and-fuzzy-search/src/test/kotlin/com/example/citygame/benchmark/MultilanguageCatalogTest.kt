package com.example.citygame.benchmark

import com.example.citygame.domain.model.*
import com.example.citygame.domain.search.InMemoryPlayerCitiesLookup
import com.example.citygame.testing.syntheticCatalogProfiles
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Path

class MultilanguageCatalogTest {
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
        assertTrue(other.cities.all { it.familiarityRank in 0.0..1.0 && it.difficulty in 1..4 })
        assertThrows(IllegalArgumentException::class.java) { loadCatalog(path,GameLanguage.English) }
    }
}
