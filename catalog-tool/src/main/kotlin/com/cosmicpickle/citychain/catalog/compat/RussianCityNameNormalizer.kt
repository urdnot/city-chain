// Frozen offline compatibility; never part of the game runtime.
package com.cosmicpickle.citychain.catalog.compat

import com.cosmicpickle.citychain.domain.language.*

/** Creates a search key without changing the original display name. */
internal class OfflineRussianCityNameNormalizer(private val preserveApostrophes: Boolean = true) : CityNameNormalizer {
    override fun normalize(input: String): NameNormalizationResult = when (val parsed = parseRussianName(input, preserveApostrophes)) {
        is RussianNameParseResult.Invalid -> NameNormalizationResult.InvalidName(parsed.issue)
        is RussianNameParseResult.Success -> {
            val key = StringBuilder()
            var pendingSpace = false
            for (segment in parsed.segments) {
                when (segment.kind) {
                    SegmentKind.Space -> pendingSpace = key.isNotEmpty()
                    SegmentKind.Hyphen, SegmentKind.Apostrophe -> {
                        key.append(segment.value)
                        pendingSpace = false
                    }
                    SegmentKind.Letter -> {
                        if (pendingSpace && key.isNotEmpty() && key.last() != '-' && key.last() != '\'') key.append(' ')
                        key.append(segment.gameLetter())
                        pendingSpace = false
                    }
                }
            }
            NameNormalizationResult.Success(key.toString())
        }
    }
}
