package com.example.citygame.domain.language

import com.example.citygame.domain.model.GameLanguage
import java.util.Collections

fun interface CityNameNormalizer {
    fun normalize(input: String): NameNormalizationResult
}

interface CityLetterRules : LastSymbolPolicy {
    fun firstSymbol(displayName: String): CitySymbolResult
}

data class GameLanguageProfile(
    val language: GameLanguage,
    val rulesVersion: String,
    val normalizationVersion: String,
    val normalizer: CityNameNormalizer,
    val letterRules: CityLetterRules,
) {
    init {
        require(rulesVersion.isNotBlank()) { "Missing letter rules version" }
        require(normalizationVersion.isNotBlank()) { "Missing normalization version" }
    }
}

class UnsupportedGameLanguage(val language: GameLanguage) :
    IllegalArgumentException("UnsupportedLanguage: ${language.code}")

/** Explicitly installed profiles; no fallback to a different language. */
class GameLanguageRegistry(profiles: List<GameLanguageProfile>, storageProfiles: List<GameLanguageProfile> = emptyList()) {
    private val byLanguage = profiles.associateBy { it.language }
    private val byVersion = (profiles + storageProfiles).associateBy { Triple(it.language, it.rulesVersion, it.normalizationVersion) }
    val languages: List<GameLanguage> = Collections.unmodifiableList(profiles.map { it.language })

    init {
        require(byLanguage.size == profiles.size) { "Duplicate language profile" }
        require(byVersion.size == profiles.size + storageProfiles.size) { "Duplicate profile version" }
        require(storageProfiles.all { it.language in byLanguage }) { "Storage profile without a current language" }
    }

    fun find(language: GameLanguage): GameLanguageProfile? = byLanguage[language]

    fun require(language: GameLanguage, rulesVersion: String? = null,
        normalizationVersion: String? = null): GameLanguageProfile {
        val profile = find(language) ?: throw UnsupportedGameLanguage(language)
        if (rulesVersion != null && normalizationVersion != null) return requireNotNull(byVersion[Triple(language, rulesVersion, normalizationVersion)]) {
            "Unsupported rules/normalization pair: ${language.code}/$rulesVersion/$normalizationVersion"
        }
        require(rulesVersion == null || profile.rulesVersion == rulesVersion) { "Letter rules version mismatch: ${language.code}" }
        require(normalizationVersion == null || profile.normalizationVersion == normalizationVersion) { "Normalization version mismatch: ${language.code}" }
        return profile
    }
}

object GameLanguageProfiles {
    const val LEGACY_RUSSIAN_VERSION = "russian-stage2-v1"
    const val APOSTROPHE_RUSSIAN_VERSION = "russian-apostrophe-v2"
    const val RUSSIAN_VERSION = "russian-separators-v3"
    val russian = GameLanguageProfile(GameLanguage.Russian, RUSSIAN_VERSION, RUSSIAN_VERSION,
        RussianCityNameNormalizer(), RussianCityLetterRules())
    const val LEGACY_ENGLISH_VERSION = "english-stage22-v1"
    const val APOSTROPHE_ENGLISH_VERSION = "english-apostrophe-v2"
    const val ENGLISH_VERSION = "english-separators-v3"
    val english = GameLanguageProfile(GameLanguage.English, ENGLISH_VERSION, ENGLISH_VERSION,
        EnglishCityNameNormalizer(), EnglishCityLetterRules())
    val legacyRussian = GameLanguageProfile(GameLanguage.Russian, LEGACY_RUSSIAN_VERSION, LEGACY_RUSSIAN_VERSION,
        RussianCityNameNormalizer(false, false), RussianCityLetterRules(false))
    val legacyEnglish = GameLanguageProfile(GameLanguage.English, LEGACY_ENGLISH_VERSION, LEGACY_ENGLISH_VERSION,
        EnglishCityNameNormalizer(false, false), EnglishCityLetterRules(false))
    val apostropheRussian = GameLanguageProfile(GameLanguage.Russian, APOSTROPHE_RUSSIAN_VERSION, APOSTROPHE_RUSSIAN_VERSION,
        RussianCityNameNormalizer(cleanupSeparators = false), RussianCityLetterRules())
    val apostropheEnglish = GameLanguageProfile(GameLanguage.English, APOSTROPHE_ENGLISH_VERSION, APOSTROPHE_ENGLISH_VERSION,
        EnglishCityNameNormalizer(cleanupSeparators = false), EnglishCityLetterRules())
    fun isProductionEnglish(profile: GameLanguageProfile) = profile.language == GameLanguage.English &&
        profile.rulesVersion == profile.normalizationVersion && profile.rulesVersion in setOf(ENGLISH_VERSION, APOSTROPHE_ENGLISH_VERSION, LEGACY_ENGLISH_VERSION)
    const val UKRAINIAN_RULES_VERSION = "ukrainian-stage21-v1"
    const val UKRAINIAN_NORMALIZATION_VERSION = "ukrainian-separators-v1"
    val ukrainian = GameLanguageProfile(GameLanguage.Ukrainian, UKRAINIAN_RULES_VERSION, UKRAINIAN_NORMALIZATION_VERSION,
        UkrainianCityNameNormalizer(), UkrainianCityLetterRules())
    val production = GameLanguageRegistry(listOf(russian, english, ukrainian), listOf(legacyRussian, legacyEnglish, apostropheRussian, apostropheEnglish))
}

internal fun isSupportedApostrophe(codePoint: Int) = codePoint == 0x0027 || codePoint == 0x2019 || codePoint == 0x02BC
