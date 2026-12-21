package com.cosmicpickle.citychain.ui.game

import com.cosmicpickle.citychain.ui.components.shortenWithDots

import com.cosmicpickle.citychain.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class HistoryCountryTest {
    private fun lines(name: String, width: Int, prefix: Int = 0, gameLetterStart: Int = name.lastIndex) =
        historyLineEnds(name, width, prefix, gameLetterStart) { a, b -> name.substring(a, b).trim().length * 10 }

    @Test fun exactFitAndOnePixelOverflow() {
        assertEquals(listOf(4), lines("Вена", 50, 10))
        assertEquals(listOf(2, 4), lines("Вена", 49, 10))
        assertEquals(listOf(4), lines("Вена", 70, 10))
    }

    @Test fun naturalBreaksAndGraphemes() {
        assertEquals(listOf(4, 8), lines("Нью-Йорк", 60))
        assertEquals(listOf(4, 8), lines("New York", 60))
        assertEquals(listOf(2, 5), lines("Вен\u0301а", 30))
        assertEquals(listOf(2, 4), lines("Вена", 20))
    }

    @Test fun wrapsBeforeTheLetterPrecedingTheGameLetter() {
        assertEquals(listOf(6, 9), lines("Ярославль", 80, gameLetterStart = 7))
        assertEquals(listOf(1, 6), lines("Ло’рьь", 50, gameLetterStart = 3))
    }

    @Test fun wrapsAfterTheRightmostSeparator() {
        assertEquals(listOf(11, 16), lines("Андорра-ла-Велья", 150))
        assertEquals(listOf(11, 16), lines("Андорра‑да‑Велья", 150))
        assertEquals(listOf(11, 16), lines("Andorra la Vella", 150))
        assertEquals(listOf(13, 16), lines("La Roche-sur-Yon", 150))
        assertEquals(listOf(14, 18), lines("Bielsko-Biała Nowa", 160))
    }

    @Test fun longBeginningPreservesTheLastPartOnItsOwnLine() {
        assertEquals(listOf(8, 11, 16), lines("Андорра-ла-Велья", 90, 10))
        assertEquals(listOf(4, 8, 11), lines("New Hamburg", 45))
    }

    @Test fun narrowRowsKeepAsMuchOfTheNameAsFits() {
        assertEquals(listOf(1, 2), lines("Яя", 15))
        assertEquals(listOf(1), lines("Я", 5))
        assertEquals(listOf(2, 4), lines("Вена", 25))
        assertEquals(listOf(4), lines("Вена", 60))
    }

    @Test fun metadataBelongsToTheSelectedCityEvenForSharedAliases() {
        fun played(player: Player, code: String?, count: Long) = Move(player,
            City(count.toString(), mapOf(GameLanguage.Russian to CityNames("Вена", listOf("Виенна"))),
                population = count, featureCode = code),
            GameLanguage.Russian, 'а', LetterRange(5, 6), playedName = "Виенна").toPlayedCity()
        val human = played(Player.Human, "PPLC", 100)
        val app = played(Player.App, "PPLA", 200)
        assertEquals(PlayedCity("Виенна", LetterRange(5, 6), "—", CityStatus.Capital, 100, "100",
            independentAnswer = true), human)
        assertEquals(human.copy(status = CityStatus.RegionalCenter, population = 200, cityId = "200",
            independentAnswer = false), app)
        assertEquals("https://www.geonames.org/100/", human.geoNamesUrl)
        assertEquals("https://www.geonames.org/200/", app.geoNamesUrl)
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

    @Test fun onlyPositiveDecimalCatalogIdsProvideLinks() {
        val city = move("616052").toPlayedCity()
        assertEquals("https://www.geonames.org/616052/", city.geoNamesUrl)
        listOf(null, "", "0", "-1", "+1", "1/other", "preview").forEach {
            assertNull(city.copy(cityId = it).geoNamesUrl)
        }
    }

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
