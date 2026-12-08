package com.cosmicpickle.citychain.domain.language

import com.cosmicpickle.citychain.domain.model.LetterRange
import org.junit.Assert.*
import org.junit.Test

class RussianCityLetterRulesTest {
    private val rules = RussianCityLetterRules()
    private val lastPolicy: LastSymbolPolicy = rules

    @Test fun firstLetterSkipsSeparatorsButNotSuffixExceptions() {
        val examples = listOf(
            Triple("Йошкар-Ола", 'й', LetterRange(0, 1)),
            Triple("  Ёлка", 'е', LetterRange(2, 3)),
            Triple("- \u00A0Йошкар-Ола", 'й', LetterRange(3, 4)),
            Triple("Ьгород", 'ь', LetterRange(0, 1)),
            Triple("Ъгород", 'ъ', LetterRange(0, 1)),
            Triple("Ыгород", 'ы', LetterRange(0, 1)),
        )
        examples.forEach { (source, letter, range) ->
            assertEquals(source, CitySymbolResult.Found(letter, range), rules.firstSymbol(source))
        }
    }

    @Test fun lastLetterMatchesEveryBasicRussianEnding() {
        val examples = listOf(
            Triple("Москва", 'а', LetterRange(5, 6)),
            Triple("Тверь", 'р', LetterRange(3, 4)),
            Triple("Пермь", 'м', LetterRange(3, 4)),
            Triple("Алматы", 'т', LetterRange(4, 5)),
            Triple("Великий", 'и', LetterRange(5, 6)),
            Triple("Йошкар-Ола", 'а', LetterRange(9, 10)),
            Triple("Набережные Челны", 'н', LetterRange(14, 15)),
            Triple("Аё", 'е', LetterRange(1, 2)),
        )
        examples.forEach { (source, letter, range) ->
            assertEquals(source, CitySymbolResult.Found(letter, range), lastPolicy.lastSymbol(source))
        }
    }

    @Test fun skipsWholeSuffixChainsIncludingSeparatorsAndUppercase() {
        listOf("Аьъый - ", "АЬЪЫЙ", "Аь - ъ\u00A0ы-й -", "Аь\u2010ъ\u2011ы й").forEach { source ->
            assertEquals(source, CitySymbolResult.Found('а', LetterRange(0, 1)), lastPolicy.lastSymbol(source))
        }
    }

    @Test fun noPlayableLetterIsDifferentFromEmptyInputAndNoLetters() {
        listOf("ЬЪЫЙ", "ы", " - ь-й ").forEach { source ->
            assertEquals(source, CitySymbolResult.NoPlayableLetter, lastPolicy.lastSymbol(source))
            assertTrue(rules.firstSymbol(source) is CitySymbolResult.Found)
        }
        listOf("", " \t").forEach { source ->
            assertEquals(CitySymbolResult.InvalidName(NameIssue.EmptyInput), lastPolicy.lastSymbol(source))
            assertEquals(CitySymbolResult.InvalidName(NameIssue.EmptyInput), rules.firstSymbol(source))
        }
        assertEquals(CitySymbolResult.InvalidName(NameIssue.NoRussianLetters), lastPolicy.lastSymbol(" - - "))
        assertEquals(CitySymbolResult.Found('е', LetterRange(0, 1)), lastPolicy.lastSymbol("Ё"))
    }

    @Test fun validatesWholeNameBeforeReturningEitherLetter() {
        listOf(
            Triple("!Москва", 0, 1), Triple("Мoсква", 1, 2),
            Triple("Москва!", 6, 7), Triple("Москва😀", 6, 8), Triple("ЬЫЙ!", 3, 4),
        ).forEach { (source, start, end) ->
            val expected = CitySymbolResult.InvalidName(NameIssue.UnsupportedCharacter(LetterRange(start, end)))
            assertEquals(source, expected, rules.firstSymbol(source))
            assertEquals(source, expected, lastPolicy.lastSymbol(source))
        }
    }

    @Test fun rangesReferToSourceBeforeTrimmingHyphenChangesOrNfcComposition() {
        val examples = listOf(
            Triple("  Тверь  ", 'р', LetterRange(5, 6)),
            Triple("Йошкар - Ола", 'а', LetterRange(11, 12)),
            Triple("Ае\u0308", 'е', LetterRange(1, 3)),
            Triple("АЕ\u0308Ь", 'е', LetterRange(1, 3)),
            Triple("Аи\u0306", 'а', LetterRange(0, 1)),
        )
        examples.forEach { (source, letter, range) ->
            val result = lastPolicy.lastSymbol(source)
            assertEquals(source, CitySymbolResult.Found(letter, range), result)
            assertEquals(NameNormalizationResult.Success(letter.toString()),
                RussianCityNameNormalizer().normalize(source.substring(range.startInclusive, range.endExclusive)))
        }
        val source = "И\u0306ошкар-Ола"
        assertEquals(CitySymbolResult.Found('й', LetterRange(0, 2)), rules.firstSymbol(source))
        assertEquals("И\u0306", source.substring(0, 2))
    }
}
