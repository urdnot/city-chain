package com.cosmicpickle.citychain.domain.model

import org.junit.Assert.*
import org.junit.Test

class GameResultTest {
    private fun newGame() = GameSession.newGame("session", TestCities.config)
    private val appMove get() = listOf(TestCities.appMoscow())
    private val humanMove get() = appMove + TestCities.humanAthens()

    @Test fun everyAppDefeatHasHumanWinnerAndNoNextPlayer() {
        listOf(HumanVictoryReason.AiNoMoves, HumanVictoryReason.ScoreTargetReached).forEach { reason ->
            val active = newGame().withAcceptedHistory(humanMove)
            val finished = active.withAcceptedHistory(active.history.moves, GameResult.HumanWon(reason))
            assertEquals(Player.Human, finished.result?.winner)
            assertEquals(GameResult.HumanWon(reason), finished.result)
            assertNull(finished.nextPlayer)
            assertEquals(active.history.moves, finished.history.moves)
            assertEquals(12L, finished.humanScore)
            assertNull(active.result)
        }
    }

    @Test fun humanSurrenderHasAppWinner() {
        val finished = newGame().withAcceptedHistory(appMove, GameResult.AppWon())
        assertEquals(Player.App, finished.result?.winner)
        assertEquals(HumanDefeatReason.HumanSurrendered, (finished.result as GameResult.AppWon).reason)
        assertNull(finished.nextPlayer)
    }

    @Test fun abandonedHasNoWinnerIncludingAnEmptySession() {
        listOf(emptyList(), appMove, humanMove).forEach { history ->
            val finished = newGame().withAcceptedHistory(history, GameResult.Abandoned)
            assertEquals(GameResult.Abandoned, finished.result)
            assertNull(finished.result?.winner)
            assertNull(finished.nextPlayer)
        }
    }

    @Test fun rejectsSurrenderWithEmptyHistoryOrWrongTurn() {
        listOf(GameResult.HumanWon(HumanVictoryReason.AiNoMoves), GameResult.HumanWon(HumanVictoryReason.ScoreTargetReached), GameResult.AppWon()).forEach { result ->
            assertThrows(IllegalArgumentException::class.java) { newGame().withAcceptedHistory(emptyList(), result) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            newGame().withAcceptedHistory(appMove, GameResult.HumanWon(HumanVictoryReason.AiNoMoves))
        }
        assertThrows(IllegalArgumentException::class.java) { newGame().withAcceptedHistory(humanMove, GameResult.AppWon()) }
    }

    @Test fun finishedSessionCannotBeExtendedOrReopened() {
        val finished = newGame().withAcceptedHistory(appMove, GameResult.AppWon())
        assertThrows(IllegalArgumentException::class.java) { finished.withAcceptedHistory(humanMove) }
        assertThrows(IllegalArgumentException::class.java) { finished.withAcceptedHistory(appMove) }
        assertEquals(GameResult.AppWon(), finished.result)
        assertEquals(appMove, finished.history.moves)
    }
}
