package com.cosmicpickle.citychain.domain.language

import com.cosmicpickle.citychain.domain.model.GameLanguage

/** Twelve most frequent canonical lastLetter values in the ru-en-uk-no-districts-v1 catalog. */
internal fun GameLanguageProfile.battleEndings(): List<Char> {
    val endings = when (language) {
        GameLanguage.English -> "aneiorsgudyl"
        GameLanguage.Russian -> "аниоесрлктду"
        GameLanguage.Ukrainian -> "аноіскерлтду"
        GameLanguage.Spanish -> throw UnsupportedGameLanguage(language)
    }.toList()
    val playable = playableEndings()
    check(endings.size == 12 && endings.distinct().size == 12 && endings.all { it in playable })
    return endings
}
