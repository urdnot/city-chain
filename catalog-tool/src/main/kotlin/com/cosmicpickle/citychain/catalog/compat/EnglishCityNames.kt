// Frozen offline compatibility; never part of the game runtime.
package com.cosmicpickle.citychain.catalog.compat

import com.cosmicpickle.citychain.domain.language.*

import com.cosmicpickle.citychain.domain.model.LetterRange
import java.text.Normalizer
import java.util.Locale

private data class EnglishSegment(val value: Char, val range: LetterRange)
private data class EnglishParse(val segments: List<EnglishSegment>, val issue: NameIssue? = null)

/** Each expanded letter retains the range of its actual display glyph, including NFD marks. */
private fun parseEnglish(source: String, preserveApostrophes: Boolean): EnglishParse {
    val segments = mutableListOf<EnglishSegment>()
    var offset = 0
    fun invalid(end: Int) = EnglishParse(emptyList(), NameIssue.UnsupportedCharacter(LetterRange(offset, end)))
    while (offset < source.length) {
        val cp = source.codePointAt(offset)
        var end = offset + Character.charCount(cp)
        val type = Character.getType(cp)
        when {
            preserveApostrophes && isSupportedApostrophe(cp) -> segments.add(EnglishSegment('\'', LetterRange(offset, end)))
            Character.isLetter(cp) && Character.UnicodeScript.of(cp) == Character.UnicodeScript.LATIN && cp != 0x02bc -> {
                while (end < source.length && Character.getType(source.codePointAt(end)) in markTypes)
                    end += Character.charCount(source.codePointAt(end))
                val lower = Normalizer.normalize(source.substring(offset, end).lowercase(Locale.ROOT), Normalizer.Form.NFD)
                val expansion = buildString {
                    for (ch in lower) when {
                        Character.getType(ch) in markTypes -> Unit
                        else -> append(specialLetters[ch] ?: ch.toString())
                    }
                }
                if (expansion.isEmpty() || expansion.any { it !in 'a'..'z' }) return invalid(end)
                expansion.forEach { segments.add(EnglishSegment(it, LetterRange(offset, end))) }
            }
            Character.isSpaceChar(cp) || cp in 9..13 -> segments.add(EnglishSegment(' ', LetterRange(offset, end)))
            type == Character.DASH_PUNCTUATION.toInt() -> segments.add(EnglishSegment('-', LetterRange(offset, end)))
            type in punctuationTypes || cp == 0x0060 || cp == 0x02bc -> Unit
            else -> return invalid(end)
        }
        offset = end
    }
    return if (segments.none { it.value in 'a'..'z' }) EnglishParse(emptyList(), NameIssue.NoGameLetters)
        else EnglishParse(segments)
}

private val markTypes = setOf(Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt(), Character.ENCLOSING_MARK.toInt())
private val punctuationTypes = setOf(Character.CONNECTOR_PUNCTUATION.toInt(), Character.START_PUNCTUATION.toInt(),
    Character.END_PUNCTUATION.toInt(), Character.OTHER_PUNCTUATION.toInt(), Character.INITIAL_QUOTE_PUNCTUATION.toInt(), Character.FINAL_QUOTE_PUNCTUATION.toInt())
private val specialLetters = mapOf('ł' to "l", 'ø' to "o", 'æ' to "ae", 'œ' to "oe", 'ß' to "ss", 'ð' to "d", 'þ' to "th")

internal class OfflineEnglishCityNameNormalizer(private val preserveApostrophes: Boolean = true) : CityNameNormalizer {
    override fun normalize(input: String): NameNormalizationResult {
        val parsed = parseEnglish(input, preserveApostrophes)
        parsed.issue?.let { return NameNormalizationResult.InvalidName(it) }
        val key = buildString {
            var space = false
            for (segment in parsed.segments) when (segment.value) {
                ' ' -> space = isNotEmpty()
                '-', '\'' -> { append(segment.value); space = false }
                else -> {
                    if (space && isNotEmpty() && last() != '-' && last() != '\'') append(' ')
                    append(segment.value); space = false
                }
            }
        }
        return NameNormalizationResult.Success(key)
    }
}

internal class OfflineEnglishCityLetterRules(private val preserveApostrophes: Boolean = true) : CityLetterRules {
    override fun firstSymbol(displayName: String) = symbol(displayName, false)
    override fun lastSymbol(displayName: String) = symbol(displayName, true)
    private fun symbol(source: String, last: Boolean): CitySymbolResult {
        val parsed = parseEnglish(source, preserveApostrophes)
        parsed.issue?.let { return CitySymbolResult.InvalidName(it) }
        val letter = if (last) parsed.segments.lastOrNull { it.value in 'a'..'z' && it.value != 'x' }
            else parsed.segments.firstOrNull { it.value in 'a'..'z' }
        return letter?.let { CitySymbolResult.Found(it.value, it.range) } ?: CitySymbolResult.NoPlayableLetter
    }
}
