package com.example.citygame.session

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.example.citygame.MainActivity
import com.example.citygame.data.settings.*
import com.example.citygame.data.scores.*
import com.example.citygame.domain.model.*
import com.example.citygame.ui.ScoresBackHandler
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicBoolean

class MenuActivityTest {
    @get:Rule val ui = createEmptyComposeRule()

    private class Settings : LastGameSettingsRepository {
        val values = MutableStateFlow(LastGameSettings())
        val writes = AtomicInteger()
        var pause: CompletableDeferred<Unit>? = null
        override val settings = values
        override suspend fun read() = values.value
        override suspend fun setDifficulty(difficulty: Difficulty) {
            writes.incrementAndGet(); pause?.await(); values.value = values.value.copy(difficulty = difficulty)
        }
        override suspend fun setLanguage(language: GameLanguage): Unit = error("Disabled language")
    }
    private class Scores : HighScoresRepository {
        override val topTen = MutableStateFlow(TopTenPolicy.starters)
        override suspend fun readTopTen() = topTen.value
        override suspend fun qualifies(score: Long): Boolean = error("No eligibility")
        override suspend fun save(playerName: String, score: Long): SaveScoreResult = error("No save")
    }
    private class Factory(
        val settings: LastGameSettingsRepository = Settings(),
        val scores: HighScoresRepository = Scores(),
        val runtime: GameRuntimeFactory = TinyRuntimeFactory(),
    ) : ViewModelProvider.Factory {
        val workers = mutableListOf<TrackedWorker>()
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val worker = TrackedWorker().also { workers.add(it) }
            @Suppress("UNCHECKED_CAST")
            return GameViewModel { GameCoordinator(it, settings, scores, runtime, worker) } as T
        }
    }
    private fun waitState(model: GameViewModel, predicate: (AppSessionState) -> Boolean) {
        ui.waitUntil(20000) { predicate(model.state.value) }
        ui.waitForIdle()
    }
    private fun model(scenario: ActivityScenario<out MainActivity>): GameViewModel {
        lateinit var result: GameViewModel
        scenario.onActivity { result = it.model }
        return result
    }
    private fun withHost(factory: Factory, action: (ActivityScenario<MenuTestHost>, GameViewModel) -> Unit) {
        MenuTestHost.factory = factory
        try {
            ActivityScenario.launch(MenuTestHost::class.java).use { scenario ->
                val model = model(scenario); waitState(model) { it.canStart }
                action(scenario, model)
            }
        } finally {
            MenuTestHost.factory = null
            factory.workers.forEach { it.awaitClosed() }
        }
    }

    @Test fun allModesUseConfirmedSelectionAndRetainOwnerAcrossMenuScoresAndGame() {
        for (mode in Difficulty.entries) {
            val settings = Settings(); val runtime = TinyRuntimeFactory(); val factory = Factory(settings, runtime = runtime)
            withHost(factory) { scenario, original ->
                scenario.recreate(); assertSame(original, model(scenario))
                repeat(mode.ordinal) { index ->
                    ui.onNodeWithContentDescription("Следующая сложность").performClick()
                    waitState(original) { it.canStart && it.displayedSettings?.difficulty?.ordinal == index + 1 }
                }
                ui.onNodeWithText("Scores").performClick(); waitState(original) { it.route == SessionRoute.Scores }
                scenario.recreate(); assertSame(original, model(scenario))
                ui.onNodeWithText("TOP 10").assertExists()
                ui.onNodeWithContentDescription("В главное меню").performClick(); waitState(original) { it.canStart }
                val oldToken = original.state.value.actionToken
                ui.onNodeWithText("Start").performClick()
                original.coordinator.start(oldToken)
                waitState(original) { it.route == SessionRoute.Game }
                val session = original.state.value.session!!
                assertEquals(mode, session.config.difficulty); assertEquals(GameLanguage.Russian, session.config.language)
                assertEquals(1, session.history.moves.size)
                ui.onNodeWithText("Компьютер: Москва").assertExists()
                scenario.recreate(); assertSame(original, model(scenario))
                assertSame(session, original.state.value.session); assertEquals(1, runtime.opens.get())
                assertEquals(mode.ordinal, settings.writes.get())
                ui.onNodeWithText("Start").assertDoesNotExist()
            }
            withHost(factory) { _, fresh ->
                assertNull(fresh.state.value.session); assertEquals(mode, fresh.state.value.displayedSettings!!.difficulty)
                assertEquals(1, runtime.opens.get())
            }
        }
    }

    @Test fun recreateDuringWriteAndStartKeepsExactlyOneOperation() {
        val settings = Settings().apply { pause = CompletableDeferred() }
        val runtime = TinyRuntimeFactory().apply { entered = CountDownLatch(1); release = CountDownLatch(1) }
        val factory = Factory(settings, runtime = runtime)
        try {
            withHost(factory) { scenario, original ->
                ui.onNodeWithContentDescription("Следующая сложность").performClick()
                waitState(original) { it.settingsChange is SettingsChange.Saving }
                scenario.recreate(); assertSame(original, model(scenario))
                ui.onNodeWithText("Start").assertIsNotEnabled(); assertEquals(1, settings.writes.get())
                settings.pause!!.complete(Unit); waitState(original) { it.canStart }
                ui.onNodeWithText("Start").performClick()
                assertTrue(runtime.entered!!.await(10, TimeUnit.SECONDS))
                scenario.recreate(); assertSame(original, model(scenario))
                ui.onNodeWithText("Запуск игры…").assertExists()
                ui.onNodeWithText("Start").assertIsNotEnabled()
                runtime.release!!.countDown(); waitState(original) { it.route == SessionRoute.Game }
                assertEquals(1, runtime.opens.get()); assertEquals(1, original.state.value.session!!.history.moves.size)
            }
        } finally { settings.pause!!.complete(Unit); runtime.release!!.countDown() }
    }

    @Test fun failedStartStaysMenuAndExplicitRetryOpensOneGame() {
        val tiny = TinyRuntimeFactory(); val attempts = AtomicInteger()
        val runtime = GameRuntimeFactory { settings, signal ->
            if (attempts.incrementAndGet() == 1) throw IOException("open fixture")
            tiny.open(settings, signal)
        }
        withHost(Factory(runtime = runtime)) { _, model ->
            ui.onNodeWithText("Start").performClick(); waitState(model) { it.operation == OperationPhase.Failed }
            assertNull(model.state.value.session); assertEquals(SessionRoute.Menu, model.state.value.route)
            ui.onNodeWithText("Не удалось запустить игру").assertExists()
            ui.onNodeWithText("Повторить запуск").performClick(); waitState(model) { it.route == SessionRoute.Game }
            assertEquals(2, attempts.get()); assertEquals(1, tiny.opens.get())
        }
    }

    @Test fun backAndBothCrossesCloseWithoutDialogsOrScoreWrites() {
        for (scores in listOf(false, true)) {
            withHost(Factory()) { scenario, model ->
                if (scores) {
                    ui.onNodeWithText("Scores").performClick(); waitState(model) { it.route == SessionRoute.Scores }
                    Espresso.pressBack(); waitState(model) { it.route == SessionRoute.Menu }
                    ui.onNodeWithText("Scores").performClick(); waitState(model) { it.route == SessionRoute.Scores }
                }
                ui.onNodeWithContentDescription("Закрыть приложение").performClick()
                ui.waitUntil(10000) { scenario.state == androidx.lifecycle.Lifecycle.State.DESTROYED }
                assertNull(model.state.value.session); assertNull(model.state.value.exitRequest)
            }
        }
        withHost(Factory()) { scenario, _ ->
            Espresso.pressBackUnconditionally()
            ui.waitUntil(10000) { scenario.state != androidx.lifecycle.Lifecycle.State.RESUMED }
        }
    }

    @Test fun closeDuringStartDoesNotWaitForBlockedWorker() {
        val runtime = TinyRuntimeFactory().apply { entered = CountDownLatch(1); release = CountDownLatch(1) }
        try {
            withHost(Factory(runtime = runtime)) { scenario, model ->
                ui.onNodeWithText("Start").performClick(); assertTrue(runtime.entered!!.await(10, TimeUnit.SECONDS))
                ui.onNodeWithContentDescription("Закрыть приложение").performClick()
                ui.waitUntil(10000) { scenario.state == androidx.lifecycle.Lifecycle.State.DESTROYED }
                assertEquals(0, runtime.closes.get()); assertNull(model.state.value.session)
                runtime.release!!.countDown()
            }
        } finally { runtime.release!!.countDown() }
        assertEquals(1, runtime.closes.get())
    }

    @Test fun keyboardConsumesFirstBackBeforeScoresNavigation() {
        withHost(Factory()) { scenario, model ->
            ui.onNodeWithText("Scores").performClick(); waitState(model) { it.route == SessionRoute.Scores }
            val ime = AtomicBoolean()
            scenario.onActivity { activity ->
                activity.setContent {
                    val state by model.state.collectAsState()
                    val requester = remember { FocusRequester() }
                    val keyboard = LocalSoftwareKeyboardController.current
                    val visible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                    SideEffect { ime.set(visible) }
                    ScoresBackHandler(state) { model.coordinator.backToMenu(state.actionToken) }
                    Column { BasicTextField("", {}, Modifier.focusRequester(requester).testTag("fixture-input")) }
                    LaunchedEffect(Unit) { requester.requestFocus(); keyboard?.show() }
                }
            }
            ui.onNodeWithTag("fixture-input").performClick()
            ui.waitUntil(10000) { ime.get() }
            Espresso.pressBack(); ui.waitUntil(10000) { !ime.get() }
            assertEquals(SessionRoute.Scores, model.state.value.route)
            Espresso.pressBack(); waitState(model) { it.route == SessionRoute.Menu }
        }
    }

    @Test fun realStoresPersistAcrossFreshOwnerAndBoardUpdatesWithoutUiWrites() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "stage11-${UUID.randomUUID()}").apply { check(mkdirs()) }
        val settingsFile = File(directory, "last_game_settings.preferences_pb")
        val scoresFile = File(directory, "scores.sqlite")
        try {
            val firstJob = SupervisorJob()
            val firstSettings = SettingsStorage.create(settingsFile, CoroutineScope(firstJob + Dispatchers.IO))
            val firstDb = HighScoresStorage.openDatabase(context, scoresFile)
            try {
                val scores = RoomHighScoresRepository(firstDb)
                withHost(Factory(firstSettings, scores)) { _, model ->
                    assertEquals(Difficulty.Easy, model.state.value.displayedSettings!!.difficulty)
                    ui.onNodeWithContentDescription("Следующая сложность").performClick()
                    waitState(model) { it.canStart && it.displayedSettings?.difficulty == Difficulty.Medium }
                    ui.onNodeWithText("Scores").performClick()
                    waitState(model) { it.route == SessionRoute.Scores && it.highScores is SourceState.Ready }
                    ui.onNodeWithText("1. ACE").assertExists()
                    runBlocking { assertEquals(SaveScoreResult.Saved, scores.save("REAL", 4000)) }
                    waitState(model) { (it.highScores as? SourceState.Ready)?.value?.firstOrNull()?.playerName == "REAL" }
                    ui.onNodeWithText("1. REAL").assertExists()
                }
            } finally { runBlocking { firstJob.cancelAndJoin() }; firstDb.close() }

            val secondJob = SupervisorJob()
            val reopenedSettings = SettingsStorage.create(settingsFile, CoroutineScope(secondJob + Dispatchers.IO))
            val secondDb = HighScoresStorage.openDatabase(context, scoresFile)
            try {
                withHost(Factory(reopenedSettings, RoomHighScoresRepository(secondDb))) { _, model ->
                    assertNull(model.state.value.session); assertEquals("", model.state.value.draft)
                    assertEquals(Difficulty.Medium, model.state.value.displayedSettings!!.difficulty)
                    ui.onNodeWithText("Scores").performClick()
                    waitState(model) { it.highScores is SourceState.Ready && it.route == SessionRoute.Scores }
                    ui.onNodeWithText("1. REAL").assertExists()
                }
            } finally { runBlocking { secondJob.cancelAndJoin() }; secondDb.close() }
        } finally {
            check(directory.canonicalPath.startsWith(context.cacheDir.canonicalPath + File.separator))
            directory.deleteRecursively()
        }
    }

    @Test fun productionMainActivityStartsRealAssetWithoutChangingUserSettings() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val model = model(scenario); waitState(model) { it.canStart }
            val selection = model.state.value.displayedSettings!!
            ui.onNodeWithText("Start").performClick(); waitState(model) { it.route == SessionRoute.Game }
            val snapshot = model.state.value.session!!
            assertEquals(selection.difficulty, snapshot.config.difficulty)
            assertEquals(selection.language, snapshot.config.language)
            assertEquals(1, snapshot.history.moves.size)
            assertEquals(Player.App, snapshot.history.moves.single().player)
            ui.onNodeWithText("Компьютер: ${snapshot.history.moves.single().playedName}").assertExists()
            scenario.recreate(); assertSame(model, model(scenario)); assertSame(snapshot, model.state.value.session)
        }
    }
}
