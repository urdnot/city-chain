package com.example.citygame.ui.game

import com.example.citygame.ui.components.shortenWithDots

import com.example.citygame.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class HistoryCountryTest {
    @Test fun tallerPopulationUsesExistingPaddingBeforeGrowingTheViewport() {
        val normal = CaptionSpace(country = 20, population = 25, padding = 4)
        assertEquals(28, normal.total)
        assertEquals(8, normal.outerPadding(false))
        assertEquals(3, normal.outerPadding(true))
        val enlarged = CaptionSpace(country = 40, population = 51, padding = 4)
        assertEquals(51, enlarged.total)
        assertEquals(0, enlarged.outerPadding(true))
    }

    @Test fun exactFitAndOnePixelOverflow() {
        assertEquals(PopulationLine.Name, populationLine(180, 100, 30, 80))
        assertEquals(PopulationLine.Country, populationLine(179, 100, 30, 80))
        assertEquals(PopulationLine.Country, populationLine(110, 100, 30, 80))
        assertEquals(PopulationLine.Separate, populationLine(109, 100, 30, 80))
    }

    @Test fun metadataBelongsToTheSelectedCityEvenForSharedAliases() {
        fun played(player: Player, code: String?, count: Long) = Move(player,
            City(count.toString(), mapOf(GameLanguage.Russian to CityNames("Вена", listOf("Виенна"))),
                population = count, featureCode = code),
            GameLanguage.Russian, 'а', LetterRange(5, 6), playedName = "Виенна").toPlayedCity()
        val human = played(Player.Human, "PPLC", 100)
        val app = played(Player.App, "PPLA", 200)
        assertEquals(PlayedCity("Виенна", LetterRange(5, 6), "—", CityStatus.Capital, 100), human)
        assertEquals(human.copy(status = CityStatus.RegionalCenter, population = 200), app)
        listOf(null, "PPLA2", "PPL", "pplc").forEach { assertNull(played(Player.App, it, 1).status) }
    }

    @Test fun populationTruncatesWithoutRoundingOrLocaleSeparators() {
        mapOf(1L to "1", 12L to "12", 123L to "120", 999L to "990", 1000L to "1K",
            1234L to "1.2K", 1999L to "1.9K", 12345L to "12K", 123456L to "120K",
            999999L to "990K", 1000000L to "1M", 1200000L to "1.2M",
            12000000L to "12M", 123000000L to "120M").forEach { (value, expected) ->
            assertEquals(expected, compactPopulation(value))
        }
        listOf(null, 0L, -1L).forEach { assertNull(compactPopulation(it)) }
    }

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
