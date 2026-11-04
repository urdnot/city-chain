package com.example.citygame.domain.model

import org.junit.Assert.*
import org.junit.Test

class CityTest {
    @Test fun protectsNamesAndAliasesFromSourceAndReturnedReferences() {
        val aliases = mutableListOf("Альтернативное имя")
        val localized = CityNames("Город", aliases)
        val names = mutableMapOf(GameLanguage.Russian to localized)
        val city = City("city", names)
        aliases.clear()
        names.clear()
        assertEquals(listOf("Альтернативное имя"), city.names.getValue(GameLanguage.Russian).aliases)
        assertThrows(UnsupportedOperationException::class.java) {
            (city.names as MutableMap).clear()
        }
        assertThrows(UnsupportedOperationException::class.java) {
            (localized.aliases as MutableList).add("Новая запись")
        }
    }

    @Test fun homonymsKeepSeparateIdentitiesAndUnknownMetadata() {
        val cities = listOf(TestCities.homonymA, TestCities.homonymB)
        assertEquals(2, cities.map { it.id }.toSet().size)
        assertEquals(1, cities.map { it.names.getValue(GameLanguage.Russian).canonicalName }.toSet().size)
        assertEquals(listOf("Другое имя"), cities.first().names.getValue(GameLanguage.Russian).aliases)
        assertNull(cities.last().population)
        assertNull(cities.last().location)
    }

    @Test fun rejectsInvalidNamesIdsAndPopulation() {
        listOf("", " \t").forEach { blank ->
            assertThrows(IllegalArgumentException::class.java) { CityNames(blank) }
            assertThrows(IllegalArgumentException::class.java) { CityNames("Город", listOf(blank)) }
            assertThrows(IllegalArgumentException::class.java) { City(blank, TestCities.moscow.names) }
        }
        assertThrows(IllegalArgumentException::class.java) { City("id", emptyMap()) }
        assertThrows(IllegalArgumentException::class.java) { City("id", TestCities.moscow.names, population = -1) }
        assertEquals(0L, City("id", TestCities.moscow.names, population = 0).population)
    }

    @Test fun rejectsNonFiniteAndOutOfBoundsCoordinatesButAllowsBoundaries() {
        listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -90.001, 90.001).forEach { latitude ->
            assertThrows(IllegalArgumentException::class.java) { GeoPoint(latitude, 0.0) }
        }
        listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -180.001, 180.001).forEach { longitude ->
            assertThrows(IllegalArgumentException::class.java) { GeoPoint(0.0, longitude) }
        }
        assertEquals(GeoPoint(-90.0, -180.0), GeoPoint(-90.0, -180.0))
        assertEquals(GeoPoint(90.0, 180.0), GeoPoint(90.0, 180.0))
    }
}
