package com.cosmicpickle.citychain.testing

import com.cosmicpickle.citychain.domain.catalog.*
import com.cosmicpickle.citychain.domain.language.*
import com.cosmicpickle.citychain.domain.model.GameLanguage
import java.security.MessageDigest

/** Test-only producer of a small, current three-language metadata envelope. */
fun currentCatalogMetadata(counts: Map<GameLanguage,CatalogLanguageCounts>,
    base: Map<String,String> = emptyMap(), profiles: GameLanguageRegistry = GameLanguageProfiles.production): Map<String,String> {
    fun hash(value:String)=MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) }
    val zero="0".repeat(64)
    val model=base["model_config"] ?: "fixture-model"
    val centers=base["centers_config"] ?: "fixture-centers"
    val shared=base + mapOf("schema_version" to "3","format_version" to "3","catalog_version" to (base["catalog_version"] ?: "current-fixture"),
        "generator_version" to "fixture","algorithm_version" to "fr-v4-pplc-bonus","model_config" to model,"centers_config" to centers,
        "model_sha256" to hash(model),"centers_sha256" to hash(centers),"country_import_policy_version" to "country-names-v1",
        "source_country_info" to "fixture","source_country_info_sha256" to zero,"country_names_source_sha256" to zero,"country_names_as_of" to "2026-11-12")
    val descriptions=counts.mapValues { (language,_) ->
        val profile=profiles.require(language)
        mapOf("letter_rules_version" to profile.rulesVersion,"normalization_version" to profile.normalizationVersion,
            "import_policy_version" to if(language==GameLanguage.Ukrainian) "uk-ru-baseline-tsv-v1" else "fixture-policy",
            "algorithm_version" to "fr-v4-pplc-bonus","model_config" to model,"centers_config" to centers,
            "model_sha256" to hash(model),"centers_sha256" to hash(centers),"source_overrides_sha256" to "none",
            "country_import_policy_version" to "country-names-v1","country_names_as_of" to "2026-11-12")
    }
    val declared=CatalogLanguages.declare(shared,descriptions).toMutableMap()
    for((language,c) in counts) {
        val prefix="language.${language.code}.count."
        for((key,value) in mapOf("cities" to c.cities,"names" to c.names,"canonical" to c.canonical,"aliases" to c.aliases,"country_names" to c.countryNames)) declared[prefix+key]=value.toString()
        c.difficulty.forEachIndexed { i,value -> declared[prefix+"difficulty.${i+1}"]=value.toString() }
    }
    for(key in listOf("source_baseline_sha256","source_cities_sha256","source_names_sha256","source_translations_sha256","source_country_info_sha256")) declared["language.uk.$key"]=zero
    declared["language.uk.source_baseline_version"]="fixture-baseline"
    declared["language.uk.review_status_policy"]="informational-any-v1"
    return declared
}
