package com.example.citygame.session

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.citygame.data.scores.*
import com.example.citygame.data.settings.LastGameSettings
import com.example.citygame.domain.model.Difficulty
import com.example.citygame.ui.*
import com.example.citygame.ui.theme.CityGameTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.IOException

class MenuScreensTest {
    @get:Rule val ui = createComposeRule()

    @Test fun menuShowsAllGatesAndErrorsWithExplicitCallbacks() {
        var state by mutableStateOf(AppSessionState())
        var next = 0; var previous = 0; var starts = 0; var retries = 0; var closes = 0
        ui.setContent {
            CityGameTheme { MenuScreen(state, { starts++ }, {}, { closes++ }, { previous++ }, { next++ },
                { retries++ }, { retries++ }) }
        }
        ui.onNodeWithText("Загрузка настроек…").assertExists()
        ui.onNodeWithText("Старт").assertIsNotEnabled()
        ui.onNodeWithText("Рекорды").assertIsEnabled()
        ui.onNodeWithContentDescription("Предыдущий язык").assertIsNotEnabled()
        ui.onNodeWithContentDescription("Следующий язык").assertIsNotEnabled()
        for (mode in Difficulty.entries) {
            ui.runOnIdle { state = AppSessionState(settings = SourceState.Ready(LastGameSettings(mode))) }
            val expected = when (mode) {
                Difficulty.Easy -> "Легкая"
                Difficulty.Medium -> "Средняя"
                Difficulty.Hard -> "Сложная"
                Difficulty.Expert -> "Эксперт"
            }
            ui.onNodeWithText(expected).assertExists()
            if (mode == Difficulty.Easy) ui.onNodeWithContentDescription("Предыдущая сложность").assertIsNotEnabled()
            else ui.onNodeWithContentDescription("Предыдущая сложность").performClick()
            if (mode == Difficulty.Expert) ui.onNodeWithContentDescription("Следующая сложность").assertIsNotEnabled()
            else ui.onNodeWithContentDescription("Следующая сложность").performClick()
            ui.onNodeWithText("Старт").performClick()
        }
        val selectorBounds = ui.onNodeWithContentDescription("Следующая сложность").fetchSemanticsNode().boundsInRoot
        val startBounds = ui.onNodeWithText("Старт").fetchSemanticsNode().boundsInRoot
        ui.runOnIdle {
            assertEquals(3, next); assertEquals(3, previous); assertEquals(4, starts)
            state = state.copy(settingsChange = SettingsChange.Saving(1, LastGameSettings(Difficulty.Hard)))
        }
        ui.onNodeWithText("Сохранение настроек…").assertDoesNotExist()
        ui.onNodeWithText("Старт").assertIsEnabled()
        assertEquals(selectorBounds, ui.onNodeWithContentDescription("Следующая сложность").fetchSemanticsNode().boundsInRoot)
        assertEquals(startBounds, ui.onNodeWithText("Старт").fetchSemanticsNode().boundsInRoot)
        ui.runOnIdle { state = state.copy(settingsChange = SettingsChange.Failed(1, LastGameSettings(Difficulty.Hard), IOException())) }
        assertEquals(selectorBounds, ui.onNodeWithContentDescription("Следующая сложность").fetchSemanticsNode().boundsInRoot)
        ui.onNodeWithText("Повторить сохранение настроек").assertDoesNotExist()
        ui.onNodeWithText("Не удалось сохранить", substring = true).assertDoesNotExist()
        ui.onNodeWithText("Старт").assertIsEnabled()
        assertEquals(startBounds, ui.onNodeWithText("Старт").fetchSemanticsNode().boundsInRoot)
        ui.onNodeWithText("Эксперт").assertExists()
        ui.runOnIdle { state = AppSessionState(settings = SourceState.Error(IOException())) }
        ui.onNodeWithText("Повторить чтение настроек").performClick()
        ui.runOnIdle { state = AppSessionState(operation = OperationPhase.Failed, operationId = 2) }
        ui.onNodeWithText("Повторить запуск").performClick()
        ui.runOnIdle { state = AppSessionState(operation = OperationPhase.Starting) }
        ui.onNodeWithText("Запуск игры…").assertExists()
        ui.onNodeWithText("Рекорды").assertIsNotEnabled()
        ui.onNodeWithContentDescription("Закрыть приложение").performClick()
        ui.runOnIdle { assertEquals(2, retries); assertEquals(1, closes) }
    }

    @Test fun boardRendersSourceOrderDuplicatesLongAndIndependentErrors() {
        var state by mutableStateOf(AppSessionState(route = SessionRoute.Scores))
        var back = 0; var close = 0; var retry = 0
        ui.setContent { CityGameTheme { HighScoresScreen(state, { back++ }, { close++ }, { retry++ }) } }
        ui.onNodeWithText("Загрузка рекордов…").assertExists()
        ui.runOnIdle { state = state.copy(highScores = SourceState.Error(IOException())) }
        ui.onNodeWithText("Повторить чтение рекордов").performClick()
        ui.onNodeWithContentDescription("В главное меню").performClick()
        ui.onNodeWithContentDescription("Закрыть приложение").performClick()
        ui.runOnIdle { assertEquals(1, retry); assertEquals(1, back); assertEquals(1, close)
            state = state.copy(highScores = SourceState.Ready(TopTenPolicy.starters)) }
        TopTenPolicy.starters.forEachIndexed { index, row ->
            ui.onNodeWithTag("scores-list").performScrollToIndex(index)
            ui.onNodeWithTag("score-$index").assert(hasText("${index + 1}.")).assert(hasText(row.playerName))
            ui.onNodeWithText(row.score.toString()).assertExists()
        }
        val rows = listOf(HighScore("SAME", 5), HighScore("SAME", 5), HighScore("LONG", Long.MAX_VALUE)) + TopTenPolicy.starters.take(7)
        ui.runOnIdle { state = state.copy(highScores = SourceState.Ready(rows)) }
        rows.forEachIndexed { index, row ->
            ui.onNodeWithTag("scores-list").performScrollToIndex(index)
            ui.onNodeWithTag("score-$index").assert(hasText("${index + 1}.")).assert(hasText(row.playerName))
            ui.onNodeWithTag("score-$index").assert(hasText(row.score.toString()))
        }
    }
}
