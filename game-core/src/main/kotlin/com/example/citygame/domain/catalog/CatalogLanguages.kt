package com.example.citygame.domain.catalog

import com.example.citygame.domain.model.GameLanguage
import java.util.Collections

/** Storage-independent metadata contract shared by offline and Android adapters. */
data class CatalogLanguageDescriptor(val language: GameLanguage, val metadata: Map<String, String>) {
    val rulesVersion get() = metadata.getValue("letter_rules_version")
    val normalizationVersion get() = metadata.getValue("normalization_version")
}

object CatalogLanguages {
    val fields = listOf("letter_rules_version", "normalization_version", "import_policy_version",
        "algorithm_version", "model_sha256", "centers_sha256", "model_config", "centers_config",
        "country_import_policy_version", "country_names_as_of", "source_overrides_sha256")

    fun read(metadata: Map<String, String>): List<CatalogLanguageDescriptor> {
        require(metadata["schema_version"] == "2") { "Unsupported catalog schema" }
        if (metadata["format_version"] == null) {
            require(metadata["normalization_version"] == "russian-stage2-v1" &&
                metadata["letter_rules_version"] == "russian-stage2-v1" &&
                metadata["algorithm_version"] in setOf("fr-v3", "fr-v4-pplc-bonus")) { "Unsupported legacy RU metadata" }
            return listOf(CatalogLanguageDescriptor(GameLanguage.Russian, immutable(metadata)))
        }
        require(metadata["format_version"] == "2") { "Unsupported catalog format" }
        val codes = metadata.getValue("languages").split(',')
        require(codes.isNotEmpty() && codes.distinct().size == codes.size) { "Duplicate/empty catalog languages" }
        return Collections.unmodifiableList(codes.map { code ->
            val language = requireNotNull(GameLanguage.fromCode(code)) { "Unknown catalog language: $code" }
            val values = fields.associateWith { field ->
                requireNotNull(metadata["language.$code.$field"]?.takeIf { it.isNotBlank() }) { "Missing language.$code.$field" }
            }
            if (language == GameLanguage.Ukrainian) {
                require(values["import_policy_version"] == "uk-ru-baseline-tsv-v1") { "Unsupported UK import policy" }
                for (key in listOf("source_baseline_sha256","source_cities_sha256","source_names_sha256","source_translations_sha256","source_country_info_sha256")) {
                    require(metadata["language.uk.$key"]?.matches(Regex("[0-9a-f]{64}")) == true) { "Missing UK provenance: $key" }
                }
                require(!metadata["language.uk.source_baseline_version"].isNullOrBlank() &&
                    metadata["language.uk.review_status_policy"] == "informational-any-v1") { "Invalid UK baseline/status policy" }
            }
            for (key in listOf("model_sha256", "centers_sha256"))
                require(values.getValue(key).matches(Regex("[0-9a-f]{64}"))) { "Invalid $code config hash" }
            require(values["algorithm_version"] in setOf("fr-v3", "fr-v4-pplc-bonus")) { "Unsupported ranking version: $code" }
            for (name in listOf("model","centers")) {
                val hash = java.security.MessageDigest.getInstance("SHA-256").digest(values.getValue("${name}_config").toByteArray(Charsets.UTF_8))
                    .joinToString("") { "%02x".format(it.toInt() and 255) }
                require(hash == values["${name}_sha256"]) { "Language configuration hash mismatch: $code/$name" }
            }
            CatalogLanguageDescriptor(language, immutable(values))
        })
    }

    fun declare(metadata: Map<String, String>, languages: Map<GameLanguage, Map<String, String>>): Map<String, String> {
        require(languages.isNotEmpty())
        return metadata + mapOf("format_version" to "2", "languages" to languages.keys.joinToString(",") { it.code }) +
            languages.flatMap { (language, values) -> fields.map { field ->
                "language.${language.code}.$field" to values.getValue(field)
            } }.toMap()
    }

    fun counts(metadata: Map<String, String>, language: GameLanguage): CatalogLanguageCounts {
        fun value(key: String) = metadata.getValue("language.${language.code}.count.$key").toLong()
        return CatalogLanguageCounts(value("cities"), value("names"), value("canonical"), value("aliases"),
            value("country_names"), (1..4).map { value("difficulty.$it") })
    }

    private fun immutable(values: Map<String, String>) = Collections.unmodifiableMap(LinkedHashMap(values))
}

data class CatalogLanguageCounts(val cities: Long, val names: Long, val canonical: Long,
    val aliases: Long, val countryNames: Long, val difficulty: List<Long>) {
    init {
        require(cities > 0 && canonical == cities && aliases >= 0 && names == canonical + aliases)
        require(countryNames >= 0 && difficulty.size == 4 && difficulty.all { it >= 0 } && difficulty.sum() == canonical)
    }
}

fun validateCatalogCounts(cities: Long, names: Long, canonical: Long, aliases: Long, countryNames: Long,
    languages: Collection<CatalogLanguageCounts>) {
    require(languages.isNotEmpty() && cities > 0 && cities <= languages.sumOf { it.cities })
    require(languages.all { it.cities <= cities })
    require(names == languages.sumOf { it.names } && canonical == languages.sumOf { it.canonical } &&
        aliases == languages.sumOf { it.aliases } && countryNames == languages.sumOf { it.countryNames })
}
