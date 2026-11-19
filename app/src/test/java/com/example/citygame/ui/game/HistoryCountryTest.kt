package com.example.citygame.ui.game

import com.example.citygame.ui.components.shortenWithDots

import com.example.citygame.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class HistoryCountryTest {
    @Test fun ukrainianUsesEnglishEvenWhenCityHasNoEnglishName() {
        fun played(country: Map<String,String>, code: String? = "UA") = Move(Player.Human,
            City("uk-only", mapOf(GameLanguage.Ukrainian to CityNames("Київ")), countryCode=code, countryNames=country),
            GameLanguage.Ukrainian, 'в', LetterRange(3,4)).toPlayedCity()
        assertEquals("Україна",played(mapOf("uk" to "Україна","en" to "Ukraine")).countryName)
        assertEquals("Ukraine",played(mapOf("en" to "Ukraine")).countryName)
        assertEquals("UA",played(emptyMap()).countryName)
        assertEquals("—",played(emptyMap(),null).countryName)
    }
    private fun move(id: String = "one", code: String? = "AT", translations: Map<String, String> = emptyMap()) =
        Move(Player.Human, City(id, mapOf(GameLanguage.Russian to CityNames("Вена", listOf("Виенна"))),
            countryCode = code, countryNames = translations), GameLanguage.Russian, 'а', LetterRange(5, 6), playedName = "Виенна")

    @Test fun fallbackUsesMoveLanguageThenEnglishThenCodeThenDash() {
        assertEquals("Австрия", move(translations = mapOf("ru" to "Австрия", "en" to "Austria")).toPlayedCity().countryName)
        assertEquals("Austria", move(translations = mapOf("en" to "Austria")).toPlayedCity().countryName)
        assertEquals("AT", move().toPlayedCity().countryName)
        assertEquals("—", move(code = null).toPlayedCity().countryName)
        assertEquals("—", move(code = " ").toPlayedCity().countryName)
    }
    @Test fun aliasAndHomonymKeepSelectedCityCountryAndOriginalRange() {
        val a = move(translations = mapOf("ru" to "Австрия"))
        val b = move(id = "other", code = "XX", translations = mapOf("ru" to "Другая страна"))
        assertEquals("Виенна", a.toPlayedCity().playedName)
        assertEquals(a.letterRange, a.toPlayedCity().letterRange)
        assertEquals(listOf("Австрия", "Другая страна"), listOf(a, b).map { it.toPlayedCity().countryName })
    }
    @Test fun dotsFitAndLongestPrefixIsUsedWithoutCuttingCombiningCharacters() {
        val full = "Страна"
        assertEquals(full, shortenWithDots(full) { it.length <= 6 })
        assertEquals("Ст...", shortenWithDots(full) { it.length <= 5 })
        assertEquals("...", shortenWithDots(full) { it.length <= 3 })
        // A + combining acute is one character: do not return a dangling prefix before the mark.
        assertEquals("...", shortenWithDots("A\u0301BCD") { it.length <= 4 })
        assertEquals("A\u0301...", shortenWithDots("A\u0301BCDE") { it.length <= 5 })
        assertEquals("Страна", full)
    }
}
