package com.cosmicpickle.citychain.data.statistics

import com.cosmicpickle.citychain.data.statistics.Metric.*
import com.cosmicpickle.citychain.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class AchievementSessionTest {
    private val answer = XpAnswer("PL", true, 1_000_000L, 'a', 'a', 5, true, 4_999_999_999, true)

    @Test fun revisionAndNonPlayerTransitions() {
        val session = GameSession.newGame("first", SessionConfig(GameLanguage.Russian, Difficulty.Easy, "rules", "catalog"))
        val state = PartyAchievements().accept(answer)
        assertSame(state, state.advance(null, session, null, null))
        assertEquals(1, state.interrupt().best[SameCountry])
        assertTrue(state.interrupt().runs.isEmpty())
    }

    @Test fun geographyAndSpelling() {
        val cities = AchievementCities()
        val groups = XpContinent.entries.mapIndexed { i, c -> "c$i" to c }.toMap()
        repeat(15) { i ->
            cities.add("$i", answer.copy(country = "c${i%5}", firstLetter = 'a'+i,
                nameLetters = if (i < 5) 10 else if (i < 10) 4 else 6,
                population = when (i) {
                    10 -> 0L
                    11 -> null
                    12 -> 10000L
                    13 -> 999999L
                    14 -> 1000000L
                    else -> if (i == 0) 1L else 9999L
                }), groups)
        }
        val values = cities.records()
        assertEquals(10L, values[Small])
        assertEquals(1L, values[Metros])
        assertEquals(15L, values[Alphabet])
        assertEquals(15L, values[Capitals])
        assertEquals(5L, values[Continents])
        assertEquals(5L, values[LongNames])
        assertEquals(5L, values[ShortNames])
        assertEquals(15L, values[Endurance])
    }

    @Test fun threeCitiesFromEachContinentWithBothAmericasInOneGroup() {
        val groups = mapOf("PL" to XpContinent.Europe, "AU" to XpContinent.Oceania,
            "JP" to XpContinent.Asia, "NG" to XpContinent.Africa,
            "BR" to XpContinent.Americas, "CA" to XpContinent.Americas)
        val cities = AchievementCities()
        fun add(code: String) = cities.add(cities.count.toString(), answer.copy(country = code), groups)
        repeat(3) { listOf("PL", "JP", "NG", "AU").forEach(::add) }
        listOf("CA", "BR", "AU", "XX").forEach(::add)
        assertEquals(4L, cities.records()[Continents])
        add("BR")
        assertEquals(5L, cities.records()[Continents])
    }

    @Test fun countryWindowsRetainOnlyTheLongestEligibleSuffix() {
        var p = PartyAchievements()
        "ABCBDEFGHIJ".forEach { p = p.accept(answer.copy(country = "$it$it")) }
        assertEquals(9, p.best[DifferentCountries])
        p = p.accept(answer.copy(country = "KK"))
        assertEquals(10, p.best[DifferentCountries])
        assertEquals("CBDEFGHIJK", p.countries.joinToString("") { it.take(1) })
        repeat(8) { p = p.accept(answer.copy(country = "KK")) }
        assertEquals(9, p.best[SameCountry])
        p = p.accept(answer.copy(country = "KK"))
        assertEquals(10, p.best[SameCountry])
        assertEquals(1, p.runs[DifferentCountries])
        assertEquals(10, p.best[DifferentCountries])
    }

    @Test fun letterSeriesAndLengthsUseIndependentBoundaries() {
        val cities = AchievementCities()
        fun add(i: Int, length: Int) = cities.add(cities.count.toString(),
            answer.copy(firstLetter = 'a' + i, nameLetters = length), emptyMap())
        repeat(14) { add(it, 4) }
        repeat(9) { add(it, 10) }
        add(0, 5)
        add(0, 9)
        assertEquals(14L, cities.records()[Alphabet])
        assertEquals(14L, cities.records()[ShortNames])
        assertEquals(9L, cities.records()[LongNames])
        add(14, 4)
        add(0, 10)
        assertEquals(15L, cities.records()[Alphabet])
        assertEquals(15L, cities.records()[ShortNames])
        assertEquals(10L, cities.records()[LongNames])

        var party = PartyAchievements()
        for (len in listOf(5, 5, 6, 7, 8)) party = party.accept(answer.copy(nameLetters = len))
        assertEquals(4, party.best[Growing])
        assertEquals(5, party.best[SameEnding])
        party = party.accept(answer.copy(firstLetter = 'b', lastLetter = 'c', nameLetters = 9))
        assertEquals(5, party.best[Growing])
        assertEquals(1, party.runs[SameEnding])
        assertNull(party.runs[Loops])
        party = party.interrupt()
        for (letter in "xyz") party = party.accept(answer.copy(firstLetter = letter, lastLetter = letter))
        assertEquals(3, party.runs[Loops])
        assertEquals(1, party.runs[Growing])
    }

    @Test fun windowsAndPersonalBests() {
        var p = PartyAchievements()
        "ABCBDEF".forEach { p = p.accept(answer.copy(country = "$it$it")) }
        assertEquals(5, p.best[DifferentCountries])
        assertEquals(1, p.best[SameCountry])
        assertEquals(7, p.best[SameEnding])
        assertEquals(7, p.best[Loops])
        listOf(5, 5, 6, 7, 4).forEach { p = p.accept(answer.copy(nameLetters = it)) }
        assertEquals(5, p.best[SameCountry])
        assertEquals(3, p.best[Growing])
        val missing = p.accept(answer.copy(country = null, lastLetter = null))
        assertNull(missing.runs[SameCountry])
        assertNull(missing.runs[SameEnding])
        assertNull(missing.runs[Loops])
    }

    @Test fun assistanceAndChangeAreTurnScoped() {
        val text = PartyAchievements().hint(false).accept(answer)
        assertTrue(text.assisted)
        assertFalse(text.paid)
        assertNull(text.runs[Unaided])
        assertEquals(1, text.runs[SameCountry])
        assertTrue(text.hint(true).paid)
        val changed = text.change('b').change('a').accept(answer)
        assertEquals(1, changed.answeredChanges)
        assertEquals(0, text.change('a').interrupt().accept(answer).answeredChanges)
        assertEquals(1, changed.change('a').joker().accept(answer).answeredChanges)
        assertEquals(1, changed.change('a').interrupt().accept(answer).answeredChanges)
        assertEquals(1, changed.change('x').accept(answer).answeredChanges)
        assertNull(changed.runs[Unaided])
        var next = changed
        repeat(59) { next = next.accept(answer) }
        assertEquals(59, next.best[Unaided])
        assertEquals(60, next.accept(answer).best[Unaided])
        assertEquals(1, next.answeredChanges)
        assertNull(next.hint(true).accept(answer).runs[Unaided])
        assertNull(next.change('a').accept(answer).runs[Unaided])
    }

    @Test fun survivalUsesStrictTimeAndConsecutiveAnswers() {
        var p = PartyAchievements()
        repeat(9) { p = p.accept(answer) }
        p = p.accept(answer.copy(answerNanos = 5_000_000_000L)).accept(answer)
        assertEquals(9, p.best[Fast])
        assertEquals(1, p.runs[Fast])
        p = p.hint(false).accept(answer)
        assertNull(p.runs[Fast])
        repeat(10) { p = p.accept(answer) }
        assertEquals(10, p.best[Fast])
        repeat(37) { p = p.accept(answer) }
        assertEquals(59, p.runs[Unbroken])
        assertEquals(60, p.accept(answer).best[Unbroken])
        p = p.interrupt().accept(answer)
        assertEquals(1, p.runs[Unbroken])
        assertEquals(59, p.best[Unbroken])
    }

    @Test fun matchingEndingsShareOneContinuousSeries() {
        var p = PartyAchievements()
        for (i in 1..50) {
            p = p.accept(answer)
            assertEquals(i, p.best[Hits])
        }
        p = p.accept(answer.copy(hit = false))
        assertNull(p.runs[Hits])
        assertEquals(50, p.best[Hits])
    }
}
