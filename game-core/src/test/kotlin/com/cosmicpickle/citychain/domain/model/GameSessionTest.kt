package com.cosmicpickle.citychain.domain.model

import org.junit.Assert.*
import org.junit.Test

class GameSessionTest {
    @Test fun newGameStartsWithAppForEveryDifficulty() {
        Difficulty.entries.forEach { difficulty ->
            val config = TestCities.config.copy(difficulty = difficulty)
            val state = GameSession.newGame("session-$difficulty", config)
            assertEquals(GameStatus.AppTurn, state.status)
            assertEquals(Player.App, state.nextPlayer)
            assertTrue(state.history.moves.isEmpty())
            assertTrue(state.usedCityIds.isEmpty())
            assertEquals(0L, state.humanScore)
            assertNull(state.requiredFirstLetter)
            assertNull(state.result)
        }
    }

    @Test fun publicFactoryRejectsBlankSessionIds() {
        listOf("", " \t").forEach { id ->
            assertThrows(IllegalArgumentException::class.java) { GameSession.newGame(id, TestCities.config) }
        }
    }

    @Test fun successiveSnapshotsKeepOrderPlayersIdentityAndConfiguration() {
        val initial = GameSession.newGame("session", TestCities.config)
        val first = initial.withAcceptedHistory(listOf(TestCities.appMoscow()))
        assertEquals(Player.Human, first.nextPlayer)
        assertEquals('а', first.requiredFirstLetter)
        val second = first.withAcceptedHistory(first.history.moves + TestCities.humanAthens())
        assertEquals(Player.App, second.nextPlayer)
        assertEquals('н', second.requiredFirstLetter)
        val third = second.withAcceptedHistory(second.history.moves + TestCities.appNewYork())
        assertEquals(listOf("Москва", "Афины", "Нью-Йорк"), third.history.moves.map { it.canonicalName })
        assertEquals(listOf(Player.App, Player.Human, Player.App), third.history.moves.map { it.player })
        assertEquals(setOf("new-york", "athens", "moscow"), third.usedCityIds)
        assertEquals(12L, third.humanScore)
        assertEquals('к', third.requiredFirstLetter)
        assertEquals(initial.sessionId, third.sessionId)
        assertSame(initial.config, third.config)
        assertTrue(initial.history.moves.isEmpty())
        assertEquals(0L, first.humanScore)
        assertEquals(listOf("moscow"), first.history.moves.map { it.cityId })
    }

    @Test fun cannotReplaceOrRemovePreviouslyAcceptedMoves() {
        val initial = GameSession.newGame("session", TestCities.config)
        val first = initial.withAcceptedHistory(listOf(TestCities.appMoscow()))
        val changedPrefix = listOf(TestCities.appMoscow().copy(gameLetter = 'б'), TestCities.humanAthens())
        assertThrows(IllegalArgumentException::class.java) { first.withAcceptedHistory(changedPrefix) }
        assertThrows(IllegalArgumentException::class.java) { first.withAcceptedHistory(emptyList()) }
        assertEquals('а', first.requiredFirstLetter)
        assertEquals(0L, first.humanScore)
    }

    @Test fun originalAndReturnedNestedCollectionsCannotChangeASnapshot() {
        val aliases = mutableListOf("Алиас")
        val names = mutableMapOf(TestCities.language to CityNames("Город", aliases))
        val city = City("first", names)
        val moves = mutableListOf(Move(Player.App, city, TestCities.language, 'д', LetterRange(4, 5)))
        val initial = GameSession.newGame("session", TestCities.config)
        val first = initial.withAcceptedHistory(moves)
        aliases.clear()
        names.clear()
        moves.clear()
        assertEquals(listOf("Алиас"), first.history.moves.single().city.names.getValue(TestCities.language).aliases)
        assertEquals(1, first.history.moves.size)
        assertThrows(UnsupportedOperationException::class.java) { (first.history.moves as MutableList).clear() }
        assertThrows(UnsupportedOperationException::class.java) { (first.usedCityIds as MutableSet).clear() }
        assertTrue(initial.history.moves.isEmpty())
    }

    @Test fun failedExpansionLeavesExistingSnapshotUnchanged() {
        val state = GameSession.newGame("session", TestCities.config).withAcceptedHistory(listOf(TestCities.appMoscow()))
        assertThrows(IllegalArgumentException::class.java) {
            state.withAcceptedHistory(state.history.moves + TestCities.appNewYork())
        }
        assertEquals(listOf(TestCities.appMoscow()), state.history.moves)
        assertEquals(setOf("moscow"), state.usedCityIds)
        assertEquals(Player.Human, state.nextPlayer)
    }
}
