package com.cosmicpickle.citychain.domain.language

import com.cosmicpickle.citychain.domain.model.LetterRange

sealed interface NameIssue {
    data object EmptyInput : NameIssue
    data object NoRussianLetters : NameIssue
    data object NoGameLetters : NameIssue
    data class UnsupportedCharacter(val range: LetterRange) : NameIssue
}

sealed interface NameNormalizationResult {
    data class Success(val key: String) : NameNormalizationResult
    data class InvalidName(val issue: NameIssue) : NameNormalizationResult
}

sealed interface CitySymbolResult {
    data class Found(val letter: Char, val range: LetterRange) : CitySymbolResult
    data class InvalidName(val issue: NameIssue) : CitySymbolResult
    data object NoPlayableLetter : CitySymbolResult
}
