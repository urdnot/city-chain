package com.cosmicpickle.citychain.domain.engine

import com.cosmicpickle.citychain.domain.catalog.AICandidate
import com.cosmicpickle.citychain.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class EngineCountryMetadataTest {
    @Test fun startExactAliasAndAiCarryTranslationsWithoutChangingGameResults() {
        val plain = EngineFixture()
        val countries = listOf("Россия", "Греция", "США")
        val cities = plain.entries.mapIndexed { i, entry ->
            City(entry.cityId, mapOf(GameLanguage.Russian to CityNames(entry.canonicalName,
                if (i == 1) listOf("Афин") else emptyList())), countryNames = mapOf("ru" to countries[i]))
        }
        for (input in listOf("Афины", "Афин")) {
            val f = EngineFixture(plain.entries, cities)
            f.start()
            assertEquals("Россия", f.engine.snapshot()!!.history.moves.single().city.countryNames["ru"])
            f.submit(input)
            assertEquals(input, f.engine.snapshot()!!.history.moves.last().playedName)
            val after = (f.aiMove() as EngineResult.Applied).snapshot
            assertEquals(countries, after.history.moves.map { it.city.countryNames["ru"] })
            val reference = EngineFixture().also { it.start(); it.submit("Афины"); it.aiMove() }.engine.snapshot()!!
            assertEquals(reference.usedCityIds, after.usedCityIds)
            assertEquals(reference.humanScore, after.humanScore)
            assertEquals(reference.status, after.status)
            assertEquals(reference.requiredFirstLetter, after.requiredFirstLetter)
            assertEquals(reference.history.moves.map { it.points }, after.history.moves.map { it.points })
        }
    }
}
