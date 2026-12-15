package com.cosmicpickle.citychain.domain.language

import com.cosmicpickle.citychain.domain.model.GameLanguage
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
    /** Probe the same ending rules used for catalog names and keep the normalized letters. */
    internal fun playableEndings(): List<Char> {
        val alphabet = when (language) {
            GameLanguage.Russian -> 'а'..'я'
            GameLanguage.Ukrainian -> "абвгґдеєжзиіїйклмнопрстуфхцчшщьюя".asIterable()
            GameLanguage.English -> 'a'..'z'
            GameLanguage.Spanish -> "abcdefghijklmnñopqrstuvwxyz".asIterable()
        }
        return alphabet.mapNotNull { (letterRules.lastSymbol(it.toString()) as? CitySymbolResult.Found)?.letter }
            .distinct()
    }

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
    const val RUSSIAN_VERSION = "russian-separators-v3"
    val russian = GameLanguageProfile(GameLanguage.Russian, RUSSIAN_VERSION, RUSSIAN_VERSION,
        RussianCityNameNormalizer(), RussianCityLetterRules())
    const val ENGLISH_VERSION = "english-separators-v3"
    val english = GameLanguageProfile(GameLanguage.English, ENGLISH_VERSION, ENGLISH_VERSION,
        EnglishCityNameNormalizer(), EnglishCityLetterRules())
    const val UKRAINIAN_RULES_VERSION = "ukrainian-stage21-v1"
    const val UKRAINIAN_NORMALIZATION_VERSION = "ukrainian-separators-v1"
    val ukrainian = GameLanguageProfile(GameLanguage.Ukrainian, UKRAINIAN_RULES_VERSION, UKRAINIAN_NORMALIZATION_VERSION,
        UkrainianCityNameNormalizer(), UkrainianCityLetterRules())
    val production = GameLanguageRegistry(listOf(russian, english, ukrainian))
}

internal fun isSupportedApostrophe(codePoint: Int) = codePoint == 0x0027 || codePoint == 0x2019 || codePoint == 0x02BC
