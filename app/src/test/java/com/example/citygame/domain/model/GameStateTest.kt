package com.example.citygame.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameStateTest {
    @Test
    fun newGameCreatesEmptyHumanTurnState() {
        val state = GameState.newGame(Difficulty.Medium)

        assertEquals(Difficulty.Medium, state.difficulty)
        assertEquals(GameStatus.HumanTurn, state.status)
        assertNull(state.requiredFirstLetter)
        assertTrue(state.moveHistory.isEmpty())
        assertTrue(state.usedCityIds.isEmpty())
    }

    @Test
    fun moveHistoryKeepsMoveOrderAndPlayers() {
        val moscow = City(id = "moscow", name = "Москва", country = "Россия")
        val athens = City(id = "athens", name = "Афины", country = "Греция")

        val state = GameState(
            difficulty = Difficulty.Hard,
            status = GameStatus.HumanTurn,
            requiredFirstLetter = 'ы',
            moveHistory = listOf(
                Move(Player.Human, moscow),
                Move(Player.App, athens)
            ),
            usedCityIds = setOf(moscow.id, athens.id)
        )

        assertEquals(listOf("Москва", "Афины"), state.moveHistory.map { it.city.name })
        assertEquals(listOf(Player.Human, Player.App), state.moveHistory.map { it.player })
    }

    @Test
    fun usedCityIdsContainsPlayedCitiesWithoutOrderRequirement() {
        val moscow = City(id = "moscow", name = "Москва")
        val athens = City(id = "athens", name = "Афины")

        val state = GameState.newGame(Difficulty.Easy).copy(
            moveHistory = listOf(
                Move(Player.Human, moscow),
                Move(Player.App, athens)
            ),
            usedCityIds = setOf(athens.id, moscow.id)
        )

        assertEquals(setOf("moscow", "athens"), state.usedCityIds)
    }

    @Test
    fun gameStateAllowsRestoringSessionSequence() {
        val moves = listOf(
            Move(Player.Human, City(id = "moscow", name = "Москва")),
            Move(Player.App, City(id = "athens", name = "Афины")),
            Move(Player.Human, City(id = "syktyvkar", name = "Сыктывкар"))
        )

        val state = GameState(
            difficulty = Difficulty.Expert,
            status = GameStatus.AppTurn,
            requiredFirstLetter = 'р',
            moveHistory = moves,
            usedCityIds = moves.map { it.city.id }.toSet()
        )

        val restoredSequence = state.moveHistory.map { "${it.player}:${it.city.name}" }

        assertEquals(
            listOf("Human:Москва", "App:Афины", "Human:Сыктывкар"),
            restoredSequence
        )
        assertEquals(setOf("moscow", "athens", "syktyvkar"), state.usedCityIds)
    }
}
