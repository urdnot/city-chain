package com.example.citygame.domain.catalog

import com.example.citygame.domain.model.GameLanguage
import org.junit.Assert.*
import org.junit.Test

class CatalogLanguagesTest {
    @Test fun unionCountsAllowSharedCitiesAndMultipleCountryTranslations() {
        val ru=CatalogLanguageCounts(2,3,2,1,1,listOf(1,1,0,0))
        val other=CatalogLanguageCounts(2,2,2,0,1,listOf(0,0,1,1))
        validateCatalogCounts(3,5,4,1,2,listOf(ru,other))
        assertThrows(IllegalArgumentException::class.java) { validateCatalogCounts(4,5,4,1,2,listOf(ru)) }
        assertThrows(IllegalArgumentException::class.java) { CatalogLanguageCounts(2,3,1,1,0,listOf(1,0,0,0)) }
    }

    @Test fun explicitLegacyAdapterRejectsUnknownVersionsInsteadOfGuessing() {
        val legacy=mapOf("schema_version" to "2","normalization_version" to "russian-stage2-v1",
            "letter_rules_version" to "russian-stage2-v1","algorithm_version" to "fr-v4-pplc-bonus")
        assertEquals(GameLanguage.Russian,CatalogLanguages.read(legacy).single().language)
        for (change in listOf("schema_version" to "3","format_version" to "3","letter_rules_version" to "future"))
            assertThrows(IllegalArgumentException::class.java) { CatalogLanguages.read(legacy+change) }
        assertThrows(IllegalArgumentException::class.java) { CatalogLanguages.read(legacy+mapOf("format_version" to "2","languages" to "ru,ru")) }
        assertThrows(IllegalArgumentException::class.java) { CatalogLanguages.read(legacy+mapOf("format_version" to "2","languages" to "unknown")) }
    }
}
