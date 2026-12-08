package com.cosmicpickle.citychain.catalog.compat

import com.cosmicpickle.citychain.domain.language.*
import com.cosmicpickle.citychain.domain.model.GameLanguage

internal object OfflineLanguageProfiles {
    const val LEGACY_RUSSIAN_VERSION="russian-stage2-v1"
    const val APOSTROPHE_RUSSIAN_VERSION="russian-apostrophe-v2"
    const val LEGACY_ENGLISH_VERSION="english-stage22-v1"
    const val APOSTROPHE_ENGLISH_VERSION="english-apostrophe-v2"
    val legacyRussian=GameLanguageProfile(GameLanguage.Russian,LEGACY_RUSSIAN_VERSION,LEGACY_RUSSIAN_VERSION,
        OfflineRussianCityNameNormalizer(false),OfflineRussianCityLetterRules(false))
    val legacyEnglish=GameLanguageProfile(GameLanguage.English,LEGACY_ENGLISH_VERSION,LEGACY_ENGLISH_VERSION,
        OfflineEnglishCityNameNormalizer(false),OfflineEnglishCityLetterRules(false))
    val apostropheRussian=GameLanguageProfile(GameLanguage.Russian,APOSTROPHE_RUSSIAN_VERSION,APOSTROPHE_RUSSIAN_VERSION,
        OfflineRussianCityNameNormalizer(),OfflineRussianCityLetterRules())
    val apostropheEnglish=GameLanguageProfile(GameLanguage.English,APOSTROPHE_ENGLISH_VERSION,APOSTROPHE_ENGLISH_VERSION,
        OfflineEnglishCityNameNormalizer(),OfflineEnglishCityLetterRules())
    val registry=GameLanguageRegistry(GameLanguageProfiles.production.languages.map { GameLanguageProfiles.production.require(it) },
        listOf(legacyRussian,legacyEnglish,apostropheRussian,apostropheEnglish))
    fun isEnglish(profile:GameLanguageProfile)=profile.language==GameLanguage.English &&
        profile.rulesVersion==profile.normalizationVersion && profile.rulesVersion in setOf(
            GameLanguageProfiles.ENGLISH_VERSION,LEGACY_ENGLISH_VERSION,APOSTROPHE_ENGLISH_VERSION)
}

internal fun isSupportedApostrophe(cp:Int)=cp==0x0027 || cp==0x2019 || cp==0x02BC
