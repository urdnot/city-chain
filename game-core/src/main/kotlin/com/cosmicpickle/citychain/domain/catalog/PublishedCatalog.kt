package com.cosmicpickle.citychain.domain.catalog

import com.cosmicpickle.citychain.domain.language.GameLanguageProfiles
import com.cosmicpickle.citychain.domain.language.GameLanguageRegistry
import com.cosmicpickle.citychain.domain.model.GameLanguage

/** Published gameplay packages differ from offline single/mixed-language intermediates. */
object PublishedCatalog {
    val languages = setOf(GameLanguage.Russian, GameLanguage.English, GameLanguage.Ukrainian)

    fun read(metadata: Map<String,String>, profiles: GameLanguageRegistry = GameLanguageProfiles.production): List<CatalogLanguageDescriptor> {
        val descriptors=CatalogLanguages.read(metadata)
        require(descriptors.map { it.language }.toSet()==languages) { "Published catalog requires RU/EN/UK" }
        require(metadata["algorithm_version"]=="fr-v4-pplc-bonus") { "Unsupported global ranking version" }
        for(descriptor in descriptors) {
            val current=profiles.require(descriptor.language)
            require(current.rulesVersion==descriptor.rulesVersion && current.normalizationVersion==descriptor.normalizationVersion) { "Obsolete catalog profile: ${descriptor.language.code}" }
            require(descriptor.metadata["algorithm_version"]=="fr-v4-pplc-bonus") { "Unsupported ranking version: ${descriptor.language.code}" }
            require(descriptor.metadata["country_import_policy_version"]=="country-names-v1") { "Unsupported country policy" }
            CatalogLanguages.counts(metadata,descriptor.language)
        }
        return descriptors
    }
}
