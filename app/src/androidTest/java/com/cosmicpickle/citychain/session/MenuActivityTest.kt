package com.cosmicpickle.citychain.session

import com.cosmicpickle.citychain.data.scores.configuredStarters
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.ui.localization.GameStrings
import com.cosmicpickle.citychain.MainActivity
import com.cosmicpickle.citychain.data.settings.*
import com.cosmicpickle.citychain.data.scores.*
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.ui.ScoresBackHandler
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
        val values = MutableStateFlow(LastGameSettings(language = GameLanguage.Russian))
        val writes = AtomicInteger()
        val history = java.util.concurrent.CopyOnWriteArrayList<Difficulty>()
        val subscriptions = AtomicInteger()
        val reads = AtomicInteger()
        var pause: CompletableDeferred<Unit>? = null
        var failure: Exception? = null
        override val settings = values.onStart { subscriptions.incrementAndGet() }
        override suspend fun read(): LastGameSettings { reads.incrementAndGet(); return values.value }
        override suspend fun setDifficulty(difficulty: Difficulty) {
            writes.incrementAndGet(); history.add(difficulty); pause?.await()
            failure?.let { throw it }; values.value = values.value.copy(difficulty = difficulty)
        }
        override suspend fun setLanguage(language: GameLanguage): Unit = error("Disabled language")
    }
    private class Scores : HighScoresRepository {
        override val personalTopTen = flowOf(emptyList<HighScore>())
        override val topTen = MutableStateFlow(configuredStarters)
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
    private fun rotateMenu(scenario: ActivityScenario<out MainActivity>, landscape: Boolean) {
        scenario.onActivity { it.requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        ui.waitUntil(10000) {
            var ready = false
            scenario.onActivity { ready = it.resources.configuration.orientation == if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT }
            ready
        }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        SystemClock.sleep(500); ui.waitForIdle()
    }
    private fun captureMenu(scenario: ActivityScenario<out MainActivity>, name: String) {
        val ins = InstrumentationRegistry.getInstrumentation()
        ui.waitForIdle(); SystemClock.sleep(500)
        val dir = File(ins.targetContext.getExternalFilesDir(null), "menu-landscape-integrated").apply { mkdirs() }
        val bitmap = ins.uiAutomation.takeScreenshot()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        scenario.onActivity { activity ->
            val metrics = activity.resources.displayMetrics
            val config = activity.resources.configuration
            File(dir, "$name.json").writeText(org.json.JSONObject()
                .put("api", Build.VERSION.SDK_INT).put("widthPx", bitmap.width).put("heightPx", bitmap.height)
                .put("densityDpi", metrics.densityDpi).put("screenWidthDp", config.screenWidthDp)
                .put("screenHeightDp", config.screenHeightDp).put("fontScale", config.fontScale)
                .put("orientation", config.orientation).put("host", activity.javaClass.simpleName)
                .put("state", name).toString(2))
        }
        fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText() }
        shell("mkdir -p /data/local/tmp/menu-landscape-integrated")
        for (extension in listOf("png", "json")) shell("cp ${dir.absolutePath}/$name.$extension /data/local/tmp/menu-landscape-integrated/$name.$extension")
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

    @Test fun personalPageSurvivesThemeAndRecreationButNewVisitsStartOnStatistics() {
        verifyPageRestoration(1, "Личные")
    }

    @Test fun overallPageSurvivesThemeAndRecreationButNewVisitsStartOnStatistics() {
        verifyPageRestoration(2, "Общие")
    }

    private fun verifyPageRestoration(index: Int, title: String) {
        withHost(Factory(Settings())) { scenario, model ->
            fun open() {
                ui.onNodeWithText("Достижения").performClick()
                waitState(model) { it.route == SessionRoute.Scores }
                ui.onNodeWithTag("scores-page-0").assertIsSelected()
                ui.onNodeWithTag("scores-title-0").assertTextEquals("Статистика").assertIsDisplayed()
            }
            open()
            ui.onNodeWithTag("scores-page-$index").performClick()
            ui.onNodeWithTag("theme-toggle").performClick()
            ui.onNodeWithText(title).assertIsDisplayed()
            rotateMenu(scenario, true)
            ui.onNodeWithTag("scores-page-$index").assertIsSelected()
            rotateMenu(scenario, false)
            scenario.recreate()
            ui.onNodeWithTag("scores-page-$index").assertIsSelected()
            Espresso.pressBack()
            waitState(model) { it.route == SessionRoute.Menu }
            open()
            ui.onNodeWithContentDescription("В главное меню").performClick()
            waitState(model) { it.route == SessionRoute.Menu }
            open()
        }
    }

    @Test fun pauseAndResumeWithKeyboardRestoresDraft() {
        val runtime = AndroidGameRuntimeFactory(InstrumentationRegistry.getInstrumentation().targetContext)
        withHost(Factory(runtime = runtime)) { scenario, model ->
            fun imeVisible(): Boolean {
                var visible = false
                scenario.onActivity {
                    visible = androidx.core.view.ViewCompat.getRootWindowInsets(it.window.decorView)
                        ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true
                }
                return visible
            }
            ui.onNodeWithTag("menu-start").performClick()
            waitState(model) { it.canEdit }
            ui.onNodeWithTag("city-input").performClick().performTextInput("Москва")
            waitState(model) { it.draft == "Москва" }
            ui.waitUntil(10000) { imeVisible() }
            ui.onNodeWithTag("pause-toggle").performClick()
            waitState(model) { it.paused && !it.canEdit }
            ui.waitUntil(10000) { !imeVisible() }
            ui.onNodeWithTag("city-input").assertDoesNotExist()
            ui.onNodeWithTag("pause-toggle").performClick()
            waitState(model) { it.canEdit && it.draft == "Москва" }
            ui.waitUntil(10000) { imeVisible() }
            ui.onNodeWithTag("city-input").assertIsFocused().assert(hasText("Москва"))
        }
    }

    @Test fun localizedNewGameStartsResumesAndReplacesSessions() {
        val runtime = AndroidGameRuntimeFactory(InstrumentationRegistry.getInstrumentation().targetContext)
        for ((language, label) in listOf(GameLanguage.English to "New game",
                GameLanguage.Russian to "Новая игра", GameLanguage.Ukrainian to "Нова гра")) {
            val settings = Settings().apply { values.value = LastGameSettings(language = language) }
            withHost(Factory(settings, runtime = runtime)) { _, model ->
                fun newGame() = ui.onNodeWithTag("menu-start").assert(hasText(label)).performClick()
                fun pauseAndLeave() {
                    ui.onNodeWithTag("pause-toggle").performClick()
                    waitState(model) { it.paused }
                    model.coordinator.requestExit()
                    waitState(model) { it.route == SessionRoute.Menu && it.canStart }
                }
                ui.onNodeWithTag("menu-continue").assertDoesNotExist()
                newGame()
                waitState(model) { it.canEdit }
                val original = model.state.value.session!!
                assertEquals(language, original.config.language)
                pauseAndLeave()
                fun assertSavedCity(session: GameSession) {
                    val subtitle = "${language.code.uppercase()} - ${session.history.moves.last().playedName}"
                    ui.onNodeWithTag("menu-continue").assert(hasText(subtitle))
                }
                assertSavedCity(original)
                newGame()
                ui.onNodeWithTag("replace-no").performClick()
                ui.onNodeWithTag("menu-continue").performClick()
                waitState(model) { it.canEdit }
                assertEquals(original.sessionId, model.state.value.session!!.sessionId)
                pauseAndLeave()
                newGame()
                ui.onNodeWithTag("replace-yes").assert(hasText(label)).performClick()
                waitState(model) { it.canEdit }
                val replacement = model.state.value.session!!
                assertNotEquals(original.sessionId, replacement.sessionId)
                pauseAndLeave()
                assertSavedCity(replacement)
            }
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
                ui.onNodeWithText("Достижения").performClick(); waitState(original) { it.route == SessionRoute.Scores }
                scenario.recreate(); assertSame(original, model(scenario))
                ui.onNodeWithText("Достижения").assertExists()
                ui.onNodeWithContentDescription("В главное меню").performClick(); waitState(original) { it.canStart }
                val oldToken = original.state.value.menuContext
                ui.onNodeWithText("Новая игра").performClick()
                original.coordinator.start(oldToken)
                waitState(original) { it.route == SessionRoute.Game }
                val session = original.state.value.session!!
                assertEquals(mode, session.config.difficulty); assertEquals(GameLanguage.Russian, session.config.language)
                assertEquals(1, session.history.moves.size)
                ui.onNodeWithText("Москва").assertExists()
                scenario.recreate(); assertSame(original, model(scenario))
                assertSame(session, original.state.value.session); assertEquals(1, runtime.opens.get())
                assertEquals(mode.ordinal, settings.writes.get())
                ui.onNodeWithText("Новая игра").assertDoesNotExist()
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
                ui.onNodeWithText("Новая игра").assertIsEnabled(); assertEquals(1, settings.writes.get())
                ui.onNodeWithText("Новая игра").performClick()
                assertTrue(runtime.entered!!.await(10, TimeUnit.SECONDS))
                scenario.recreate(); assertSame(original, model(scenario))
                ui.onNodeWithText("Запуск игры…").assertExists()
                ui.onNodeWithText("Новая игра").assertIsNotEnabled()
                settings.pause!!.complete(Unit)
                runtime.release!!.countDown(); waitState(original) { it.route == SessionRoute.Game }
                assertEquals(1, runtime.opens.get()); assertEquals(1, original.state.value.session!!.history.moves.size)
                assertEquals(Difficulty.Medium, original.state.value.session!!.config.difficulty)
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
            ui.onNodeWithText("Новая игра").performClick(); waitState(model) { it.operation == OperationPhase.Failed }
            assertNull(model.state.value.session); assertEquals(SessionRoute.Menu, model.state.value.route)
            ui.onNodeWithText("Не удалось запустить игру").assertExists()
            ui.onNodeWithText("Повторить запуск").performClick(); waitState(model) { it.route == SessionRoute.Game }
            assertEquals(2, attempts.get()); assertEquals(1, tiny.opens.get())
        }
    }

    @Test fun menuBackUsesSystemNavigation() {
        withHost(Factory()) { scenario, _ ->
            Espresso.pressBackUnconditionally()
            ui.waitUntil(10000) { scenario.state != androidx.lifecycle.Lifecycle.State.RESUMED }
        }
    }

    @Test fun keyboardConsumesFirstBackBeforeScoresNavigation() {
        withHost(Factory()) { scenario, model ->
            ui.onNodeWithText("Достижения").performClick(); waitState(model) { it.route == SessionRoute.Scores }
            val ime = AtomicBoolean()
            scenario.onActivity { activity ->
                activity.setContent {
                    val state by model.state.collectAsState()
                    val requester = remember { FocusRequester() }
                    val keyboard = LocalSoftwareKeyboardController.current
                    val visible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                    SideEffect { ime.set(visible) }
                    ScoresBackHandler(state) { model.coordinator.backToMenu(state.menuContext) }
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
                runBlocking { firstSettings.setLanguage(GameLanguage.Russian) }
                val scores = RoomHighScoresRepository(firstDb, configuredStarters)
                val gate = CompletableDeferred<Unit>()
                val writes = java.util.concurrent.CopyOnWriteArrayList<Difficulty>()
                val paused = object : LastGameSettingsRepository by firstSettings {
                    override suspend fun setDifficulty(difficulty: Difficulty) {
                        writes.add(difficulty); gate.await(); firstSettings.setDifficulty(difficulty)
                    }
                }
                withHost(Factory(paused, scores)) { scenario, model ->
                    assertEquals(Difficulty.Easy, model.state.value.displayedSettings!!.difficulty)
                    repeat(2) { ui.onNodeWithContentDescription("Следующая сложность").performClick() }
                    waitState(model) { it.displayedSettings?.difficulty == Difficulty.Hard }
                    assertEquals(listOf(Difficulty.Medium), writes)
                    scenario.recreate(); assertSame(model, model(scenario))
                    ui.onNodeWithText("Сложная").assertExists(); assertEquals(1, writes.size)
                    gate.complete(Unit)
                    waitState(model) { it.canStart && it.settingsChange == SettingsChange.Idle }
                    assertEquals(listOf(Difficulty.Medium, Difficulty.Hard), writes)
                    runBlocking { assertEquals(Difficulty.Hard, firstSettings.read().difficulty) }
                    ui.onNodeWithText("Достижения").performClick()
                    waitState(model) { it.route == SessionRoute.Scores && it.highScores is SourceState.Ready }
                    ui.onNodeWithTag("scores-page-2").performClick()
                    ui.onNodeWithTag("score-0").assert(hasText("1.")).assert(hasText("ACE")).assert(hasText("21000"))
                    runBlocking { assertEquals(SaveScoreResult.Saved, scores.save("REAL", 24000)) }
                    waitState(model) { (it.highScores as? SourceState.Ready)?.value?.firstOrNull()?.playerName == "REAL" }
                    ui.onNodeWithTag("score-0").assert(hasText("1.")).assert(hasText("REAL")).assert(hasText("24000"))
                    ui.onNodeWithTag("scores-page-1").performClick()
                    ui.onNodeWithTag("personal-score-0").assert(hasText("REAL")).assert(hasText("24000"))
                }
            } finally { runBlocking { firstJob.cancelAndJoin() }; firstDb.close() }

            val secondJob = SupervisorJob()
            val reopenedSettings = SettingsStorage.create(settingsFile, CoroutineScope(secondJob + Dispatchers.IO))
            val secondDb = HighScoresStorage.openDatabase(context, scoresFile)
            try {
                withHost(Factory(reopenedSettings, RoomHighScoresRepository(secondDb, configuredStarters))) { _, model ->
                    assertNull(model.state.value.session); assertEquals("", model.state.value.draft)
                    assertEquals(Difficulty.Hard, model.state.value.displayedSettings!!.difficulty)
                    ui.onNodeWithText("Достижения").performClick()
                    waitState(model) { it.highScores is SourceState.Ready && it.route == SessionRoute.Scores }
                    ui.onNodeWithTag("scores-page-2").performClick()
                    ui.onNodeWithTag("score-0").assert(hasText("1.")).assert(hasText("REAL")).assert(hasText("24000"))
                    ui.onNodeWithTag("scores-page-1").performClick()
                    ui.onNodeWithTag("personal-score-0").assert(hasText("REAL")).assert(hasText("24000"))
                }
            } finally { runBlocking { secondJob.cancelAndJoin() }; secondDb.close() }
        } finally {
            check(directory.canonicalPath.startsWith(context.cacheDir.canonicalPath + File.separator))
            directory.deleteRecursively()
        }
    }

    @Test fun rapidSelectionKeepsControlsStableThroughSilentFailureAndReturn() {
        val settings = Settings().apply { pause = CompletableDeferred(); failure = IOException("write fixture") }
        val runtime = TinyRuntimeFactory()
        try {
            withHost(Factory(settings, runtime = runtime)) { scenario, model ->
                val bounds = ui.onNodeWithContentDescription("Следующая сложность").fetchSemanticsNode().boundsInRoot
                val startBounds = ui.onNodeWithText("Новая игра").fetchSemanticsNode().boundsInRoot
                repeat(2) { ui.onNodeWithContentDescription("Следующая сложность").performClick() }
                waitState(model) { it.displayedSettings?.difficulty == Difficulty.Hard }
                ui.onNodeWithText("Сложная").assertExists()
                ui.onNodeWithText("Сохранение настроек…").assertDoesNotExist()
                assertEquals(bounds, ui.onNodeWithContentDescription("Следующая сложность").fetchSemanticsNode().boundsInRoot)
                assertEquals(startBounds, ui.onNodeWithText("Новая игра").fetchSemanticsNode().boundsInRoot)
                ui.onNodeWithText("Новая игра").assertIsEnabled()
                scenario.recreate(); assertSame(model, model(scenario)); assertEquals(1, settings.writes.get())
                settings.pause!!.complete(Unit); waitState(model) { it.settingsChange is SettingsChange.Failed }
                ui.onNodeWithText("Сложная").assertExists(); ui.onNodeWithText("Новая игра").assertIsEnabled()
                ui.onNodeWithContentDescription("Предыдущая сложность").assertIsEnabled()
                ui.onNodeWithText("Отменить изменение").assertDoesNotExist()
                ui.onNodeWithText("Не удалось сохранить", substring = true).assertDoesNotExist()
                ui.onNodeWithText("Повторить сохранение настроек").assertDoesNotExist()
                assertEquals(listOf(Difficulty.Medium, Difficulty.Hard), settings.history)
                ui.onNodeWithText("Новая игра").performClick(); waitState(model) { it.route == SessionRoute.Game }
                assertEquals(Difficulty.Hard, model.state.value.session!!.config.difficulty)
                ui.onNodeWithContentDescription("В главное меню").performClick()
                waitState(model) { it.completion?.canDecide == true }
                ui.onNodeWithText("Выйти без сохранения").performClick()
                waitState(model) { it.route == SessionRoute.Menu && it.canStart }
                assertSame(model, model(scenario))
                ui.onNodeWithText("Сложная").assertExists()
                ui.onNodeWithText("Не удалось сохранить", substring = true).assertDoesNotExist()
                ui.onNodeWithText("Повторить сохранение настроек").assertDoesNotExist()
                assertEquals(1, settings.subscriptions.get()); assertEquals(0, settings.reads.get())
                assertEquals(2, settings.writes.get()); assertEquals(Difficulty.Easy, settings.values.value.difficulty)
                settings.failure = null
                ui.onNodeWithContentDescription("Предыдущая сложность").performClick()
                waitState(model) { it.settingsChange == SettingsChange.Idle && it.displayedSettings?.difficulty == Difficulty.Medium }
                assertEquals(listOf(Difficulty.Medium, Difficulty.Hard, Difficulty.Medium), settings.history)
                assertEquals(Difficulty.Medium, settings.values.value.difficulty)
            }
        } finally { settings.pause!!.complete(Unit) }
    }

    @Test fun rotateDuringPendingWriteKeepsSelectionAndStartsCurrentDifficulty() {
        val settings = Settings().apply { pause = CompletableDeferred() }
        val runtime = TinyRuntimeFactory()
        try {
            withHost(Factory(settings, runtime = runtime)) { scenario, original ->
                rotateMenu(scenario, false)
                repeat(2) { ui.onNodeWithContentDescription("Следующая сложность").performClick() }
                waitState(original) { it.displayedSettings?.difficulty == Difficulty.Hard && settings.writes.get() == 1 }
                val token = original.state.value.menuContext
                rotateMenu(scenario, true)
                assertSame(original, model(scenario)); assertEquals(token, original.state.value.menuContext)
                val left = ui.onNodeWithTag("menu-difficulty").fetchSemanticsNode().boundsInRoot
                val right = ui.onNodeWithTag("menu-language").fetchSemanticsNode().boundsInRoot
                assertEquals(left.top, right.top, 1f); assertEquals(left.width, right.width, 1f)
                ui.onNodeWithText("Сложная").assertExists(); ui.onNodeWithText("Новая игра").assertIsEnabled()
                rotateMenu(scenario, false)
                assertSame(original, model(scenario)); assertEquals(token, original.state.value.menuContext)
                assertTrue(ui.onNodeWithTag("menu-difficulty").fetchSemanticsNode().boundsInRoot.bottom <
                    ui.onNodeWithTag("menu-language").fetchSemanticsNode().boundsInRoot.top)
                assertEquals(listOf(Difficulty.Medium), settings.history)
                ui.onNodeWithText("Новая игра").performClick(); waitState(original) { it.route == SessionRoute.Game }
                assertEquals(Difficulty.Hard, original.state.value.session!!.config.difficulty)
                assertEquals(1, runtime.opens.get())
                settings.pause!!.complete(Unit)
                waitState(original) { settings.history.size == 2 && settings.values.value.difficulty == Difficulty.Hard }
                assertEquals(listOf(Difficulty.Medium, Difficulty.Hard), settings.history)
            }
        } finally { settings.pause!!.complete(Unit) }
    }

    @Test fun englishTitleIsFullyVisibleInMenuAndGame() {
        fun assertTitle() {
            val layouts = mutableListOf<TextLayoutResult>()
            ui.onNodeWithTag("app-bar-title").assertIsDisplayed().assertTextEquals("City Chain")
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertEquals(1, layout.lineCount)
            assertFalse("Title was shortened", layout.isLineEllipsized(0))
            assertEquals("City Chain".length, layout.getLineEnd(0, visibleEnd = true))
            // Text positions are fractional, but Compose rounds the node size to pixels.
            assertTrue(layout.getLineLeft(0) >= -1f)
            assertTrue(layout.getLineRight(0) <= layout.size.width + 1f)
            assertTrue(layout.getLineBottom(0) <= layout.size.height + 1f)
        }

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val settings = Settings().apply { values.value = LastGameSettings(language = GameLanguage.English) }
        withHost(Factory(settings, runtime = AndroidGameRuntimeFactory(context))) { _, model ->
            assertTitle()
            ui.onNodeWithTag("menu-start").performScrollTo().performClick()
            waitState(model) { it.route == SessionRoute.Game && it.session?.history?.moves?.isNotEmpty() == true }
            assertTitle()
        }
    }

    @Test fun productionMainActivityStartsRealAssetWithoutChangingUserSettings() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val model = model(scenario); waitState(model) { it.canStart }
            val selection = model.state.value.displayedSettings!!
            rotateMenu(scenario, false); captureMenu(scenario, "native-portrait")
            rotateMenu(scenario, true); captureMenu(scenario, "native-landscape")
            assertSame(model, model(scenario)); assertEquals(selection, model.state.value.displayedSettings)
            val left = ui.onNodeWithTag("menu-difficulty").fetchSemanticsNode().boundsInRoot
            val right = ui.onNodeWithTag("menu-language").fetchSemanticsNode().boundsInRoot
            assertEquals(left.top, right.top, 1f); assertEquals(left.width, right.width, 1f)
            rotateMenu(scenario, false)
            val strings = GameStrings(InstrumentationRegistry.getInstrumentation().targetContext, selection.language)
            ui.onNodeWithText(strings.text(R.string.new_game)).performClick(); waitState(model) { it.route == SessionRoute.Game }
            val snapshot = model.state.value.session!!
            assertEquals(selection.difficulty, snapshot.config.difficulty)
            assertEquals(selection.language, snapshot.config.language)
            assertEquals(1, snapshot.history.moves.size)
            assertEquals(Player.App, snapshot.history.moves.single().player)
            ui.onNodeWithText(snapshot.history.moves.single().playedName).assertExists()
            scenario.recreate(); assertSame(model, model(scenario)); assertSame(snapshot, model.state.value.session)
        }
    }
}
