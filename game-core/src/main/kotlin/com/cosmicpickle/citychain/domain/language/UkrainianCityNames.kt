package com.cosmicpickle.citychain.domain.language

import com.cosmicpickle.citychain.domain.model.LetterRange
import java.text.Normalizer
import java.util.Locale

private const val UK_ALPHABET = "абвгґдеєжзиіїйклмнопрстуфхцчшщьюя"
private data class UkrainianSegment(val value: Char, val range: LetterRange)
private data class UkrainianParse(val segments: List<UkrainianSegment>, val issue: NameIssue? = null)

private fun parseUkrainian(source: String): UkrainianParse {
    val segments = mutableListOf<UkrainianSegment>()
    var offset = 0
    while (offset < source.length) {
        val cp = source.codePointAt(offset)
        var end = offset + Character.charCount(cp)
        fun invalid() = UkrainianParse(emptyList(), NameIssue.UnsupportedCharacter(LetterRange(offset, end)))
        val lower = source.substring(offset, end).lowercase(Locale.ROOT)
        val value = when {
            lower.length == 1 && lower[0] in UK_ALPHABET -> {
                while (end < source.length && Character.getType(source.codePointAt(end)) in setOf(
                    Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt(), Character.ENCLOSING_MARK.toInt())) {
                    end += Character.charCount(source.codePointAt(end))
                }
                if (end - offset > 2) return invalid()
                val composed = Normalizer.normalize(source.substring(offset, end), Normalizer.Form.NFC).lowercase(Locale.ROOT)
                if (composed.length != 1 || composed[0] !in UK_ALPHABET) return invalid()
                if (composed[0] == 'ґ') 'г' else composed[0]
            }
            isSupportedApostrophe(cp) -> '\''
            cp in listOf(0x002D, 0x2010, 0x2011) -> '-'
            cp in 9..13 || cp in 0x2000..0x200A || cp in listOf(0x0020, 0x00A0, 0x1680, 0x2028, 0x2029, 0x202F, 0x205F, 0x3000) -> ' '
            else -> return invalid()
        }
        segments.add(UkrainianSegment(value, LetterRange(offset, end)))
        offset = end
    }
    return if (segments.none { it.value in UK_ALPHABET }) UkrainianParse(emptyList(), NameIssue.NoGameLetters)
        else UkrainianParse(segments)
}

class UkrainianCityNameNormalizer : CityNameNormalizer {
    override fun normalize(input: String): NameNormalizationResult {
        val parsed = parseUkrainian(input)
        parsed.issue?.let { return NameNormalizationResult.InvalidName(it) }
        val key = buildString {
            var pendingSpace = false
            for (segment in parsed.segments) when (segment.value) {
                ' ' -> pendingSpace = isNotEmpty()
                '-', '\'' -> { append(segment.value); pendingSpace = false }
                else -> {
                    if (pendingSpace && isNotEmpty() && last() != '-' && last() != '\'') append(' ')
                    append(segment.value)
                    pendingSpace = false
                }
            }
        }
        return NameNormalizationResult.Success(cleanSeparators(key))
    }
}

class UkrainianCityLetterRules : CityLetterRules {
    override fun firstSymbol(displayName: String) = symbol(displayName, false)
    override fun lastSymbol(displayName: String) = symbol(displayName, true)
    private fun symbol(source: String, last: Boolean): CitySymbolResult {
        val parsed = parseUkrainian(source)
        parsed.issue?.let { return CitySymbolResult.InvalidName(it) }
        val letter = if (last) parsed.segments.lastOrNull { it.value in UK_ALPHABET && it.value !in "иїйь" }
            else parsed.segments.firstOrNull { it.value in UK_ALPHABET }
        return letter?.let { CitySymbolResult.Found(it.value, it.range) } ?: CitySymbolResult.NoPlayableLetter
    }
}
