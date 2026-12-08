package com.cosmicpickle.citychain.catalog.compat

import com.cosmicpickle.citychain.domain.catalog.CatalogLanguages
import com.cosmicpickle.citychain.domain.language.*
import org.junit.Assert.*
import org.junit.Test

class OfflineCompatibilityTest {
    @Test fun frozenNameVersionsRemainOffline() {
        assertEquals(NameNormalizationResult.Success("johns"),OfflineLanguageProfiles.legacyEnglish.normalizer.normalize("John’s"))
        assertTrue(OfflineLanguageProfiles.legacyRussian.normalizer.normalize("А'Б") is NameNormalizationResult.InvalidName)
        assertEquals(NameNormalizationResult.Success("--a''b--"),OfflineLanguageProfiles.apostropheEnglish.normalizer.normalize("--A’’B--"))
        assertEquals(NameNormalizationResult.Success("--а''б--"),OfflineLanguageProfiles.apostropheRussian.normalizer.normalize("--А’’Б--"))
        assertThrows(IllegalArgumentException::class.java) { GameLanguageProfiles.production.require(OfflineLanguageProfiles.legacyRussian.language,"russian-stage2-v1","russian-stage2-v1") }
    }
    @Test fun legacyEnvelopeHasOnlyAnExplicitOfflineReader() {
        val legacy=mapOf("schema_version" to "3","normalization_version" to "russian-stage2-v1","letter_rules_version" to "russian-stage2-v1","algorithm_version" to "fr-v3")
        assertEquals("ru",OfflineCatalogLanguages.read(legacy).single().language.code)
        assertThrows(IllegalArgumentException::class.java) { CatalogLanguages.read(legacy) }
        assertThrows(IllegalArgumentException::class.java) { OfflineCatalogLanguages.read(legacy+("letter_rules_version" to "unknown")) }
    }
}
