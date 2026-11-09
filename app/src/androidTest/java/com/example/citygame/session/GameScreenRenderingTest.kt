package com.example.citygame.session

import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.citygame.domain.engine.EngineRejection
import com.example.citygame.domain.model.*
import com.example.citygame.domain.validation.RejectionReason
import com.example.citygame.ui.GameScreen
import com.example.citygame.ui.theme.CityGameTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class GameScreenRenderingTest {
    @get:Rule val ui = createComposeRule()

    @Test fun historyUsesPlayedAliasOriginalRangeLongScoreAndOnlyAcceptedRows() {
        fun city(id: String, name: String, aliases: List<String> = emptyList()) = City(id, mapOf(GameLanguage.Russian to CityNames(name, aliases)))
        val start = Move(Player.App, city("s", "Москва"), GameLanguage.Russian, 'а', LetterRange(5, 6))
        val human = Move(Player.Human, city("a", "Астрахань", listOf("Астрахан")), GameLanguage.Russian,
            'н', LetterRange(7, 8), Long.MAX_VALUE - 10, "Астрахан")
        val app = Move(Player.App, city("n", "Нью-Йорк"), GameLanguage.Russian, 'к', LetterRange(7, 8))
        val session = GameSession.newGame("render", SessionConfig(GameLanguage.Russian, Difficulty.Expert, "r", "c"))
            .withAcceptedHistory(listOf(start, human, app))
        var state by mutableStateOf(AppSessionState(route = SessionRoute.Game, session = session))
        ui.setContent { CityGameTheme { GameScreen(state, {}, {}, {}, {}) } }
        ui.onNodeWithText("Очки: ${Long.MAX_VALUE - 10}").assertExists()
        ui.onNodeWithTag("game-history").performScrollToIndex(1)
        val text = ui.onNodeWithTag("move-name-1").fetchSemanticsNode().config[SemanticsProperties.Text].single()
        assertEquals("Астрахан", text.text); assertEquals(7, text.spanStyles.single().start); assertEquals(8, text.spanStyles.single().end)
        ui.onNodeWithTag("move-3").assertDoesNotExist()
        ui.runOnIdle { state = state.copy(game = GamePresentation(message = GameMessage.Rejected(EngineRejection.InvalidMove(RejectionReason.NoMatch)))) }
        ui.onNodeWithText("Сорри, нет такого города(").assertExists()
        ui.onNodeWithText("Очки: ${Long.MAX_VALUE - 10}").assertExists()
        ui.runOnIdle { state = state.copy(session = session.withAcceptedHistory(session.history.moves, GameResult.AppWon())) }
        ui.onNodeWithText("Игра завершена").assertExists()
        ui.onNodeWithTag("city-input").assertIsNotEnabled()
        ui.onNodeWithContentDescription("Подтвердить город").assertIsNotEnabled()
        ui.onNodeWithContentDescription("Закрыть приложение").assertDoesNotExist()
    }
}
