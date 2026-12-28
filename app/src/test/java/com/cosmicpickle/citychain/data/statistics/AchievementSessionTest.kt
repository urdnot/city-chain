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
        assertTrue(changed.answeredChange)
        assertFalse(text.change('a').interrupt().accept(answer).answeredChange)
        assertNull(changed.runs[Unaided])
        var next = changed
        repeat(30) { next = next.accept(answer) }
        assertEquals(30, next.best[Unaided])
    }

    @Test fun survivalUsesStrictTimeAndConsecutiveAnswers() {
        var p = PartyAchievements()
        repeat(4) { p = p.accept(answer) }
        p = p.accept(answer.copy(answerNanos = 5_000_000_000L)).accept(answer)
        assertEquals(4, p.best[Fast])
        assertEquals(1, p.runs[Fast])
        p = p.hint(false).accept(answer)
        assertNull(p.runs[Fast])
        repeat(12) { p = p.accept(answer) }
        assertEquals(19, p.runs[Unbroken])
        p = p.interrupt().accept(answer)
        assertEquals(1, p.runs[Unbroken])
        assertEquals(19, p.best[Unbroken])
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
