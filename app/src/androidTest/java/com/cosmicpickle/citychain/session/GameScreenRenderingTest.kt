package com.cosmicpickle.citychain.session

import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.cosmicpickle.citychain.domain.engine.EngineRejection
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.validation.RejectionReason
import com.cosmicpickle.citychain.ui.GameScreen
import com.cosmicpickle.citychain.ui.theme.CityGameTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class GameScreenRenderingTest {
    @get:Rule val ui = createComposeRule()

    @Test fun restoredGameKeepsVisibleWaitingAcrossOperationStages() {
        val language = GameLanguage.Russian
        val start = Move(Player.App, City("s", mapOf(language to CityNames("Москва"))), language, 'а', LetterRange(5, 6))
        val session = GameSession.newGame("waiting", SessionConfig(language, Difficulty.Easy, "r", "c"))
            .withAcceptedHistory(listOf(start))
        var state by mutableStateOf(AppSessionState(route = SessionRoute.Game, session = session,
            operation = OperationPhase.Executing, operationId = 1))
        val restore = StateRestorationTester(ui)
        restore.setContent { CityGameTheme { GameScreen(state, {}, {}, {}, {}) } }
        val waitText = "Подождите…"
        val message = ui.onNodeWithTag("game-message")
        ui.waitUntil(5000) { ui.onAllNodesWithText(waitText).fetchSemanticsNodes().isNotEmpty() }
        ui.runOnIdle { state = state.copy(operationId = 2, game = GamePresentation(step = GameStep.Ranking)) }
        message.assertTextEquals(waitText)
        restore.emulateSavedInstanceStateRestore()
        message.assertTextEquals(waitText)
        ui.runOnIdle {
            state = state.copy(operation = OperationPhase.Idle, operationId = null, game = GamePresentation(
                message = GameMessages { 0 }.rejected(EngineRejection.InvalidMove(RejectionReason.NoMatch)), messageId = 2,
            ))
        }
        message.assertTextEquals("Не удалось найти такой город")
        message.assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, androidx.compose.ui.semantics.LiveRegionMode.Polite))
    }

    @Test fun historyUsesPlayedAliasOriginalRangeLongScoreAndOnlyAcceptedRows() {
        fun city(id: String, name: String, aliases: List<String> = emptyList()) = City(id, mapOf(GameLanguage.Russian to CityNames(name, aliases)))
        val start = Move(Player.App, city("s", "Москва"), GameLanguage.Russian, 'а', LetterRange(5, 6))
        val human = Move(Player.Human, city("a", "Астрахань", listOf("Астрахан")), GameLanguage.Russian,
            'н', LetterRange(7, 8), Long.MAX_VALUE - 10, "Астрахан")
        val app = Move(Player.App, city("n", "Нью-Йорк"), GameLanguage.Russian, 'к', LetterRange(7, 8))
        val session = GameSession.newGame("render", SessionConfig(GameLanguage.Russian, Difficulty.Hard, "r", "c"))
            .withAcceptedHistory(listOf(start, human, app))
        var state by mutableStateOf(AppSessionState(route = SessionRoute.Game, session = session))
        ui.setContent { CityGameTheme { GameScreen(state, {}, {}, {}, {}) } }
        ui.onNodeWithTag("game-score").assertContentDescriptionContains(com.cosmicpickle.citychain.ui.game.groupedScore((Long.MAX_VALUE - 10)), substring = true)
        ui.onNodeWithTag("game-history").performScrollToIndex(1)
        val text = ui.onNodeWithTag("move-name-1", useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.Text].single()
        assertEquals("Астрахан", text.text); assertEquals(7, text.spanStyles.single().start); assertEquals(8, text.spanStyles.single().end)
        ui.onNodeWithTag("move-3").assertDoesNotExist()
        ui.onNodeWithTag("game-history").performScrollToIndex(0)
        ui.onNodeWithTag("move-0").assertIsDisplayed()
        ui.onNodeWithText("Компьютер:").assertDoesNotExist()
        ui.onNodeWithText("Вы:").assertDoesNotExist()
        ui.runOnIdle { state = state.copy(game = GamePresentation(message = GameMessages { 0 }.rejected(EngineRejection.InvalidMove(RejectionReason.NoMatch)))) }
        ui.onNodeWithText("Не удалось найти такой город").assertExists()
        ui.onNodeWithTag("game-score").assertContentDescriptionContains(com.cosmicpickle.citychain.ui.game.groupedScore((Long.MAX_VALUE - 10)), substring = true)
        ui.runOnIdle { state = state.copy(session = session.withAcceptedHistory(session.history.moves, GameResult.AppWon())) }
        ui.onNodeWithText("Игра завершена").assertExists()
        ui.onNodeWithTag("city-input").assertIsNotEnabled()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetText) {
                it(androidx.compose.ui.text.AnnotatedString("Запрещённая правка"))
            }
        assertEquals("", ui.onNodeWithTag("city-input").fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        ui.onNodeWithContentDescription("Подтвердить город").assertIsNotEnabled()
    }

    @Test fun compactHistoryWindowScrollsThroughAllAcceptedMoves() {
        fun move(id: String, player: Player, name: String) = Move(player, City(id, mapOf(GameLanguage.Russian to CityNames(name))),
            GameLanguage.Russian, 'а', LetterRange(name.lastIndex, name.length), if (player == Player.Human) 10 else 0)
        val moves = listOf(move("a", Player.App, "Москва"), move("b", Player.Human, "Анапа"),
            move("c", Player.App, "Астана"), move("d", Player.Human, "Александра"))
        val initial = GameSession.newGame("window", SessionConfig(GameLanguage.Russian, Difficulty.Easy, "r", "c"))
        var state by mutableStateOf(AppSessionState(route = SessionRoute.Game, session = initial))
        ui.setContent { CityGameTheme { GameScreen(state, {}, {}, {}, {}) } }
        for (size in 0..moves.size) {
            ui.runOnIdle { state = state.copy(session = initial.withAcceptedHistory(moves.take(size))) }
            if (size == 0) ui.onNodeWithTag("move-0").assertDoesNotExist()
            for (index in 0 until size) {
                ui.onNodeWithTag("game-history").performScrollToIndex(index)
                ui.onNodeWithTag("move-$index").assertIsDisplayed()
            }
            if (size >= 2) {
                val viewport = ui.onNodeWithTag("game-history").fetchSemanticsNode().boundsInRoot.height
                val row = ui.onNodeWithTag("move-${size - 1}").fetchSemanticsNode().boundsInRoot.height
                // Two natural city/caption pairs; rounding may differ by one px per row.
                assertEquals(row * 2, viewport, 2f)
            }
        }
        assertEquals(4, state.session!!.history.moves.size)
        assertEquals(4, state.session!!.usedCityIds.size); assertEquals(20L, state.session!!.humanScore)
    }

    @Test fun onlyAcceptedAppendsScrollAndManualPositionSurvivesRestoration() {
        fun move(index: Int) = Move(if (index % 2 == 0) Player.App else Player.Human,
            City("$index", mapOf(GameLanguage.Russian to CityNames("Анапа"))), GameLanguage.Russian, 'а', LetterRange(4, 5))
        val initial = GameSession.newGame("scroll", SessionConfig(GameLanguage.Russian, Difficulty.Easy, "r", "c"))
        val moves = (0..8).map(::move)
        var state by mutableStateOf(AppSessionState(route = SessionRoute.Game, session = initial.withAcceptedHistory(moves.take(3))))
        val restoration = StateRestorationTester(ui)
        restoration.setContent { CityGameTheme { GameScreen(state, {}, {}, {}, {}) } }
        ui.onNodeWithTag("move-2").assertIsDisplayed()
        ui.onNodeWithTag("game-history").performScrollToIndex(0)
        ui.runOnIdle { state = state.copy(draft = "Анапо", game = GamePresentation(message = GameMessages { 0 }.accepted())) }
        ui.onNodeWithTag("move-0").assertIsDisplayed()
        restoration.emulateSavedInstanceStateRestore()
        ui.onNodeWithTag("move-0").assertIsDisplayed()
        ui.onNodeWithTag("game-action-Skip").assertIsNotEnabled()
        // Human and then AI each return a user who browsed old moves to the end.
        for (size in listOf(4, 5, 9)) {
            ui.onNodeWithTag("game-history").performScrollToIndex(0)
            ui.runOnIdle { state = state.copy(session = initial.withAcceptedHistory(moves.take(size))) }
            ui.onNodeWithTag("move-${size - 1}").assertIsDisplayed()
        }
        ui.runOnIdle { state = state.copy(session = GameSession.newGame("other", initial.config).withAcceptedHistory(moves.take(2))) }
        ui.onNodeWithTag("move-1").assertIsDisplayed()
        ui.onNodeWithTag("move-8").assertDoesNotExist()
    }

    @Test fun mixedLinesFitFiniteHistoryAtLargerFontWithoutChangingRange() {
        val name = "Петропавловск-Камчатский"
        val city = City("long", mapOf(GameLanguage.Russian to CityNames(name)))
        val move = Move(Player.App, city, GameLanguage.Russian, 'и', LetterRange(name.length - 2, name.length - 1))
        val session = GameSession.newGame("large", SessionConfig(GameLanguage.Russian, Difficulty.Easy, "r", "c"))
            .withAcceptedHistory(listOf(move, Move(Player.Human,
                City("short", mapOf(GameLanguage.Russian to CityNames("Рим"))),
                GameLanguage.Russian, 'м', LetterRange(2, 3))))
        ui.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.5f)) {
                CityGameTheme { GameScreen(AppSessionState(route = SessionRoute.Game, session = session), {}, {}, {}, {}) }
            }
        }
        val single = ui.onNodeWithTag("move-1").fetchSemanticsNode().boundsInRoot.height
        val viewport = ui.onNodeWithTag("game-history").fetchSemanticsNode().boundsInRoot.height
        assertEquals(single * 2, viewport, 2f)
        ui.onNodeWithTag("game-history").performScrollToIndex(0)
        ui.onNodeWithTag("move-0").assertIsDisplayed()
        val text = ui.onNodeWithTag("move-name-0", useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.Text].single()
        ui.onNodeWithTag("game-history").performScrollToIndex(1)
        ui.onNodeWithTag("move-1").assertIsDisplayed()
        assertEquals(name, text.text); assertEquals(move.letterRange.startInclusive, text.spanStyles.single().start)
    }
}
