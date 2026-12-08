package com.cosmicpickle.citychain.catalog.compat

import com.cosmicpickle.citychain.domain.catalog.CatalogLanguages
import com.cosmicpickle.citychain.domain.catalog.CatalogLanguageDescriptor
import com.cosmicpickle.citychain.domain.model.GameLanguage
import java.util.Collections

/** Historical envelopes are only an offline input, never a published runtime contract. */
internal object OfflineCatalogLanguages {
    fun read(metadata:Map<String,String>):List<CatalogLanguageDescriptor> {
        if(metadata["format_version"]!=null) return CatalogLanguages.read(metadata)
        require(metadata["schema_version"] in setOf("1","3") &&
            metadata["normalization_version"]==OfflineLanguageProfiles.LEGACY_RUSSIAN_VERSION &&
            metadata["letter_rules_version"]==OfflineLanguageProfiles.LEGACY_RUSSIAN_VERSION &&
            metadata["algorithm_version"] in setOf("fr-v3","fr-v4-pplc-bonus")) { "Unsupported offline RU envelope" }
        return listOf(CatalogLanguageDescriptor(GameLanguage.Russian,Collections.unmodifiableMap(LinkedHashMap(metadata))))
    }
}
