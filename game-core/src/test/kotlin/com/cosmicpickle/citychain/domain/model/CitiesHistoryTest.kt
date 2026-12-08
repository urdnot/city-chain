package com.cosmicpickle.citychain.domain.model

import org.junit.Assert.*
import org.junit.Test

class CitiesHistoryTest {
    @Test fun derivesScoreIdsAndOrderFromAcceptedMoves() {
        val history = CitiesHistory.of(TestCities.language, listOf(TestCities.appMoscow(), TestCities.humanAthens(), TestCities.appNewYork()))
        assertEquals(listOf("Москва", "Афины", "Нью-Йорк"), history.moves.map { it.canonicalName })
        assertEquals(listOf(Player.App, Player.Human, Player.App), history.moves.map { it.player })
        assertEquals(setOf("moscow", "athens", "new-york"), history.usedCityIds)
        assertEquals(12L, history.humanScore)
    }

    @Test fun rejectsInvalidTurnOrderAndDuplicateIdIncludingAnotherAlias() {
        listOf(
            listOf(TestCities.humanAthens()),
            listOf(TestCities.appMoscow(), TestCities.appNewYork()),
            listOf(TestCities.appMoscow(), TestCities.humanAthens(), TestCities.appMoscow()),
            listOf(TestCities.appMoscow(), TestCities.humanAthens(), TestCities.appNewYork(), TestCities.humanAthens()),
        ).forEach { moves ->
            assertThrows(IllegalArgumentException::class.java) { CitiesHistory.of(TestCities.language, moves) }
        }
        val sameId = TestCities.city("moscow", "Иное каноническое имя", listOf("Москва"))
        val humanSameId = Move(Player.Human, sameId, TestCities.language, 'я', LetterRange(0, 1), 1)
        assertThrows(IllegalArgumentException::class.java) {
            CitiesHistory.of(TestCities.language, listOf(TestCities.appMoscow(), humanSameId))
        }
    }

    @Test fun allowsDifferentIdsWithTheSameDisplayName() {
        val app = Move(Player.App, TestCities.homonymA, TestCities.language, 'о', LetterRange(8, 9))
        val human = Move(Player.Human, TestCities.homonymB, TestCities.language, 'о', LetterRange(8, 9), 3)
        val history = CitiesHistory.of(TestCities.language, listOf(app, human))
        assertEquals(setOf("same-a", "same-b"), history.usedCityIds)
        assertEquals(3L, history.humanScore)
    }

    @Test fun rejectsNegativePointsAndAppPointsAtTheMoveBoundary() {
        assertThrows(IllegalArgumentException::class.java) { TestCities.humanAthens(-1) }
        assertThrows(IllegalArgumentException::class.java) { TestCities.appMoscow().copy(points = 1) }
    }

    @Test fun rejectsScoreOverflowButAllowsMaximumScore() {
        val first = listOf(TestCities.appMoscow(), TestCities.humanAthens(Long.MAX_VALUE))
        assertEquals(Long.MAX_VALUE, CitiesHistory.of(TestCities.language, first).humanScore)
        val overflow = first + TestCities.appNewYork() +
            Move(Player.Human, TestCities.tver, TestCities.language, 'р', LetterRange(3, 4), 1)
        assertThrows(IllegalArgumentException::class.java) { CitiesHistory.of(TestCities.language, overflow) }
    }

    @Test fun sourceAndReturnedCollectionsCannotChangeHistory() {
        val source = mutableListOf(TestCities.appMoscow(), TestCities.humanAthens())
        val history = CitiesHistory.of(TestCities.language, source)
        source.clear()
        assertEquals(2, history.moves.size)
        assertEquals(12L, history.humanScore)
        assertThrows(UnsupportedOperationException::class.java) { (history.moves as MutableList).clear() }
        assertThrows(UnsupportedOperationException::class.java) { (history.usedCityIds as MutableSet).clear() }
    }
}
