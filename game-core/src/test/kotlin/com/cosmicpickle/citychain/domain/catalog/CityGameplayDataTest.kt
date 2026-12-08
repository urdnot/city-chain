package com.cosmicpickle.citychain.domain.catalog

import com.cosmicpickle.citychain.domain.model.City
import com.cosmicpickle.citychain.domain.model.GameLanguage
import org.junit.Assert.*
import org.junit.Test

class CityGameplayDataTest {
    @Test fun invalidIndicatorsCannotEnterTheCatalog() {
        val valid = rankedCity("1").data
        listOf("", " ").forEach { id ->
            assertThrows(IllegalArgumentException::class.java) { valid.copy(cityId = id) }
        }
        listOf(0, 5, Int.MIN_VALUE, Int.MAX_VALUE).forEach { level ->
            assertThrows(IllegalArgumentException::class.java) { valid.copy(difficulty = level) }
        }
        listOf(-0.01, 1.01, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY).forEach { rank ->
            assertThrows(IllegalArgumentException::class.java) { valid.copy(familiarityRank = rank) }
        }
        assertEquals(0.0, valid.copy(familiarityRank = 0.0).familiarityRank, 0.0)
        assertEquals(1.0, valid.copy(familiarityRank = 1.0).familiarityRank, 0.0)
    }

    @Test fun compositionRequiresMatchingIdentityAndLocalizedName() {
        val candidate = rankedCity("1", "Санкт-Петербург", aliases = listOf("Питер"))
        assertThrows(IllegalArgumentException::class.java) {
            candidate.copy(data = candidate.data.copy(cityId = "other"))
        }
        // Russian is the only current language; City already rejects an absent names map.
        assertThrows(IllegalArgumentException::class.java) {
            AICandidate(City("1", emptyMap()), candidate.data)
        }
        assertEquals(GameLanguage.Russian, candidate.data.language)
        assertEquals("Санкт-Петербург", candidate.canonicalName)
        assertEquals("1", candidate.cityId)
        assertTrue(AICandidate::class.java.declaredFields.none { it.type == City::class.java })
    }
}
