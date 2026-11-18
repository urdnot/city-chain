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
class GameLanguageRegistry(profiles: List<GameLanguageProfile>) {
    private val byLanguage = profiles.associateBy { it.language }
    val languages: List<GameLanguage> = Collections.unmodifiableList(profiles.map { it.language })

    init { require(byLanguage.size == profiles.size) { "Duplicate language profile" } }

    fun find(language: GameLanguage): GameLanguageProfile? = byLanguage[language]

    fun require(language: GameLanguage, rulesVersion: String? = null,
        normalizationVersion: String? = null): GameLanguageProfile {
        val profile = find(language) ?: throw UnsupportedGameLanguage(language)
        require(rulesVersion == null || profile.rulesVersion == rulesVersion) { "Letter rules version mismatch: ${language.code}" }
        require(normalizationVersion == null || profile.normalizationVersion == normalizationVersion) { "Normalization version mismatch: ${language.code}" }
        return profile
    }
}

object GameLanguageProfiles {
    const val RUSSIAN_VERSION = "russian-stage2-v1"
    val russian = GameLanguageProfile(GameLanguage.Russian, RUSSIAN_VERSION, RUSSIAN_VERSION,
        RussianCityNameNormalizer(), RussianCityLetterRules())
    const val ENGLISH_VERSION = "english-stage22-v1"
    val english = GameLanguageProfile(GameLanguage.English, ENGLISH_VERSION, ENGLISH_VERSION,
        EnglishCityNameNormalizer(), EnglishCityLetterRules())
    val production = GameLanguageRegistry(listOf(russian, english))
}
