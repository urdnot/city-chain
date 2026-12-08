// Frozen offline compatibility; never part of the game runtime.
package com.cosmicpickle.citychain.catalog.compat

import com.cosmicpickle.citychain.domain.language.*

internal class OfflineRussianCityLetterRules(private val preserveApostrophes: Boolean = true) : CityLetterRules {
    override fun firstSymbol(displayName: String): CitySymbolResult = when (val parsed = parseRussianName(displayName, preserveApostrophes)) {
        is RussianNameParseResult.Invalid -> CitySymbolResult.InvalidName(parsed.issue)
        is RussianNameParseResult.Success -> parsed.segments.first { it.kind == SegmentKind.Letter }.found()
    }

    override fun lastSymbol(displayName: String): CitySymbolResult = when (val parsed = parseRussianName(displayName, preserveApostrophes)) {
        is RussianNameParseResult.Invalid -> CitySymbolResult.InvalidName(parsed.issue)
        is RussianNameParseResult.Success -> parsed.segments.lastOrNull {
            it.kind == SegmentKind.Letter && it.value !in "ьъый"
        }?.found() ?: CitySymbolResult.NoPlayableLetter
    }

    private fun RussianNameSegment.found() = CitySymbolResult.Found(gameLetter(), range)
}
