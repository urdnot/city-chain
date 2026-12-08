package com.cosmicpickle.citychain.domain.catalog

import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.testing.currentCatalogMetadata
import org.junit.Assert.*
import org.junit.Test

class PublishedCatalogTest {
    private fun metadata()=currentCatalogMetadata(PublishedCatalog.languages.associateWith {
        CatalogLanguageCounts(1,1,1,0,0,listOf(1,0,0)) })
    @Test fun currentContractAndNewReleaseIdentity() {
        val input=metadata()
        assertEquals(PublishedCatalog.languages,PublishedCatalog.read(input).map { it.language }.toSet())
        assertEquals(3,PublishedCatalog.read(input+("catalog_version" to "new-release")).size)
        assertEquals(3,PublishedCatalog.read(input+("languages" to "uk,en,ru")).size)
    }
    @Test fun oldMissingPartialAndMismatchedMetadataAreRejected() {
        val input=metadata()
        for(changed in listOf(input-"format_version",input+("schema_version" to "2"),input+("format_version" to "2"),input+("schema_version" to "1"),input+("format_version" to "1"),
            input+("languages" to "ru,en"),input+("languages" to "ru,en,uk,es"),input+("algorithm_version" to "fr-v3"),
            input+("language.ru.letter_rules_version" to "russian-stage2-v1"),input+("language.uk.count.cities" to "2"),
            input+("language.en.model_sha256" to "0".repeat(64)))) {
            assertThrows(IllegalArgumentException::class.java) { PublishedCatalog.read(changed) }
        }
        assertEquals(GameLanguage.Russian,PublishedCatalog.read(input).first().language)
    }
}
