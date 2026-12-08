package com.cosmicpickle.citychain.domain.language

import com.cosmicpickle.citychain.domain.model.LetterRange
import org.junit.Assert.*
import org.junit.Test

class RussianNameParserTest {
    @Test fun distinguishesEmptyInputFromSeparatorsWithoutLetters() {
        listOf("", " \t\n\r\u00A0", "\u2009\u202F").forEach { source ->
            assertEquals(source, RussianNameParseResult.Invalid(NameIssue.EmptyInput), parseRussianName(source))
        }
        listOf("-", " - - ", "\u2010\u2011").forEach { source ->
            assertEquals(source, RussianNameParseResult.Invalid(NameIssue.NoRussianLetters), parseRussianName(source))
        }
    }

    @Test fun reportsFirstInvalidSourceSegmentInAnyPosition() {
        val cases = listOf(
            Triple("!Москва", 0, 1), Triple("Мoсква", 1, 2), Triple("Київ", 2, 3),
            Triple("Мос.ква", 3, 4), Triple("Москва1", 6, 7), Triple("Москва!", 6, 7),
            Triple("Москва😀", 6, 8), Triple("\uD800Москва", 0, 1), Triple("Москва\uDC00", 6, 7),
            Triple("Мо\u200Bсква", 2, 3), Triple("Мо\u00ADсква", 2, 3),
            Triple("Ростов—на-Дону", 6, 7), Triple("Ростов–на-Дону", 6, 7),
            Triple("Ростов−на-Дону", 6, 7), Triple("Мо‘сква", 2, 3),
            Triple("Москва\u0301", 5, 7), Triple("\u0308Москва", 0, 1),
            Triple("Е\u0308\u0301", 0, 3), Triple("Мо\u0085сква", 2, 3),
        )
        cases.forEach { (source, start, end) ->
            val expected = RussianNameParseResult.Invalid(NameIssue.UnsupportedCharacter(LetterRange(start, end)))
            assertEquals(source, expected, parseRussianName(source))
        }
    }

    @Test fun acceptsExactlyTheRussianAlphabetAndCanonicalCompositions() {
        val alphabet = "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯ"
        val result = parseRussianName(alphabet) as RussianNameParseResult.Success
        assertEquals(33, result.segments.size)
        assertEquals("абвгдеёжзийклмнопрстуфхцчшщъыьэюя", result.segments.map { it.value }.joinToString(""))
        val composed = parseRussianName("Е\u0308И\u0306") as RussianNameParseResult.Success
        assertEquals(listOf('ё', 'й'), composed.segments.map { it.value })
        assertEquals(listOf(LetterRange(0, 2), LetterRange(2, 4)), composed.segments.map { it.range })
    }

    @Test fun longInvalidCombiningSequenceIsOneErrorInsteadOfAPartiallyValidName() {
        val source = "Е" + "\u0308".repeat(4096)
        assertEquals(
            RussianNameParseResult.Invalid(NameIssue.UnsupportedCharacter(LetterRange(0, source.length))),
            parseRussianName(source),
        )
    }
}
