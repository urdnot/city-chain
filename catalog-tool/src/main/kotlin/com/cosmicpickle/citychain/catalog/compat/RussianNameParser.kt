// Frozen offline compatibility; never part of the game runtime.
package com.cosmicpickle.citychain.catalog.compat

import com.cosmicpickle.citychain.domain.language.*

import com.cosmicpickle.citychain.domain.model.LetterRange
import java.text.Normalizer
import java.util.Locale

internal enum class SegmentKind { Letter, Space, Hyphen, Apostrophe }

internal data class RussianNameSegment(
    val kind: SegmentKind,
    val value: Char,
    val range: LetterRange,
)

internal sealed interface RussianNameParseResult {
    data class Success(val segments: List<RussianNameSegment>) : RussianNameParseResult
    data class Invalid(val issue: NameIssue) : RussianNameParseResult
}

/** Validates the whole source before any consumer can select a letter. */
internal fun parseRussianName(source: String, preserveApostrophes: Boolean = true): RussianNameParseResult {
    val segments = ArrayList<RussianNameSegment>()
    var hasLetter = false
    var hasHyphen = false
    var offset = 0
    while (offset < source.length) {
        val codePoint = source.codePointAt(offset)
        var end = offset + Character.charCount(codePoint)
        when {
            preserveApostrophes && isSupportedApostrophe(codePoint) -> {
                segments.add(RussianNameSegment(SegmentKind.Apostrophe, '\'', LetterRange(offset, end)))
                hasHyphen = true
            }
            isRussianLetter(codePoint) -> {
                while (end < source.length && isCombiningMark(source.codePointAt(end))) {
                    end += Character.charCount(source.codePointAt(end))
                }
                val range = LetterRange(offset, end)
                // Russian NFC letters have at most one combining mark in their NFD form.
                // Reject longer segments before asking NFC to reorder an unbounded mark sequence.
                if (end - offset > 2) return unsupported(range)
                val composed = Normalizer.normalize(source.substring(offset, end), Normalizer.Form.NFC)
                if (composed.length != 1 || !isRussianLetter(composed[0].code)) return unsupported(range)
                val letter = composed.lowercase(Locale.ROOT).single()
                segments.add(RussianNameSegment(SegmentKind.Letter, letter, range))
                hasLetter = true
            }
            isSupportedSpace(codePoint) ->
                segments.add(RussianNameSegment(SegmentKind.Space, ' ', LetterRange(offset, end)))
            codePoint == 0x002D || codePoint == 0x2010 || codePoint == 0x2011 -> {
                segments.add(RussianNameSegment(SegmentKind.Hyphen, '-', LetterRange(offset, end)))
                hasHyphen = true
            }
            else -> return unsupported(LetterRange(offset, end))
        }
        offset = end
    }
    if (!hasLetter) {
        return RussianNameParseResult.Invalid(if (hasHyphen) NameIssue.NoRussianLetters else NameIssue.EmptyInput)
    }
    return RussianNameParseResult.Success(segments.toList())
}

private fun unsupported(range: LetterRange) =
    RussianNameParseResult.Invalid(NameIssue.UnsupportedCharacter(range))

private fun isRussianLetter(codePoint: Int): Boolean =
    codePoint in 0x0410..0x044F || codePoint == 0x0401 || codePoint == 0x0451

private fun isCombiningMark(codePoint: Int): Boolean = when (Character.getType(codePoint)) {
    Character.NON_SPACING_MARK.toInt(),
    Character.COMBINING_SPACING_MARK.toInt(),
    Character.ENCLOSING_MARK.toInt() -> true
    else -> false
}

private fun isSupportedSpace(codePoint: Int): Boolean = when (codePoint) {
    in 0x0009..0x000D, 0x0020, 0x00A0, 0x1680,
    in 0x2000..0x200A, 0x2028, 0x2029, 0x202F, 0x205F, 0x3000 -> true
    else -> false
}

internal fun RussianNameSegment.gameLetter(): Char = if (value == 'ё') 'е' else value
