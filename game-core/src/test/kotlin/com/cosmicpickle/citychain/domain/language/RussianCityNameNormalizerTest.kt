package com.cosmicpickle.citychain.domain.language

import com.cosmicpickle.citychain.domain.model.CityNames
import com.cosmicpickle.citychain.domain.model.LetterRange
import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class RussianCityNameNormalizerTest {
    private val normalizer = RussianCityNameNormalizer()

    @Test fun normalizesCaseAndYoWithoutLosingShortIOrChangingSourceNames() {
        val examples = mapOf(
            " Москва " to "москва", "ОРЁЛ" to "орел", "Йошкар-Ола" to "йошкар-ола",
            "Й" to "й", "И" to "и", "Ё" to "е", "ЬЫЙ" to "ьый",
        )
        examples.forEach { (source, expected) ->
            val names = CityNames(source, listOf("Алиас"))
            assertEquals(source, NameNormalizationResult.Success(expected), normalizer.normalize(names.canonicalName))
            assertEquals(source, names.canonicalName)
            assertEquals(listOf("Алиас"), names.aliases)
        }
    }

    @Test fun composedAndDecomposedRussianLettersHaveEquivalentKeys() {
        val examples = mapOf(
            "Орёл" to "орел", "Оре\u0308л" to "орел", "Е\u0308" to "е",
            "И\u0306" to "й", "и\u0306ошкар-ола" to "йошкар-ола",
        )
        examples.forEach { (source, expected) ->
            assertEquals(source, NameNormalizationResult.Success(expected), normalizer.normalize(source))
        }
    }

    @Test fun doesNotDependOnDefaultLocale() {
        val original = Locale.getDefault()
        try {
            listOf(Locale.ROOT, Locale.forLanguageTag("tr-TR"), Locale.forLanguageTag("ru-RU"), Locale.US).forEach { locale ->
                Locale.setDefault(locale)
                assertEquals(NameNormalizationResult.Success("йошкар-ола орел"), normalizer.normalize("ЙОШКАР-ОЛА ОРЁЛ"))
            }
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test fun trimsAndCollapsesEverySupportedSpaceWithoutJoiningWords() {
        val codePoints = (0x0009..0x000D).toList() + listOf(0x0020, 0x00A0, 0x1680) +
            (0x2000..0x200A).toList() + listOf(0x2028, 0x2029, 0x202F, 0x205F, 0x3000)
        codePoints.forEach { codePoint ->
            val space = codePoint.toChar().toString()
            assertEquals("U+${codePoint.toString(16)}", NameNormalizationResult.Success("нижний новгород"),
                normalizer.normalize("${space}Нижний${space}${space}Новгород${space}"))
        }
        assertEquals(NameNormalizationResult.Success("нижний новгород"), normalizer.normalize("  Нижний\u00A0\u202FНовгород  "))
    }

    @Test fun canonicalizesSupportedHyphensAndRemovesRepeatedAndTerminalHyphens() {
        listOf('-', '\u2010', '\u2011').forEach { hyphen ->
            assertEquals(NameNormalizationResult.Success("ростов-на-дону"), normalizer.normalize(" Ростов $hyphen на $hyphen Дону "))
        }
        assertEquals(NameNormalizationResult.Success("ростов-на-дону"), normalizer.normalize("Ростов--на-Дону"))
        assertEquals(NameNormalizationResult.Success("а-б"), normalizer.normalize("А - - Б"))
        assertEquals(NameNormalizationResult.Success("москва"), normalizer.normalize(" - Москва - "))
    }

    @Test fun returnsExplicitErrorsInsteadOfCleaningBadInput() {
        assertEquals(NameNormalizationResult.InvalidName(NameIssue.EmptyInput), normalizer.normalize(" \t"))
        assertEquals(NameNormalizationResult.InvalidName(NameIssue.NoRussianLetters), normalizer.normalize(" - - "))
        listOf("Москва!", "Москва1", "Москва\u200B", "Москва—").forEach { source ->
            assertEquals(source, NameNormalizationResult.InvalidName(NameIssue.UnsupportedCharacter(LetterRange(6, 7))), normalizer.normalize(source))
        }
    }
}
