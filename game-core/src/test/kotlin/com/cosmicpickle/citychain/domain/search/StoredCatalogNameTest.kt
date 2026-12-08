package com.cosmicpickle.citychain.domain.search

import com.cosmicpickle.citychain.domain.language.GameLanguageProfiles
import com.cosmicpickle.citychain.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class StoredCatalogNameTest {
    @Test fun storedFieldsPreserveAliasesAndDisplayRanges() {
        for ((language, display) in listOf(GameLanguage.Russian to "Питер", GameLanguage.English to "'Ånkara", GameLanguage.Ukrainian to "Ґород")) {
            val city = City("1", mapOf(language to CityNames(display)))
            val profile = GameLanguageProfiles.production.require(language)
            val reference = InMemoryPlayerCitiesLookup(listOf(city), "v1", language, profile).findName("1", display)!!
            val actual = CatalogName.fromStored(city, language, display, reference.normalizedKey, reference.canonicalKey,
                reference.nameKind, reference.firstSymbol, reference.lastSymbol)
            assertSame(city, actual.city)
            assertEquals(reference.normalizedKey, actual.normalizedKey)
            assertEquals(reference.firstSymbol, actual.firstSymbol)
            assertEquals(reference.lastSymbol, actual.lastSymbol)
            assertThrows(IllegalArgumentException::class.java) {
                CatalogName.fromStored(city, language, display, "", reference.canonicalKey, reference.nameKind,
                    reference.firstSymbol, reference.lastSymbol)
            }
            assertThrows(IllegalArgumentException::class.java) {
                CatalogName.fromStored(city, language, "Unknown", reference.normalizedKey, reference.canonicalKey,
                    reference.nameKind, reference.firstSymbol, reference.lastSymbol)
            }
        }
    }
}
