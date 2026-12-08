package com.cosmicpickle.citychain.domain.language

import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.domain.model.LetterRange
import java.util.Locale

/** Deliberately artificial q/x/z alphabet, not an implementation of English rules. */
internal fun syntheticProfile(): GameLanguageProfile {
    val normalizer = CityNameNormalizer { text ->
        val key = text.trim().lowercase(Locale.ROOT)
        if (key.isEmpty()) NameNormalizationResult.InvalidName(NameIssue.NoGameLetters)
        else if (key.any { it !in "qxz" }) NameNormalizationResult.InvalidName(NameIssue.UnsupportedCharacter(LetterRange(0, 1)))
        else NameNormalizationResult.Success(key)
    }
    val rules = object : CityLetterRules {
        fun symbol(text: String, last: Boolean): CitySymbolResult {
            val parsed = normalizer.normalize(text)
            if (parsed is NameNormalizationResult.InvalidName) return CitySymbolResult.InvalidName(parsed.issue)
            val index = if (last) text.indexOfLast { it.lowercaseChar() in "qx" } else text.indexOfFirst { it.lowercaseChar() in "qxz" }
            return if (index < 0) CitySymbolResult.NoPlayableLetter else CitySymbolResult.Found(text[index].lowercaseChar(), LetterRange(index, index + 1))
        }
        override fun firstSymbol(displayName: String) = symbol(displayName, false)
        override fun lastSymbol(displayName: String) = symbol(displayName, true)
    }
    return GameLanguageProfile(GameLanguage.English, "synthetic-qxz-1", "synthetic-key-1", normalizer, rules)
}
