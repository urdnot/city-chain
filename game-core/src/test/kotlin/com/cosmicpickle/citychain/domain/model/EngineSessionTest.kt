package com.cosmicpickle.citychain.domain.model

import com.cosmicpickle.citychain.domain.search.*
import com.cosmicpickle.citychain.domain.validation.*
import org.junit.Assert.*
import org.junit.Test

class EngineSessionTest {
    private fun humanTurn() = GameSession.newGame("s", TestCities.config)
        .transition(GameStatus.HumanTurn, listOf(TestCities.appMoscow()))

    @Test fun choiceHasOneRevisionAndKeepsAcceptedHistory() {
        val initial = humanTurn()
        val lookup = InMemoryPlayerCitiesLookup(listOf(TestCities.athens), initial.config.catalogVersion)
        val validator = PlayerMoveValidator(CityNameResolver(lookup), initial.config.rulesVersion)
        val pending = (validator.validate("Афини", ValidationContext(initial, initial.revision)) as ValidationResult.Suggestions).pending
        val choice = GameChoice(ChoiceToken("s", 2), pending)
        val waiting = initial.transition(GameStatus.AwaitingChoice, pendingChoice = choice)
        assertEquals(2L, waiting.revision)
        assertSame(initial.history, waiting.history)
        assertNull(waiting.nextPlayer)
        assertEquals(GameStatus.HumanTurn, initial.status)
        val cancelled = waiting.transition(GameStatus.HumanTurn)
        assertNull(cancelled.pendingChoice)
        assertEquals(3L, cancelled.revision)
        assertThrows(IllegalArgumentException::class.java) { initial.transition(GameStatus.AwaitingChoice) }
        assertThrows(IllegalArgumentException::class.java) { initial.transition(GameStatus.AppTurn) }
        assertThrows(IllegalArgumentException::class.java) { initial.transition(GameStatus.HumanTurn, emptyList()) }
    }

    @Test fun victoryIsActiveUntilFinishedAndCannotBeErased() {
        val appTurn = humanTurn().transition(GameStatus.AppTurn, listOf(TestCities.appMoscow(), TestCities.humanAthens(50)))
        val won = appTurn.transition(GameStatus.AwaitingFinishOrContinue, humanVictory = HumanVictoryReason.ScoreTargetReached)
        assertThrows(IllegalArgumentException::class.java) {
            won.transition(GameStatus.Finished(GameResult.HumanWon(HumanVictoryReason.ScoreTargetReached)),
                completionReason = CompletionReason.AiNoMoves)
        }
        assertNull(won.result)
        val continued = won.transition(GameStatus.HumanTurn, won.history.moves + TestCities.appNewYork(), continuedAfterVictory = true)
        assertThrows(IllegalArgumentException::class.java) { continued.transition(GameStatus.HumanTurn, humanVictory = null) }
        assertThrows(IllegalArgumentException::class.java) { continued.transition(GameStatus.HumanTurn, continuedAfterVictory = false) }
        assertThrows(IllegalArgumentException::class.java) { continued.withAcceptedHistory(continued.history.moves, GameResult.AppWon()) }
        assertEquals(continued.humanVictory, continued.withAcceptedHistory(continued.history.moves).humanVictory)
        val finished = continued.transition(GameStatus.Finished(GameResult.HumanWon(HumanVictoryReason.ScoreTargetReached)),
            completionReason = CompletionReason.ExplicitFinish)
        assertEquals(Player.Human, finished.result!!.winner)
        assertThrows(IllegalArgumentException::class.java) { finished.transition(GameStatus.HumanTurn) }
        assertThrows(IllegalArgumentException::class.java) { finished.withAcceptedHistory(finished.history.moves) }
        assertEquals(50L, won.humanScore)
        assertFalse(won.continuedAfterVictory)
    }
}
