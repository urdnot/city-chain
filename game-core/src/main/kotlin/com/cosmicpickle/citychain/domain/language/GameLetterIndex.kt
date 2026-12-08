package com.cosmicpickle.citychain.domain.language

internal const val GAME_LETTER_COUNT = 63

// Dense indices for normalized game letters across the three supported alphabets.
internal fun letterIndex(letter: Char): Int = when (letter) {
    in 'a'..'z' -> letter - 'a'
    in 'а'..'я' -> 26 + (letter - 'а')
    'є' -> 58
    'і' -> 59
    'ї' -> 60
    'ґ' -> 61
    'ё' -> 62
    else -> error("Unsupported game letter: $letter")
}
