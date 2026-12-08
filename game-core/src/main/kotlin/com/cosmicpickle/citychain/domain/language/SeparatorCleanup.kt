package com.cosmicpickle.citychain.domain.language

/** Applied only to validated, glyph/space-normalized keys, never to display text. */
internal fun cleanSeparators(key: String): String {
    val trimmed = key.trim('-', '\'')
    return buildString(trimmed.length) {
        for (character in trimmed) {
            if ((character == '-' || character == '\'') && isNotEmpty() && last() == character) continue
            append(character)
        }
    }
}
