package com.cosmicpickle.citychain.ui.localization

import com.cosmicpickle.citychain.domain.catalog.CatalogLanguageDescriptor
import com.cosmicpickle.citychain.domain.language.GameLanguageProfiles
import com.cosmicpickle.citychain.domain.model.GameLanguage
import org.junit.Assert.*
import org.junit.Test

class UkrainianReadinessTest {
    @Test fun onlyInstalledExactProfilesWithPresentationAreSelectable() {
        val descriptors=listOf(GameLanguageProfiles.russian,GameLanguageProfiles.english,GameLanguageProfiles.ukrainian).map {
            CatalogLanguageDescriptor(it.language,mapOf("letter_rules_version" to it.rulesVersion,"normalization_version" to it.normalizationVersion))
        }
        assertEquals(listOf(GameLanguage.English,GameLanguage.Russian,GameLanguage.Ukrainian),GamePresentationProfiles.qualifiedLanguages(descriptors))
        assertEquals(listOf(GameLanguage.English,GameLanguage.Russian),GamePresentationProfiles.qualifiedLanguages(descriptors.dropLast(1)))
        val incompatible=descriptors.last().copy(metadata=descriptors.last().metadata+("normalization_version" to "unknown"))
        assertFalse(GameLanguage.Ukrainian in GamePresentationProfiles.qualifiedLanguages(descriptors.dropLast(1)+incompatible))
    }
}
