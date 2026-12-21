package com.cosmicpickle.citychain.session

import com.cosmicpickle.citychain.domain.scoring.ScoreTargets

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.MotionEvent
import android.view.InputDevice
import android.view.ViewTreeObserver
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.*
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.data.scores.*
import com.cosmicpickle.citychain.data.settings.*
import com.cosmicpickle.citychain.domain.ai.RandomSource
import com.cosmicpickle.citychain.domain.catalog.*
import com.cosmicpickle.citychain.domain.engine.*
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.search.InMemoryPlayerCitiesLookup
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.UUID
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class CompletionActivityTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    internal class Settings(mode: Difficulty) : LastGameSettingsRepository {
        override val settings = MutableStateFlow(LastGameSettings(mode, GameLanguage.Russian))
        override suspend fun read() = settings.value
        override suspend fun setDifficulty(difficulty: Difficulty): Unit = error("Continuation must not write settings")
        override suspend fun setLanguage(language: GameLanguage): Unit = error("No language change")
    }
    internal class Scores : HighScoresRepository {
        override val personalTopTen = flowOf(emptyList<HighScore>())
        override val topTen = MutableStateFlow(emptyList<HighScore>())
        val calls = AtomicInteger()
        var gate: CompletableDeferred<Unit>? = null
        var failure: Exception? = null
        override suspend fun readTopTen() = topTen.value
        override suspend fun qualifies(score: Long): Boolean = error("No preview")
        override suspend fun save(playerName: String, score: Long): SaveScoreResult {
            calls.incrementAndGet(); gate?.await(); failure?.let { throw it }; topTen.value = listOf(HighScore(playerName, score)); return SaveScoreResult.Saved
        }
    }
    internal class Runtime(private val hintCost: Int = 0, private val emptyHints: Boolean = false,
        private val answerRanks: Map<String, Double> = emptyMap(),
        // Freeze active time unless a test explicitly advances it.
        val clock: () -> Long = { 0L }) : GameRuntimeFactory {
        val commands = CopyOnWriteArrayList<EngineCommand>()
        val closes = AtomicInteger()
        var before: (EngineCommand) -> Unit = {}
        var beforeClose: () -> Unit = {}
        var replyDelay: AiReplyDelay = RandomAiReplyDelay()
        override fun open(settings: LastGameSettings, cancellation: OperationCancellation): GameRuntime {
            fun candidate(id: String, name: String, difficulty: Int) = AICandidate(
                City(id, mapOf(GameLanguage.Russian to CityNames(name))), CityGameplayData(id, settings.language, difficulty, answerRanks[name] ?: 0.0))
            val replies = listOf("Ава", "Ага", "Ада") + if (answerRanks.isEmpty()) emptyList() else listOf("Ажа", "Аза")
            val entries = listOf(candidate("start", "Москва", 1)) +
                replies.mapIndexed { i, name -> candidate("app-$i", name, 3) } +
                listOf("Аба", "Ана", "Аса", "Ата").mapIndexed { i, name -> candidate("human-$i", name, 3) }
            val memory = InMemoryAICitiesStore(entries, "completion")
            var searchingHint = false
            val ai = object : AICitiesStore by memory {
                override fun visitCandidates(query: AICandidateQuery, consume: (AICandidate) -> Unit) {
                    if (searchingHint && emptyHints) return
                    memory.visitCandidates(query) {
                        if (if (query.requiredFirstLetter == null) it.cityId == "start" else it.cityId.startsWith("app-")) consume(it)
                    }
                }
            }
            val engine = GameEngine(ScoreTargets(100, 5000, 16500), InMemoryPlayerCitiesLookup(entries.map { City(it.cityId, mapOf(settings.language to CityNames(it.canonicalName))) }, "completion"), memory, ai, RandomSource { .99 }, "rules", com.cosmicpickle.citychain.domain.language.GameLanguageProfiles.russian.copy(rulesVersion = "rules"))
            return object : GameRuntime {
                override val config = SessionConfig(settings.language, settings.difficulty, "rules", "completion", hintCostPoints = hintCost)
                override fun execute(command: EngineCommand, cancellation: OperationCancellation): EngineResult {
                    commands.add(command); before(command); cancellation.throwIfCancelled()
                    searchingHint = command is EngineCommand.RequestCityHint
                    return engine.execute(command)
                }
                override fun readGameplay(cityIds: List<String>, cancellation: OperationCancellation) = cityIds.map { id -> memory.find(id)!! }
                override fun close() { beforeClose(); closes.incrementAndGet() }
            }
        }
    }
    private class Factory(val settings: LastGameSettingsRepository, val scores: HighScoresRepository, val runtime: Runtime) : ViewModelProvider.Factory {
        val workers = mutableListOf<TrackedWorker>()
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val worker = TrackedWorker().also { workers.add(it) }
            @Suppress("UNCHECKED_CAST")
            return GameViewModel { GameCoordinator(it, settings, scores, runtime, worker,
                nanoTime = runtime.clock, aiReplyDelay = runtime.replyDelay) } as T
        }
    }
    private fun waitState(model: GameViewModel, predicate: (AppSessionState) -> Boolean) {
        ui.waitUntil(20000) { predicate(model.state.value) }; ui.waitForIdle()
        if (model.state.value.completion != null) {
            ui.waitUntil(10000) { ui.onAllNodesWithTag("completion-dialog").fetchSemanticsNodes().size == 1 }
            ui.waitForIdle()
        }
    }
    private fun withGame(mode: Difficulty = Difficulty.Hard, scores: HighScoresRepository = Scores(),
        runtime: Runtime = Runtime(), settings: LastGameSettingsRepository = Settings(mode),
        action: (ActivityScenario<MenuTestHost>, GameViewModel, Factory) -> Unit) {
        val factory = Factory(settings, scores, runtime); MenuTestHost.factory = factory
        try {
            ActivityScenario.launch(MenuTestHost::class.java).use { scenario ->
                lateinit var model: GameViewModel
                scenario.onActivity { model = it.model; it.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
                waitState(model) { it.canStart }; ui.onNodeWithText("Новая игра").performClick()
                waitState(model) { it.canSubmit }; action(scenario, model, factory)
            }
        } finally { MenuTestHost.factory = null; factory.workers.forEach { it.awaitClosed() } }
    }
    private fun submit(model: GameViewModel, name: String) {
        // The previous operation can be idle before the AI hands input back to the player.
        ui.waitUntil(10000) {
            ui.onAllNodes(hasTestTag("city-input") and isEnabled()).fetchSemanticsNodes().size == 1
        }
        ui.onNodeWithTag("city-input").performTextReplacement(name)
        waitState(model) { it.draft == name }
        ui.onNodeWithContentDescription("Подтвердить город").performClick()
        waitState(model) { it.operation == OperationPhase.Idle }
    }
    private fun fullWin(model: GameViewModel) {
        for (name in listOf("Аба", "Ана", "Аса", "Ата")) submit(model, name)
        waitState(model) { it.completion?.kind == CompletionKind.FullWin }
        assertEquals(900L, model.state.value.session!!.humanScore) // 100 × (1 + 2 + 3 + 3)
    }
    private fun outside() {
        // mInputShown is set before the native IME/window transition has settled.
        ui.waitForIdle(); SystemClock.sleep(600); instrumentation.waitForIdleSync()
        val now = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(now, SystemClock.uptimeMillis(), action, 2f,
                instrumentation.targetContext.resources.displayMetrics.heightPixels / 2f, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try { assertTrue(instrumentation.uiAutomation.injectInputEvent(event, true)) } finally { event.recycle() }
        }
        ui.waitForIdle()
    }
    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText().trim() }
    private fun softIme(action: () -> Unit) {
        val previous = shell("settings get secure show_ime_with_hard_keyboard")
        check(previous == "null" || previous.toIntOrNull() != null)
        try { shell("settings put secure show_ime_with_hard_keyboard 1"); action() }
        finally {
            shell(if (previous == "null") "settings delete secure show_ime_with_hard_keyboard" else "settings put secure show_ime_with_hard_keyboard $previous")
            assertEquals(previous, shell("settings get secure show_ime_with_hard_keyboard"))
        }
    }

    @Test fun boosterTracksActiveTimeAcrossBackgroundRotationAndKeyboard() = softIme {
        val time = java.util.concurrent.atomic.AtomicLong()
        val second = 1_000_000_000L
        withGame(runtime = Runtime(clock = time::get)) { scenario, model, _ ->
            submit(model, "Аба")
            waitState(model) { it.canSubmit }
            fun reserve() = model.state.value.booster!!.value(time.get())
            fun expectLevel(level: Int) {
                ui.waitUntil(10000) {
                    ui.onAllNodesWithContentDescription("Множитель очков ×$level").fetchSemanticsNodes().size == 1
                }
            }
            time.set(3 * second)
            expectLevel(2)
            assertEquals(61, reserve())
            scenario.moveToState(Lifecycle.State.CREATED)
            ui.waitUntil(10000) { !model.state.value.booster!!.running }
            time.addAndGet(60 * second)
            scenario.moveToState(Lifecycle.State.RESUMED)
            waitState(model) { it.booster?.running == true }
            assertEquals(61, reserve())
            for (landscape in listOf(true, false)) {
                scenario.onActivity { it.requestedOrientation = if (landscape)
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                    else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
                // Configuration changes before the replacement window is ready. Waiting
                // for Compose idle here can wait for a frame on the detached root.
                ui.waitUntil(10000) {
                    var ready = false
                    scenario.onActivity {
                        val view = it.window.decorView
                        ready = view.hasWindowFocus() && view.width > 0 && view.height > 0 &&
                            (view.width > view.height) == landscape
                    }
                    ready && model.state.value.booster?.running == true
                }
                assertEquals(61, reserve())
            }
            ui.onNodeWithTag("city-input").performClick()
            fun keyboardVisible(): Boolean {
                var visible = false
                scenario.onActivity {
                    visible = androidx.core.view.ViewCompat.getRootWindowInsets(it.window.decorView)
                        ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true
                }
                return visible
            }
            ui.waitUntil(10000) { keyboardVisible() }
            time.addAndGet(8 * second)
            assertEquals(42, reserve())
            scenario.onActivity {
                androidx.core.view.WindowCompat.getInsetsController(it.window, it.window.decorView)
                    .hide(androidx.core.view.WindowInsetsCompat.Type.ime())
            }
            ui.waitUntil(10000) { !keyboardVisible() }
            expectLevel(1)
            submit(model, "Ана")
            waitState(model) { it.canSubmit }
            assertEquals(200L, model.state.value.session!!.humanScore)
            assertEquals(112, reserve())
            time.addAndGet(60 * second)
            expectLevel(1)
            assertFalse(model.state.value.booster!!.needsFrame(time.get()))
        }
    }

    @Test fun hintedMoveStaysSilentDuringDelayExecutionAndReturn() = softIme {
        for (ime in listOf(false, true)) {
            val replies = Channel<Unit>(Channel.UNLIMITED)
            val release = CountDownLatch(1)
            val entered = CountDownLatch(1)
            val runtime = Runtime(hintCost = 35).apply {
                replyDelay = AiReplyDelay { replies.receive() }
                before = { command ->
                    if (command is EngineCommand.MakeAiMove) {
                        entered.countDown()
                        check(release.await(30, TimeUnit.SECONDS))
                    }
                }
            }
            withGame(runtime = runtime) { scenario, model, _ ->
                val message = ui.onNodeWithTag("game-message")
                val area = ui.onNodeWithTag("game-feedback")
                val ring = ui.onNodeWithTag("score-booster")
                val input = ui.onNodeWithTag("city-input")
                fun geometry() = listOf(area, ring).map { it.fetchSemanticsNode().size }
                fun checkLength() {
                    ui.onNodeWithTag("chain-digits", useUnmergedTree = true).assertDoesNotExist()
                }
                fun silent() {
                    checkLength()
                    assertNull(model.state.value.game.message)
                    message.assertIsDisplayed().assertTextEquals("")
                        .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
                    ui.onNodeWithTag("game-hint").assertDoesNotExist()
                    ring.assertIsDisplayed()
                }
                try {
                    // Compare turns at the same adaptive scale, after the first keyboard measurement.
                    input.performClick()
                    if (instrumentation.targetContext.resources.configuration.orientation ==
                        android.content.res.Configuration.ORIENTATION_PORTRAIT) {
                        ui.waitUntil(10000) {
                            model.imeLayoutCache.imeCache.value.heights.imeAvailableHeightPx != null
                        }
                        if (ime) {
                            // Compare two restored windows. The first live keyboard measurement
                            // and the restored portrait baseline can yield different scales.
                            scenario.recreate()
                            waitState(model) { it.canSubmit }
                            input.performClick()
                            ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=true") }
                        }
                        ui.waitForIdle()
                    }
                    ui.onNodeWithTag("city-hint").performClick()
                    waitState(model) { it.canSubmit && it.session?.paidHint != null }
                    checkLength()
                    if (ime) input.performImeAction() else ui.onNodeWithTag("city-submit").performClick()
                    waitState(model) { it.game.step == GameStep.WaitingForAi }
                    silent()
                    val sizes = geometry()
                    if (ime) {
                        scenario.recreate()
                        waitState(model) { it.game.step == GameStep.WaitingForAi }
                        silent()
                    }
                    replies.trySend(Unit).getOrThrow()
                    ui.waitUntil(10000) { entered.count == 0L }
                    // The held reply runs beyond the normal delay for an operation indicator.
                    SystemClock.sleep(400)
                    silent()
                    assertEquals(sizes, geometry())
                    release.countDown()
                    waitState(model) { it.canSubmit && it.session!!.humanCorrectMoves == 1 }
                    silent()
                    assertEquals(sizes, geometry())
                    input.performTextReplacement("Аба")
                    waitState(model) { it.draft == "Аба" && it.canSubmit }
                    ui.onNodeWithTag("city-submit").performClick()
                    waitState(model) { it.game.step == GameStep.WaitingForAi }
                    val praise = model.state.value.game.message as GameMessage.Praise
                    val context = InstrumentationRegistry.getInstrumentation().targetContext
                    val text = com.cosmicpickle.citychain.ui.localization.GameStrings(context, GameLanguage.Russian).text(praise.text)
                    message.assertTextEquals(text)
                    replies.trySend(Unit).getOrThrow()
                    waitState(model) { it.canSubmit && it.session!!.humanCorrectMoves == 2 }
                    message.assertTextEquals(text)
                } finally {
                    replies.cancel()
                    release.countDown()
                }
            }
        }
    }

    @Test fun paidHintRestoresFieldAndChargesActualPriceBeforeManualConfirmation() = softIme {
        val scores = Scores()
        withGame(scores = scores, runtime = Runtime(hintCost = 35)) { _, model, _ ->
            val bulb = ui.onNodeWithTag("city-hint").assertContentDescriptionEquals("Подсказка за 35 очков")
            ui.onNodeWithText("−35", useUnmergedTree = true).assertDoesNotExist()
            val input = ui.onNodeWithTag("city-input")
            input.performClick()
            ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=true") }
            bulb.performClick()
            waitState(model) { it.draft.isNotEmpty() && it.canSubmit }
            val first = model.state.value.draft
            ui.onNodeWithText("−35", useUnmergedTree = true).assertDoesNotExist()
            input.assertIsFocused()
            assertEquals(androidx.compose.ui.text.TextRange(first.length),
                input.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.TextSelectionRange])
            assertTrue(shell("dumpsys input_method").contains("mInputShown=true"))
            assertEquals(0L, model.state.value.session!!.hintSpend)
            ui.onNodeWithTag("city-submit").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            waitState(model) { it.canSubmit && it.session!!.humanCorrectMoves == 1 }
            assertNull(model.state.value.game.message)
            assertEquals(0L, model.state.value.session!!.humanScore)
            input.performTextReplacement("Аба")
            waitState(model) { it.draft == "Аба" }
            ui.onNodeWithTag("city-submit").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            waitState(model) { it.canSubmit && it.session!!.humanScore == 100L }
        }
        withGame(scores = scores, runtime = Runtime(hintCost = 35)) { scenario, model, _ ->
            submit(model, "Аба")
            waitState(model) { it.canSubmit && it.session!!.humanScore == 100L }
            val bulb = ui.onNodeWithTag("city-hint")
            bulb.performClick()
            waitState(model) { it.session!!.humanScore == 65L }
            val city = model.state.value.draft
            scenario.recreate()
            val input = ui.onNodeWithTag("city-input")
            input.performClick().performTextReplacement("Черновик")
            waitState(model) { it.draft == "Черновик" }
            bulb.performClick()
            waitState(model) { it.draft == city }
            assertEquals(65L, model.state.value.session!!.humanScore)
            assertEquals(20, model.state.value.booster!!.value(0L))
            submit(model, "Ана")
            waitState(model) { it.canSubmit && it.session!!.humanScore == 165L }
            ui.onNodeWithContentDescription("В главное меню").performClick()
            waitState(model) { it.completion?.score == 165L }
            ui.onNodeWithTag("record-name").performClick().performTextReplacement("ACE")
            ui.onNodeWithTag("completion-confirm").performScrollTo().performClick()
            waitState(model) { it.canStart }
            assertEquals(165L, scores.topTen.value.single().score)
        }
    }

    @Test fun exhaustedHintPreservesDraftAndSession() {
        withGame(runtime = Runtime(hintCost = 50, emptyHints = true)) { _, model, _ ->
            ui.onNodeWithTag("city-input").performClick().performTextReplacement("Черновик")
            waitState(model) { it.draft == "Черновик" }
            val original = model.state.value.session
            ui.onNodeWithTag("city-hint").performClick()
            waitState(model) { it.game.message == GameMessage.HintExhausted }
            ui.onNodeWithTag("game-message").assertTextEquals("Города на букву 'А' исчерпаны")
            assertEquals("Черновик", model.state.value.draft)
            assertSame(original, model.state.value.session)
        }
    }

    @Test fun configuredHintDebitsOnlyAvailablePointsOnce() = softIme {
        val resources = instrumentation.targetContext.resources
        val price = resources.getInteger(com.cosmicpickle.citychain.R.integer.city_hint_cost_points)
        val target = resources.scoreTargets().targetFor(Difficulty.Hard)
        val capture = InstrumentationRegistry.getArguments().getString("captureHintDebit") == "true"
        val landscape = capture && InstrumentationRegistry.getArguments().getString("hintLandscape") == "true"
        // Frozen time gives successive multipliers 1, 2, 3, 3. Earn the balances through real moves.
        val cases = listOf(
            800L to listOf(1.0, .08, 0.0, 0.0),
            500L to listOf(0.0, .48, 0.0),
            120L to listOf(1.0, .48),
            0L to emptyList(),
        )
        for ((balance, ranks) in cases) {
            val answers = listOf("Аба", "Ана", "Аса", "Ата").zip(ranks).toMap()
            val runtime = Runtime(hintCost = price, answerRanks = answers).apply { replyDelay = AiReplyDelay {} }
            withGame(runtime = runtime) { scenario, model, _ ->
                answers.keys.forEach { submit(model, it); waitState(model) { s -> s.canSubmit } }
                if (landscape) {
                    scenario.onActivity { it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
                    ui.waitUntil(10000) {
                        var ready = false
                        scenario.onActivity { ready = it.window.decorView.run { hasWindowFocus() && width > height } }
                        ready
                    }
                }
                val bulb = ui.onNodeWithTag("city-hint")
                fun checkBalance(expected: Long) {
                    assertEquals(expected, model.state.value.session!!.humanScore)
                    bulb.assertContentDescriptionEquals("Подсказка за $price очков")
                    // Compact landscape can scroll the bar outside the keyboard viewport.
                    if (landscape) return
                    val bar = ui.onNodeWithTag("game-score").fetchSemanticsNode()
                    assertEquals(expected.toFloat() / target, bar.config[SemanticsProperties.ProgressBarRangeInfo].current, .000001f)
                }
                if (capture) {
                    ui.onNodeWithTag("city-input").performClick()
                    ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=true") }
                    SystemClock.sleep(1100)
                }
                checkBalance(balance)
                ui.mainClock.autoAdvance = false
                try {
                    val after = (balance - price).coerceAtLeast(0)
                    fun frame(name: String, millis: Long) {
                        ui.mainClock.advanceTimeBy(millis)
                        ui.waitForIdle()
                        if (!capture) return
                        SystemClock.sleep(350)
                        val folder = if (landscape) "hint-debit-landscape" else "hint-debit"
                        val dir = File(instrumentation.targetContext.getExternalFilesDir(null), folder).apply { mkdirs() }
                        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("screencap -p")).use { input ->
                            File(dir, "$balance-$name.png").outputStream().use { input.copyTo(it) }
                        }
                    }
                    bulb.performClick()
                    ui.waitUntil(10000) { model.state.value.session!!.paidHint != null && model.state.value.canSubmit }
                    val purchased = model.state.value.session!!
                    assertEquals(balance - after, purchased.hintSpend)
                    frame("start", 96)
                    frame("middle", 448)
                    frame("end", 640)
                    checkBalance(after)
                    ui.onNodeWithTag("city-input").performTextClearance()
                    ui.mainClock.advanceTimeBy(64)
                    assertTrue(model.state.value.draft.isEmpty())
                    bulb.performClick()
                    ui.waitUntil(10000) { model.state.value.draft == purchased.paidHint!!.name }
                    frame("repeat", 160)
                    assertEquals(purchased.hintSpend, model.state.value.session!!.hintSpend)
                    checkBalance(after)
                } finally { ui.mainClock.autoAdvance = true }
            }
        }
    }

    @Test fun paidHintRowInCompactConfigurations() {
        val configuredCost = instrumentation.targetContext.resources.getInteger(com.cosmicpickle.citychain.R.integer.city_hint_cost_points)
        withGame(runtime = Runtime(hintCost = configuredCost)) { scenario, model, _ ->
            // Earn points first so the same layout can be inspected with a real debit.
            submit(model, "Аба")
            waitState(model) { it.canSubmit && it.session!!.humanScore == 100L }
            for ((orientation, label) in listOf(
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT to "portrait",
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE to "landscape")) {
                scenario.onActivity { it.requestedOrientation = orientation }
                val expected = if (label == "portrait") android.content.res.Configuration.ORIENTATION_PORTRAIT
                    else android.content.res.Configuration.ORIENTATION_LANDSCAPE
                ui.waitUntil(10000) {
                    var matches = false
                    scenario.onActivity {
                        val view = it.window.decorView
                        matches = it.resources.configuration.orientation == expected &&
                            view.hasWindowFocus() && view.width > 0 && view.height > 0 &&
                            (view.width > view.height) == (label == "landscape")
                    }
                    matches
                }
                ui.waitForIdle()
                val bulb = ui.onNodeWithTag("city-hint").assertIsDisplayed()
                    .assertContentDescriptionEquals("Подсказка за $configuredCost очков")
                val palette = ui.onNodeWithTag("theme-toggle")
                val hintNode = bulb.fetchSemanticsNode()
                val inputNode = ui.onNodeWithTag("city-input").fetchSemanticsNode()
                // The IME can move both controls between separate semantics queries.
                val (bounds, editor) = ui.runOnUiThread { hintNode.boundsInRoot to inputNode.boundsInRoot }
                assertTrue(bounds.right <= editor.left)
                assertEquals(editor.top, bounds.top, 1f)
                assertEquals(editor.bottom, bounds.bottom, 1f)
                val before = model.state.value.session
                palette.performClick()
                assertSame(before, model.state.value.session)
                val directory = File(instrumentation.targetContext.getExternalFilesDir(null), "paid-city-hint").apply { mkdirs() }
                val config = instrumentation.targetContext.resources.configuration
                ui.waitForIdle()
                if (label == "landscape") {
                    ui.mainClock.autoAdvance = false
                    try {
                        bulb.performClick()
                        ui.waitUntil(10000) { model.state.value.session!!.hintSpend > 0 }
                        ui.mainClock.advanceTimeBy(160)
                        ui.waitForIdle()
                        saveHintPreview(directory, label + "-debit", config)
                    } finally { ui.mainClock.autoAdvance = true }
                }
                saveHintPreview(directory, label, config)
            }
        }
    }

    private fun saveHintPreview(directory: File, label: String, config: android.content.res.Configuration) {
        val frame = instrumentation.uiAutomation.takeScreenshot()
        File(directory, "$label-${frame.width}x${frame.height}-${config.densityDpi}dpi-font${config.fontScale}-01.png")
            .outputStream().use { frame.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        frame.recycle()
    }

    @Test fun correctNameWithKeyboardOpenAndEditEndOfWideDraft() = softIme {
        val scores = Scores()
        withGame(scores = scores) { scenario, model, _ ->
            ui.runOnIdle { model.coordinator.requestExit() }
            waitState(model) { it.completion?.canDecide == true }
            val field = ui.onNodeWithTag("record-name")
            val confirm = ui.onNodeWithTag("completion-confirm")
            field.performScrollTo().performClick()
            ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=true") }
            field.performTextReplacement(" ")
            confirm.performScrollTo().performClick()
            waitState(model) { it.completion?.nameIssue == ScoreInputIssue.EmptyName }
            assertEquals(0, scores.calls.get())
            val wide = "界".repeat(19)
            field.performScrollTo().performTextReplacement(wide)
            field.performTextInputSelection(androidx.compose.ui.text.TextRange(wide.length))
            field.performTextInput("🌻")
            waitState(model) { it.completion?.name == wide + "🌻" }
            scenario.recreate()
            field.assertTextContains(wide + "🌻")
            confirm.performScrollTo().performClick()
            waitState(model) { it.canStart }
            assertEquals(wide + "🌻", scores.topTen.value.single().playerName)
            assertEquals(1, scores.calls.get())
        }
    }

    @Test fun exitPlaceholderFilterCancelAndKeyboardBackPriority() = softIme {
        withGame { scenario, model, _ ->
            ui.onNodeWithContentDescription("В главное меню").performClick()
            waitState(model) { it.completion != null }
            val snapshot = model.state.value.session
            ui.onNodeWithText("Придумай ник").assertExists()
            ui.onNodeWithText("Выйти без сохранения").assertIsEnabled()
            ui.onNodeWithTag("record-name").performTextReplacement("ABCDEFGHIJKL")
            waitState(model) { it.completion?.name == "ABCDEFGHIJKL" }
            for (draft in listOf("ABCDEFGHIJKLM", "Москва", "A B", "A1")) {
                ui.onNodeWithTag("record-name").performTextReplacement(draft); waitState(model) { it.completion?.name == draft }
                assertEquals(draft, model.state.value.completion!!.name)
            }
            ui.onNodeWithTag("record-name").performClick()
            ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=true") }
            Espresso.pressBack(); ui.waitForIdle()
            assertNotNull(model.state.value.completion)
            ui.waitUntil(10000) { !shell("dumpsys input_method").contains("mInputShown=true") }
            Espresso.pressBack(); waitState(model) { it.completion == null }
            assertSame(snapshot, model.state.value.session)
            Espresso.pressBack(); waitState(model) { it.completion?.kind == CompletionKind.Exit }
            scenario.recreate(); scenario.onActivity { assertSame(model, it.model) }
            ui.onNodeWithText("Придумай ник").assertExists()
            ui.onNodeWithText("Отмена").performClick(); waitState(model) { it.completion == null }
        }
    }

    @Test fun levelOutsideContinuesHardDuringRecreationWithoutSaving() = softIme {
        val scores = Scores(); val runtime = Runtime()
        val entered = CountDownLatch(1); val release = CountDownLatch(1)
        try {
            withGame(Difficulty.Easy, scores, runtime) { scenario, model, _ ->
                submit(model, "Аба"); waitState(model) { it.completion?.kind == CompletionKind.LevelWin }
                ui.onNodeWithText("Продолжить").assertExists()
                ui.onNodeWithTag("record-name").performTextReplacement("ACE")
                waitState(model) { it.completion?.name == "ACE" }
                ui.onNodeWithTag("record-name").performClick()
                ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=true") }
                runtime.before = { if (it is EngineCommand.Continue) { entered.countDown(); check(release.await(20, TimeUnit.SECONDS)) } }
                outside(); assertTrue(entered.await(10, TimeUnit.SECONDS))
                scenario.recreate(); scenario.onActivity { assertSame(model, it.model) }
                release.countDown(); waitState(model) { it.canSubmit }
                assertEquals(Difficulty.Hard, model.state.value.session!!.effectiveAiDifficulty)
                assertEquals(3, model.state.value.session!!.history.moves.size)
                assertEquals(Difficulty.Easy, model.state.value.selectedSettings!!.difficulty)
                assertEquals(4, runtime.commands.size)
                assertEquals(0, scores.calls.get())
                assertEquals(3, model.state.value.session!!.history.moves.size)
            }
        } finally { release.countDown() }
    }

    @Test fun mediumUsesHardRepliesUntilFullVictoryAndSavesActualScore() {
        val scores = Scores()
        withGame(Difficulty.Medium, scores) { _, model, _ ->
            for (name in listOf("Аба", "Ана", "Аса")) {
                submit(model, name)
                waitState(model) { it.canSubmit }
                assertNull(model.state.value.completion)
                assertEquals(Difficulty.Medium, model.state.value.session!!.effectiveAiDifficulty)
            }
            submit(model, "Ата")
            waitState(model) { it.completion?.kind == CompletionKind.FullWin }
            val score = model.state.value.session!!.humanScore
            assertTrue(score in 1L until 5000L)
            assertEquals(0, scores.calls.get())
            ui.onNodeWithTag("record-name").performTextReplacement("ACE")
            ui.onNodeWithText("Сохранить и выйти").performClick()
            waitState(model) { it.canStart }
            assertEquals(listOf(HighScore("ACE", score)), scores.topTen.value)
            assertEquals(1, scores.calls.get())
        }
    }

    @Test fun lowScoreFromGameAppearsOnlyOnPersonalPage() {
        val context = instrumentation.targetContext
        val name = "personal-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, HighScoresDatabase::class.java, name).build()
        try {
            withGame(scores = RoomHighScoresRepository(db, configuredStarters)) { _, model, _ ->
                submit(model, "Аба")
                waitState(model) { it.canSubmit && it.session!!.humanScore in 1L..1799L }
                val score = model.state.value.session!!.humanScore
                model.coordinator.requestExit()
                waitState(model) { it.completion?.canDecide == true }
                ui.onNodeWithTag("record-name").performTextReplacement("  Тест  ")
                ui.onNodeWithText("Сохранить и выйти").performClick()
                waitState(model) { it.canStart && (it.personalScores as? SourceState.Ready)?.value == listOf(HighScore("Тест", score)) }
                ui.onNodeWithText("Достижения").performClick()
                waitState(model) { it.route == SessionRoute.Scores && it.highScores is SourceState.Ready }
                ui.onNodeWithTag("scores-page-2").performClick()
                ui.waitUntil(10000) { ui.onAllNodesWithTag("score-0").fetchSemanticsNodes().size == 1 }
                ui.onNodeWithTag("score-name-0", true).assertTextEquals("ACE")
                ui.onNodeWithTag("score-value-0", true).assertTextEquals("21000")
                ui.onNodeWithTag("scores-page-1").performClick()
                ui.waitUntil(10000) { ui.onAllNodesWithTag("personal-score-0").fetchSemanticsNodes().size == 1 }
                ui.onNodeWithTag("personal-score-0").assert(hasText("Тест")).assert(hasText(score.toString()))
            }
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun fullWinOutsideSavesRealRoomAndFreshOwnerReadsTopTen() = softIme {
        val context = instrumentation.targetContext
        val name = "completion-${UUID.randomUUID()}.db"
        val database = Room.databaseBuilder(context, HighScoresDatabase::class.java, name)
            .addCallback(HighScoresDatabase.constraints).build()
        try {
            val scores = RoomHighScoresRepository(database, configuredStarters)
            runBlocking { assertEquals(SaveScoreResult.Saved, scores.save("OLD", 1800)) }
            val before = runBlocking { scores.readTopTen() }
            assertTrue(before.contains(HighScore("OLD", 1800)))
            assertFalse(before.contains(HighScore("ROO", 1800)))
            withGame(scores = scores) { _, model, _ ->
                ui.onNodeWithContentDescription("В главное меню").performClick()
                waitState(model) { it.completion != null }
                ui.onNodeWithTag("record-name").performTextReplacement("ZERO")
                waitState(model) { it.completion?.name == "ZERO" }
                ui.onNodeWithText("Сохранить и выйти").performClick()
                waitState(model) { it.canStart }
                assertEquals(before, runBlocking { scores.readTopTen() })
                assertEquals(listOf(HighScore("OLD", 1800)), runBlocking { scores.readPersonalTopTen() })
            }
            withGame(scores = scores) { _, model, _ ->
                fullWin(model)
                ui.onNodeWithText("Продолжить").assertDoesNotExist()
                ui.onNodeWithTag("record-name").performTextReplacement("WIN")
                waitState(model) { it.completion?.name == "WIN" }
                ui.onNodeWithTag("record-name").performClick()
                ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=true") }
                outside(); waitState(model) { it.canStart }
                assertNull(model.state.value.session)
            }
            database.close()
            val reopened = Room.databaseBuilder(context, HighScoresDatabase::class.java, name).build()
            try {
                val fresh = RoomHighScoresRepository(reopened, configuredStarters)
                val board = runBlocking { fresh.readTopTen() }
                assertTrue(board.contains(HighScore("OLD", 1800)))
                assertFalse(board.contains(HighScore("WIN", 900)))
                assertEquals(listOf(HighScore("OLD", 1800), HighScore("WIN", 900)), runBlocking { fresh.readPersonalTopTen() })
                repeat(2) { assertEquals(SaveScoreResult.Saved, runBlocking { fresh.save("WIN", 24000) }) }
                assertEquals(2, runBlocking { fresh.readTopTen() }.count { it == HighScore("WIN", 24000) })
            } finally { reopened.close() }
        } finally { database.close(); context.deleteDatabase(name) }
    }

    @Test fun fullWinBackUsesNameAndKeyboardHasPriority() = softIme {
        val scores = Scores()
        withGame(scores = scores) { _, model, _ ->
            fullWin(model)
            ui.onNodeWithTag("record-name").performTextReplacement("ACE")
            waitState(model) { it.completion?.name == "ACE" }
            ui.onNodeWithTag("record-name").performClick()
            ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=true") }
            Espresso.pressBack(); ui.waitForIdle(); assertNotNull(model.state.value.completion)
            ui.waitUntil(10000) { !shell("dumpsys input_method").contains("mInputShown=true") }
            Espresso.pressBack(); waitState(model) { it.canStart }
            assertEquals(listOf(HighScore("ACE", 900)), scores.topTen.value)
        }
    }

    @Test fun levelWinBackHidesImeThenContinuesHard() = softIme {
        val scores = Scores()
        withGame(Difficulty.Easy, scores) { _, model, _ ->
            submit(model, "Аба"); waitState(model) { it.completion?.kind == CompletionKind.LevelWin }
            ui.onNodeWithTag("record-name").performTextReplacement("ACE")
            waitState(model) { it.completion?.name == "ACE" }
            ui.onNodeWithTag("record-name").performClick()
            ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=true") }
            Espresso.pressBack(); ui.waitForIdle(); assertNotNull(model.state.value.completion)
            ui.waitUntil(10000) { !shell("dumpsys input_method").contains("mInputShown=true") }
            Espresso.pressBack(); waitState(model) { it.canSubmit }
            assertEquals(Difficulty.Hard, model.state.value.session!!.effectiveAiDifficulty)
            assertEquals(0, scores.calls.get())
        }
    }

    @Test fun delayedSaveAndFinalizationSurviveRecreationAndCloseOnce() {
        val scores = Scores(); val runtime = Runtime()
        val save = CompletableDeferred<Unit>(); scores.gate = save
        val entered = CountDownLatch(1); val release = CountDownLatch(1)
        try {
            withGame(scores = scores, runtime = runtime) { scenario, model, _ ->
                runtime.before = { if (it is EngineCommand.Surrender) { entered.countDown(); check(release.await(20, TimeUnit.SECONDS)) } }
                ui.onNodeWithContentDescription("В главное меню").performClick()
                waitState(model) { it.completion != null }
                ui.onNodeWithTag("record-name").performTextReplacement("ACE")
                waitState(model) { it.completion?.name == "ACE" }
                // Finish editing before scrolling. The landscape IME can cover the action.
                Espresso.closeSoftKeyboard()
                val saveButton = ui.onNodeWithTag("completion-confirm")
                ui.waitUntil(10000) { saveButton.performScrollTo().isDisplayed() }
                saveButton.performClick()
                waitState(model) { it.completion?.phase == CompletionPhase.Saving }
                scenario.recreate(); scenario.onActivity { assertSame(model, it.model) }
                ui.onNodeWithText("Сохранить и выйти").assertIsNotEnabled()
                save.complete(Unit); assertTrue(entered.await(10, TimeUnit.SECONDS))
                waitState(model) { it.completion?.recordSaved == true }
                scenario.recreate(); scenario.onActivity { assertSame(model, it.model) }
                assertEquals(1, scores.calls.get()); release.countDown()
                waitState(model) { it.canStart }
                assertEquals(1, runtime.closes.get())
            }
        } finally { save.complete(Unit); release.countDown() }
    }

    @Test fun explicitFailureExitInActualDialogSkipsFurtherSaveAndEngineRetries() = softIme {
        for (saveFails in listOf(true, false)) {
            val scores = Scores().apply { if (saveFails) failure = java.io.IOException("persistent save failure") }
            val runtime = Runtime().apply {
                if (!saveFails) before = { if (it is EngineCommand.Surrender) throw java.io.IOException("persistent finish failure") }
            }
            withGame(scores = scores, runtime = runtime) { _, model, _ ->
                ui.onNodeWithContentDescription("В главное меню").performClick()
                waitState(model) { it.completion?.canDecide == true }
                ui.onNodeWithTag("record-name").performTextReplacement("Alex")
                ui.onNodeWithText("Сохранить и выйти").performClick()
                waitState(model) { it.completion?.phase == if (saveFails) CompletionPhase.SaveFailed else CompletionPhase.FinalizeFailed }
                if (shell("dumpsys input_method").contains("mInputShown=true")) {
                    Espresso.pressBack(); ui.waitUntil(10000) { !shell("dumpsys input_method").contains("mInputShown=true") }
                }
                ui.onAllNodesWithText("Сохранить и выйти").assertCountEquals(0)
                ui.onAllNodesWithText("Повторить").assertCountEquals(1)
                ui.onNodeWithTag("completion-retry").assertIsEnabled()
                val commandsBeforeRetry = runtime.commands.size
                val expectedSaveCalls = if (saveFails) 2 else 1
                ui.onNodeWithTag("completion-retry").performClick()
                ui.waitUntil(10000) { scores.calls.get() == expectedSaveCalls &&
                    (saveFails || runtime.commands.size == commandsBeforeRetry + 1) }
                waitState(model) { it.completion?.phase == if (saveFails) CompletionPhase.SaveFailed else CompletionPhase.FinalizeFailed }
                val commandsBefore = runtime.commands.size
                ui.onNodeWithTag("completion-exit-after-failure").assertIsEnabled().performClick()
                waitState(model) { it.route == SessionRoute.Menu && it.session == null }
                assertEquals(expectedSaveCalls, scores.calls.get())
                assertEquals(commandsBefore, runtime.commands.size)
                if (!saveFails) assertEquals(1, scores.topTen.value.size)
            }
        }
    }
    @Test fun exitKeepsGameGeometryUntilMenu() = softIme {
        val capture = InstrumentationRegistry.getArguments().getString("captureExit") == "true"
        for (landscape in listOf(false, true)) for (save in listOf(false, true)) {
            val release = CountDownLatch(1)
            val runtime = Runtime().apply { beforeClose = { check(release.await(40, TimeUnit.SECONDS)) } }
            val scores = Scores()
            val saving = CompletableDeferred<Unit>()
            withGame(scores = scores, runtime = runtime) { scenario, model, _ ->
                try {
                    scenario.onActivity { it.requestedOrientation = if (landscape)
                        android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                    else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
                    ui.waitUntil(10000) {
                        var ready = false
                        scenario.onActivity { ready = it.window.decorView.run {
                            hasWindowFocus() && width > 0 && height > 0 && (width > height) == landscape
                        } }
                        ready
                    }
                    submit(model, "Аба")
                    waitState(model) { it.canSubmit && it.session!!.humanScore == 100L }
                    ui.onNodeWithContentDescription("В главное меню").performClick()
                    waitState(model) { it.completion != null }
                    val tags = listOf("game-score", "game-history", "game-action-Skip", "score-booster", "city-submit")
                    fun geometry() = tags.associateWith { ui.onNodeWithTag(it, true).fetchSemanticsNode().boundsInRoot }
                    fun captureFrame(stage: String) {
                        if (!capture) return
                        val dir = File(instrumentation.targetContext.getExternalFilesDir(null), "exit-frames").apply { mkdirs() }
                        val name = "landscape-$landscape-save-$save-$stage"
                        File(dir, "$name.txt").writeText(geometry().toString())
                        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("screencap -p")).use { input ->
                            File(dir, "$name.png").outputStream().use { input.copyTo(it) }
                        }
                    }
                    ui.waitForIdle()
                    val before = geometry()
                    fun checkFrame(stage: String) {
                        captureFrame(stage)
                        geometry().forEach { (tag, actual) ->
                            val expected = before.getValue(tag)
                            val label = "$stage $tag (landscape=$landscape, save=$save)"
                            assertEquals(label, expected.left, actual.left, 1f)
                            assertEquals(label, expected.top, actual.top, 1f)
                            assertEquals(label, expected.width, actual.width, 1f)
                            assertEquals(label, expected.height, actual.height, 1f)
                        }
                    }
                    captureFrame("ready")
                    if (save) {
                        scores.gate = saving
                        scores.failure = java.io.IOException("retry")
                        ui.onNodeWithTag("record-name").performClick().performTextReplacement("Alex")
                        ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=true") }
                        checkFrame("keyboard")
                        ui.withImeEvidence("save-$landscape") {
                            waitState(model) { it.completion?.let { modal -> modal.name == "Alex" && modal.canDecide } == true }
                            val confirm = ui.onNodeWithTag("completion-confirm")
                            confirm.performScrollTo().assertIsDisplayed().assertIsEnabled()
                            ui.onNodeWithText("Сохранить и выйти").assertIsDisplayed()
                            ui.traceWindow("completion-confirm", "before save landscape=$landscape")
                            assertTrue(shell("dumpsys input_method").contains("mInputShown=true"))
                            confirm.performTouchInput { click() }
                            waitState(model) { it.completion?.phase == CompletionPhase.Saving && scores.calls.get() == 1 }
                            android.util.Log.i("ImeCheck", "Saving landscape=$landscape calls=${scores.calls.get()}")
                        }
                        checkFrame("saving")
                        saving.complete(Unit)
                        waitState(model) { it.completion?.phase == CompletionPhase.SaveFailed }
                        checkFrame("failure")
                        scores.failure = null
                        ui.onNodeWithTag("completion-retry").performScrollTo().assertIsDisplayed().performClick()
                    } else ui.onNodeWithText("Выйти без сохранения").performClick()
                    waitState(model) { it.session?.status is GameStatus.Finished && it.operation == OperationPhase.Disposing }
                    checkFrame("finished")
                    release.countDown()
                    waitState(model) { it.canStart }
                    assertEquals(if (save) 2 else 0, scores.calls.get())
                    assertEquals(1, runtime.closes.get())
                } finally { saving.complete(Unit); release.countDown() }
            }
        }
    }

    @Test fun integratedDialogReturnsSameGameWithoutPollutingImeCacheInBothOrientations() = softIme {
        for (landscape in listOf(false, true)) withGame { scenario, model, _ ->
            scenario.onActivity { it.requestedOrientation = if (landscape)
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
            ui.waitUntil(10000) {
                var matches = false
                scenario.onActivity { matches = it.resources.configuration.orientation == if (landscape)
                    android.content.res.Configuration.ORIENTATION_LANDSCAPE else android.content.res.Configuration.ORIENTATION_PORTRAIT }
                matches
            }
            ui.waitForIdle(); SystemClock.sleep(500)
            ui.onNodeWithTag("city-input").performTextReplacement("Абракадабра")
            waitState(model) { it.draft == "Абракадабра" }
            val snapshot = model.state.value.session
            ui.onNodeWithContentDescription("В главное меню").performClick()
            waitState(model) { it.completion != null }
            ui.waitForIdle(); SystemClock.sleep(400)
            val cacheBefore = model.imeLayoutCache.imeCache.value.heights
            ui.onNodeWithTag("record-name").performClick()
            ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=true") }
            ui.onNodeWithTag("record-name").performTextReplacement("Alex")
            waitState(model) { it.completion?.name == "Alex" }
            assertEquals(cacheBefore, model.imeLayoutCache.imeCache.value.heights)
            val directory = File(instrumentation.targetContext.getExternalFilesDir(null), "stage18-integrated").apply { mkdirs() }
            File(directory, if (landscape) "exit-landscape-ime.png" else "exit-portrait-ime.png").outputStream().use {
                instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
            Espresso.pressBack()
            ui.waitUntil(10000) { !shell("dumpsys input_method").contains("mInputShown=true") }
            assertNotNull(model.state.value.completion)
            Espresso.pressBack(); waitState(model) { it.completion == null }
            assertSame(snapshot, model.state.value.session)
            assertEquals("Абракадабра", model.state.value.draft)
            if (landscape) assertEquals(cacheBefore, model.imeLayoutCache.imeCache.value.heights)
            ui.onNodeWithTag("city-input").performTextReplacement("Другой")
            waitState(model) { it.draft == "Другой" }
        }
    }
    private fun rotateAndAwaitDraw(scenario: ActivityScenario<MenuTestHost>, landscape: Boolean) {
        scenario.onActivity { it.requestedOrientation = if (landscape)
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        ui.waitUntil(10000) {
            var matches = false
            scenario.onActivity { matches = it.resources.configuration.orientation == if (landscape)
                android.content.res.Configuration.ORIENTATION_LANDSCAPE else android.content.res.Configuration.ORIENTATION_PORTRAIT }
            matches
        }
        // Configuration changes before the replacement window is necessarily drawn.
        // Do not let Compose await a frame on a root being detached by rotation.
        val windowDrawn = CountDownLatch(1)
        scenario.onActivity { activity ->
            val decor = activity.window.decorView
            val listener = object : ViewTreeObserver.OnDrawListener {
                override fun onDraw() {
                    decor.post {
                        if (decor.viewTreeObserver.isAlive) decor.viewTreeObserver.removeOnDrawListener(this)
                        windowDrawn.countDown()
                    }
                }
            }
            decor.viewTreeObserver.addOnDrawListener(listener)
            decor.invalidate()
        }
        assertTrue("Replacement window did not draw after rotation", windowDrawn.await(10, TimeUnit.SECONDS))
        ui.waitForIdle()
    }

    @Test fun historyWaitsForRealEditorAndKeepsDraft() = softIme {
        val trace = CopyOnWriteArrayList<String>()
        com.cosmicpickle.citychain.ui.completion.CompletionHandoffTrace.sink = { trace.add(it) }
        try {
            for (landscape in listOf(false, true)) withGame(Difficulty.Hard) { scenario, model, _ ->
                rotateAndAwaitDraw(scenario, landscape)
                val editor = ui.onNodeWithTag("city-input")
                editor.performClick()
                editor.performTextInput("Аба")
                ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=true") }
                trace.clear()
                // The fixture uses synthetic city IDs. Gesture routing is covered separately.
                scenario.onActivity { model.coordinator.historyLinks.select("https://www.geonames.org/123/") }
                ui.waitUntil(10000) { trace.any { " visible id=history-" in it } }
                val panel = ui.onNodeWithTag("history-link-dialog")
                panel.assertIsDisplayed()
                ui.waitForIdle()
                val events = trace.toList()
                val hide = events.indexOfFirst { "ime-hide-request" in it }
                val show = events.indexOfFirst { " visible id=history-" in it }
                assertTrue(events.toString(), hide >= 0 && show > hide)
                assertTrue(events.toString(), events.subList(hide, show).any {
                    "known=true visible=false bottom=0 animations=0 settled=true" in it
                })
                val layouts = events.filter { "prompt-layout tag=history-link " in it }
                assertTrue(events.toString(), events.indexOfFirst { it in layouts } > show)
                val bounds = layouts.map { it.substringAfter("bounds=") }.distinct()
                assertEquals(events.toString(), 1, bounds.size)
                android.util.Log.i("DialogHandoffTest", "History stable ${bounds.single()}")
                ui.onNodeWithTag("history-link-cancel").performScrollTo().performClick()
                ui.runOnIdle {
                    assertEquals("Аба", model.state.value.draft)
                    assertNull(model.coordinator.historyLinks.request.value)
                    assertEquals(1, trace.count { " visible id=history-" in it })
                }
            }
        } finally {
            com.cosmicpickle.citychain.ui.completion.CompletionHandoffTrace.sink = null
        }
    }

    @Test fun handoffFromRealEditorClosesImeBeforeAllKinds() = softIme {
        val trace = CopyOnWriteArrayList<String>()
        com.cosmicpickle.citychain.ui.completion.CompletionHandoffTrace.sink = { trace.add(it); android.util.Log.i("DialogHandoffTest", it) }
        val directory = File(instrumentation.targetContext.getExternalFilesDir(null), "dialog-handoff").apply { mkdirs() }
        fun capture(name: String) {
            File(directory, "$name.png").outputStream().use {
                instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        try {
            for (landscape in listOf(false, true)) for (kind in CompletionKind.entries) {
                withGame(if (kind == CompletionKind.LevelWin) Difficulty.Easy else Difficulty.Hard) { scenario, model, _ ->
                    rotateAndAwaitDraw(scenario, landscape)
                    if (kind == CompletionKind.FullWin) for (name in listOf("Аба", "Ана", "Аса")) submit(model, name)
                    ui.onNodeWithTag("city-input").performClick()
                    ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=true") }
                    ui.waitForIdle(); SystemClock.sleep(250) // Test capture only; no product delay.
                    trace.clear()
                    val label = "${kind.name}-${if (landscape) "landscape" else "portrait"}"
                    capture("$label-before")
                    when (kind) {
                        CompletionKind.Exit -> {
                            ui.onNodeWithContentDescription("В главное меню").performClick()
                        }
                        CompletionKind.LevelWin -> submit(model, "Аба")
                        CompletionKind.FullWin -> submit(model, "Ата")
                    }
                    ui.waitUntil(10000) { ui.onAllNodesWithTag("completion-dialog").fetchSemanticsNodes().size == 1 }
                    ui.waitForIdle()
                    assertEquals(kind, model.state.value.completion!!.kind)
                    ui.onNodeWithTag("record-name").assertIsNotFocused()
                    assertFalse(shell("dumpsys input_method").contains("mInputShown=true"))
                    val events = trace.toList()
                    val visible = events.indexOfFirst { " visible id=" in it }
                    assertTrue("Missing gate event: $events", visible >= 0)
                    val settled = events.take(visible).lastOrNull { "root-settled" in it }
                    assertNotNull("No settled root before show: $events", settled)
                    assertTrue(settled!!.contains("visible=false bottom=0 animations=0 settled=true"))
                    assertTrue(events.indexOfFirst { "dialog-layout" in it } > visible)
                    capture("$label-after")
                    File(directory, "$label-trace.txt").writeText(events.joinToString("\n"))
                    ui.onNodeWithTag("record-name").performClick()
                    ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=true") }
                    Espresso.pressBack()
                    ui.waitUntil(10000) { !shell("dumpsys input_method").contains("mInputShown=true") }
                    assertNotNull(model.state.value.completion)
                }
            }
        } finally {
            File(directory, "last-trace.txt").writeText(trace.joinToString("\n"))
            com.cosmicpickle.citychain.ui.completion.CompletionHandoffTrace.sink = null
        }
    }
    @Test fun emptyNameReturnsToMenuWithoutSaving() {
        val scores = Scores()
        withGame(scores = scores) { scenario, model, _ ->
            ui.onNodeWithContentDescription("В главное меню").performClick()
            waitState(model) { it.completion != null }
            ui.onNodeWithText("Выйти без сохранения").performClick()
            waitState(model) { it.canStart }
            assertEquals(0, scores.calls.get())
        }
    }

    @Test fun hardContinuationLeavesDurableSettingsAndFreshGameOnOriginalDifficulty() {
        val context = instrumentation.targetContext
        val directory = File(context.cacheDir, "completion-${UUID.randomUUID()}").also { it.mkdirs() }
        val file = File(directory, "settings.preferences_pb")
        val scoresFile = File(directory, "scores.sqlite")
        val firstJob = SupervisorJob()
        val secondJob = SupervisorJob()
        val database = HighScoresStorage.openDatabase(context, scoresFile)
        try {
            val settings = SettingsStorage.create(file, CoroutineScope(firstJob + Dispatchers.IO))
            runBlocking {
                settings.setLanguage(GameLanguage.Russian)
                settings.setDifficulty(Difficulty.Easy)
            }
            withGame(scores = RoomHighScoresRepository(database, configuredStarters), settings = settings) { _, model, _ ->
                submit(model, "Аба"); waitState(model) { it.completion?.kind == CompletionKind.LevelWin }
                ui.onNodeWithText("Продолжить").performClick(); waitState(model) { it.canSubmit }
                assertEquals(Difficulty.Hard, model.state.value.session!!.effectiveAiDifficulty)
                assertEquals(Difficulty.Easy, runBlocking { settings.read() }.difficulty)
                ui.onNodeWithContentDescription("В главное меню").performClick()
                waitState(model) { it.completion != null }
                ui.onNodeWithText("Выйти без сохранения").performClick(); waitState(model) { it.canStart }
            }
            runBlocking { firstJob.cancelAndJoin() }
            val fresh = SettingsStorage.create(file, CoroutineScope(secondJob + Dispatchers.IO))
            assertEquals(Difficulty.Easy, runBlocking { fresh.read() }.difficulty)
            withGame(scores = RoomHighScoresRepository(database, configuredStarters), settings = fresh) { _, model, _ ->
                assertEquals(Difficulty.Easy, model.state.value.session!!.effectiveAiDifficulty)
                assertFalse(model.state.value.session!!.continuedAfterVictory)
            }
        } finally {
            runBlocking { firstJob.cancelAndJoin(); secondJob.cancelAndJoin() }
            database.close()
            check(directory.canonicalPath.startsWith(context.cacheDir.canonicalPath + File.separator))
            directory.deleteRecursively()
        }
    }
}
