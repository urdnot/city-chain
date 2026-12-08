package com.cosmicpickle.citychain.domain.catalog

import com.cosmicpickle.citychain.domain.language.*

/** Validate disk provenance independently of the current profile used for the working lookup. */
fun validateStoredName(profile: GameLanguageProfile, display: String, key: String, first: String,
    last: String, start: Int, end: Int) {
    val normalized = profile.normalizer.normalize(display) as? NameNormalizationResult.Success
    val firstSymbol = profile.letterRules.firstSymbol(display) as? CitySymbolResult.Found
    val lastSymbol = profile.letterRules.lastSymbol(display) as? CitySymbolResult.Found
    require(normalized != null && firstSymbol != null && lastSymbol != null && normalized.key == key &&
        firstSymbol.letter.toString() == first && lastSymbol.letter.toString() == last &&
        lastSymbol.range.startInclusive == start && lastSymbol.range.endExclusive == end) {
        "Invalid stored name/key/letters/range: $display (${profile.normalizationVersion})"
    }
}
