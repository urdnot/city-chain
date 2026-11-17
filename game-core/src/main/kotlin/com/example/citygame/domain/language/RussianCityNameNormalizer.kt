package com.example.citygame.domain.language

/** Creates a search key without changing the original display name. */
class RussianCityNameNormalizer : CityNameNormalizer {
    override fun normalize(input: String): NameNormalizationResult = when (val parsed = parseRussianName(input)) {
        is RussianNameParseResult.Invalid -> NameNormalizationResult.InvalidName(parsed.issue)
        is RussianNameParseResult.Success -> {
            val key = StringBuilder()
            var pendingSpace = false
            for (segment in parsed.segments) {
                when (segment.kind) {
                    SegmentKind.Space -> pendingSpace = key.isNotEmpty()
                    SegmentKind.Hyphen -> {
                        key.append('-')
                        pendingSpace = false
                    }
                    SegmentKind.Letter -> {
                        if (pendingSpace && key.isNotEmpty() && key.last() != '-') key.append(' ')
                        key.append(segment.gameLetter())
                        pendingSpace = false
                    }
                }
            }
            NameNormalizationResult.Success(key.toString())
        }
    }
}
