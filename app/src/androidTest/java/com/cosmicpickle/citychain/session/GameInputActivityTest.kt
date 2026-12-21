package com.cosmicpickle.citychain.session

import com.cosmicpickle.citychain.domain.ai.testScoreTargets
import android.view.Choreographer
import android.view.View
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.*
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.data.settings.LastGameSettings
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.data.settings.MemoryAppearanceSettings
import com.cosmicpickle.citychain.data.settings.PortraitWindow
import com.cosmicpickle.citychain.ui.game.ImeScenario
import com.cosmicpickle.citychain.data.settings.ImeLayoutCachePort
import com.cosmicpickle.citychain.data.settings.MemoryImeLayoutCache
import com.cosmicpickle.citychain.data.statistics.ChainStatistics
import com.cosmicpickle.citychain.data.statistics.Milestones
import com.cosmicpickle.citychain.domain.ai.RandomSource
import com.cosmicpickle.citychain.domain.catalog.*
import com.cosmicpickle.citychain.domain.engine.*
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.search.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicBoolean

internal class InputRuntimeFactory(
    private val actionRewards: ActionRewards? = null,
    private val startingTextHints: Int = 0,
    private val hintCostPoints: Int = 0,
    private val toolbarScenario: Boolean = false,
) : GameRuntimeFactory {
    val commands = CopyOnWriteArrayList<EngineCommand>()
    val closes = AtomicInteger()
    val opens = AtomicInteger()
    val reads = AtomicInteger()
    var before: (EngineCommand) -> Unit = {}
    var beforeRank: () -> Unit = {}
    override fun open(settings: LastGameSettings, cancellation: OperationCancellation): GameRuntime {
        opens.incrementAndGet()
        fun city(id: String, name: String, aliases: List<String> = emptyList()) = City(id, mapOf(GameLanguage.Russian to CityNames(name, aliases)))
        val opening = if (toolbarScenario) "Сан-Фернандо-дель-Валье-де-Катамарка" else "Москва"
        val toolbarCities = if (toolbarScenario) {
            ('а'..'я').map { letter -> city("change-$letter", "${letter.uppercaseChar()}миргород") } +
                city("long-reply", "Долина-Сан-Фернандо-дель-Валье-де-Катамарка")
        } else emptyList()
        val initialStock = if (toolbarScenario) ActionStock(textHint = 1, changeLetter = 4, joker = 1)
            else ActionStock(textHint = startingTextHints)
        val cities = listOf(city("s", opening), city("one", "Анапа"), city("two", "Анапа"), city("a", "Астрахань", listOf("Астрахан")),
            city("af", "Афины"), city("n", "Нью-Йорк"), city("k", "Казань"), city("wrong-letter", "Бнапо")) +
            toolbarCities + if (actionRewards != null) listOf(city("nal", "Нальчик"), city("kos", "Кострома")) else emptyList()
        val data = cities.map { AICandidate(it, CityGameplayData(it.id, settings.language, 1,
            when (it.id) { "wrong-letter" -> 1.0; "two" -> 0.9; else -> 0.7 })) }
        val memory = InMemoryAICitiesStore(data, "fixture")
        val ai = object : AICitiesStore by memory {
            override fun visitCandidates(query: AICandidateQuery, consume: (AICandidate) -> Unit) {
                memory.visitCandidates(query) { if (query.requiredFirstLetter != null || it.cityId == "s") consume(it) }
            }
        }
        fun newEngine() = GameEngine(testScoreTargets, InMemoryPlayerCitiesLookup(cities, "fixture"), memory, ai, RandomSource { 0.99 },
            "rules", com.cosmicpickle.citychain.domain.language.GameLanguageProfiles.russian.copy(rulesVersion = "rules"),
            actionRewards ?: ActionRewards().takeIf { initialStock != ActionStock() })
        var engine = newEngine()
        return object : GameRuntime {
            override val config = SessionConfig(settings.language, settings.difficulty, "rules", "fixture", hintCostPoints = hintCostPoints)
            override fun restore(saved: SessionCheckpoint, cancellation: OperationCancellation): GameSession {
                cancellation.throwIfCancelled()
                return engine.restore(saved)
            }
            override fun execute(command: EngineCommand, cancellation: OperationCancellation): EngineResult {
                commands.add(command); before(command); cancellation.throwIfCancelled()
                val result = engine.execute(command)
                if (initialStock == ActionStock() || command !is EngineCommand.Start || result !is EngineResult.Applied) return result
                val checkpoint = SessionCheckpoint.from(result.snapshot)
                engine = newEngine()
                return EngineResult.AlreadyApplied(engine.restore(checkpoint.copy(
                    actions = checkpoint.actions.copy(stock = initialStock),
                )))
            }
            override fun readGameplay(cityIds: List<String>, cancellation: OperationCancellation): List<CityGameplayData> {
                reads.incrementAndGet(); beforeRank(); cancellation.throwIfCancelled()
                return cityIds.map { id -> data.single { it.cityId == id }.data }
            }
            override fun close() { closes.incrementAndGet() }
        }
    }
}

class GameInputActivityTest {
    @get:Rule val ui = createEmptyComposeRule()
    private class Factory(val runtime: InputRuntimeFactory, val cache: ImeLayoutCachePort = MemoryImeLayoutCache(),
        private val statistics: ChainStatistics? = null) : ViewModelProvider.Factory {
        val workers = mutableListOf<TrackedWorker>()
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val worker = TrackedWorker().also { workers.add(it) }
            @Suppress("UNCHECKED_CAST")
            return GameViewModel(cache, MemoryAppearanceSettings(AppThemeMode.Light)) {
                GameCoordinator(it, TestSettings, TestScores, runtime, worker, statistics = statistics)
            } as T
        }
    }
    private fun waitState(model: GameViewModel, predicate: (AppSessionState) -> Boolean) {
        ui.waitUntil(20000) { predicate(model.state.value) }; ui.waitForIdle()
    }
    private fun withGame(runtime: InputRuntimeFactory = InputRuntimeFactory(), cache: ImeLayoutCachePort = MemoryImeLayoutCache(),
        statistics: ChainStatistics? = null, action: (ActivityScenario<MenuTestHost>, GameViewModel) -> Unit) {
        val factory = Factory(runtime, cache, statistics); MenuTestHost.factory = factory
        try {
            ActivityScenario.launch(MenuTestHost::class.java).use { scenario ->
                lateinit var model: GameViewModel
                scenario.onActivity { model = it.model }
                waitState(model) { it.canStart }; ui.onNodeWithText("Новая игра").performClick()
                waitState(model) { it.canSubmit }
                action(scenario, model)
            }
        } finally { MenuTestHost.factory = null; factory.workers.forEach { it.awaitClosed() } }
    }
    private fun enter(model: GameViewModel, text: String) {
        ui.onNodeWithTag("city-input").performTextReplacement(text)
        waitState(model) { it.draft == text && it.canSubmit }
    }

    private fun requestTextHint(model: GameViewModel) {
        tapAction(GameAction.TextHint)
        waitState(model) { it.canSubmit && it.game.hint != null }
    }

    private fun tapAction(action: GameAction) {
        val control = ui.onNodeWithTag("game-action-${action.name}")
        control.performScrollTo()
        val score = ui.onAllNodesWithTag("game-score", useUnmergedTree = true).fetchSemanticsNodes().singleOrNull()
        val target = control.fetchSemanticsNode().boundsInRoot
        if (score?.boundsInRoot?.overlaps(target) == true) {
            // Compose's scroll-to only accounts for the viewport. The pinned score can cover a cell inside it.
            val overlap = score.boundsInRoot.bottom - target.top
            ui.onNode(hasScrollAction() and (hasTestTag("game-body") or hasTestTag("landscape-game-body")))
                .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -overlap) }
        }
        ui.waitUntil(5000) { control.isDisplayed() }
        control.assertIsEnabled().performClick()
    }

    @Test fun liveActionsEarnSpendAndPreserveTheCityCount() {
        // Bring each threshold within one correct answer while using the production screen and coordinator.
        val reward = ActionReward(1, 1)
        val runtime = InputRuntimeFactory(ActionRewards(reward, reward, reward, reward))
        val lengths = MutableStateFlow(emptyList<Int>())
        val statistics = object : ChainStatistics {
            override fun history() = lengths
            override val countries = MutableStateFlow(emptyMap<String, Long>())
            override val milestones = MutableStateFlow(Milestones())
            override suspend fun append(sessionId: String, length: Int, countries: Map<String, Int>, records: Milestones) {
                lengths.value += length
            }
        }
        withGame(runtime, statistics = statistics) { scenario, model ->
            fun session() = requireNotNull(model.state.value.session)
            fun action(action: GameAction) = ui.onNodeWithTag("game-action-${action.name}")
            GameAction.entries.forEach { action(it).assertIsNotEnabled() }
            enter(model, "Астрахань")
            send()
            waitState(model) { it.canSubmit && it.session?.history?.moves?.size == 3 }
            assertEquals(ActionStock(1, 1, 1, 1), session().actions.stock)
            val score = session().humanScore

            enter(model, "Казан")
            send()
            waitState(model) { it.canSubmit && it.game.message is GameMessage.Rejected }
            assertTrue(runtime.commands.filterIsInstance<EngineCommand.Submit>().last().exactOnly)
            assertNull(model.state.value.game.hint)
            assertEquals('к', session().requiredFirstLetter)
            val revision = session().revision
            tapAction(GameAction.TextHint)
            waitState(model) { it.canSubmit && it.session!!.revision > revision }
            assertEquals("Казань", model.state.value.game.hint?.playedName)
            ui.onNodeWithTag("game-hint").performScrollTo().performClick()
            waitState(model) { it.canSubmit && it.draft == "Казань" }
            assertEquals(0, session().actions.stock.textHint)
            assertEquals(3, session().history.moves.size)
            assertEquals(score, session().humanScore)

            tapAction(GameAction.Skip)
            waitState(model) { it.canSubmit && it.session?.history?.moves?.size == 4 }
            assertEquals(0, session().actions.stock.skip)
            assertEquals(score, session().humanScore)
            assertEquals(Player.App, session().history.moves.last().player)

            tapAction(GameAction.ChangeLetter)
            waitState(model) { it.game.letterDialog }
            val letters = session().actions.letters
            Espresso.pressBack()
            waitState(model) { !it.game.letterDialog }
            assertEquals(1, session().actions.stock.changeLetter)
            tapAction(GameAction.ChangeLetter)
            waitState(model) { it.game.letterDialog }
            assertEquals(letters, session().actions.letters)
            ui.onNodeWithTag("action-letter-0").performClick()
            waitState(model) { it.canSubmit && it.session?.requiredFirstLetter == letters.first() }
            assertEquals(0, session().actions.stock.changeLetter)

            tapAction(GameAction.Joker)
            waitState(model) { it.canSubmit && it.session?.actions?.jokerActive == true }
            assertEquals(0, session().actions.stock.joker)
            assertEquals(4, session().history.moves.size)
            scenario.onActivity { it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            ui.waitUntil(10000) { ui.onAllNodesWithTag("landscape-game-body").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag("city-input").assertContentDescriptionContains("Город на любую букву")
            ui.onNodeWithTag("pause-toggle").performClick()
            waitState(model) { it.paused }
            ui.onNodeWithTag("pause-toggle").performClick()
            waitState(model) { it.canSubmit && it.session?.actions?.jokerActive == true }
            enter(model, "Афины")
            send()
            waitState(model) { it.canSubmit && it.session?.history?.moves?.size == 6 }
            assertFalse(session().actions.jokerActive)
            assertTrue(session().humanScore > score)

            ui.onNodeWithTag("city-hint").performScrollTo().performClick()
            waitState(model) { it.canSubmit && it.session?.paidHint != null }
            assertTrue(runtime.commands.any { it is EngineCommand.RequestCityHint })
            assertEquals(1, session().actions.stock.textHint)
            model.coordinator.requestExit()
            waitState(model) { it.completion != null }
            ui.onNodeWithTag("completion-confirm").performScrollTo().performClick()
            waitState(model) { it.route == SessionRoute.Menu }
            assertEquals(listOf(6), lengths.value)
        }
    }
    private fun russianMessage(id: Int) = com.cosmicpickle.citychain.ui.localization.GameStrings(
        InstrumentationRegistry.getInstrumentation().targetContext, GameLanguage.Russian
    ).text(id)

    private fun send() {
        val button = ui.onNodeWithContentDescription("Подтвердить город")
        var previous: androidx.compose.ui.geometry.Rect? = null
        var since = SystemClock.uptimeMillis()
        // A real touch must target the presented button after its entrance/IME motion.
        ui.waitUntil(10000) {
            val bounds = button.fetchSemanticsNode().boundsInRoot
            if (bounds != previous) { previous = bounds; since = SystemClock.uptimeMillis() }
            bounds.height > 0 && SystemClock.uptimeMillis() - since >= 150
        }
        button.performClick()
    }

    private class ImeFrames(private val root: View) : Choreographer.FrameCallback {
        val shown = AtomicBoolean()
        val recording = AtomicBoolean()
        val hidden = AtomicBoolean()
        val frames = AtomicInteger()
        private val choreographer = Choreographer.getInstance()
        fun start() = choreographer.postFrameCallback(this)
        fun stop() = choreographer.removeFrameCallback(this)
        override fun doFrame(frameTimeNanos: Long) {
            val visible = ViewCompat.getRootWindowInsets(root)?.isVisible(WindowInsetsCompat.Type.ime()) == true
            shown.set(visible)
            if (recording.get() && !visible) hidden.set(true)
            frames.incrementAndGet(); choreographer.postFrameCallback(this)
        }
    }
    private fun frames(probe: ImeFrames) {
        val target = probe.frames.get() + 4
        ui.waitUntil(10000) { probe.frames.get() >= target }
    }
    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText().trim() }
    private fun withSoftIme(action: () -> Unit) {
        val previous = shell("settings get secure show_ime_with_hard_keyboard")
        check(previous == "null" || previous.toIntOrNull() != null)
        try { shell("settings put secure show_ime_with_hard_keyboard 1"); action() }
        finally {
            shell(if (previous == "null") "settings delete secure show_ime_with_hard_keyboard" else "settings put secure show_ime_with_hard_keyboard $previous")
            assertEquals(previous, shell("settings get secure show_ime_with_hard_keyboard"))
        }
    }

    @Test fun historyManualPositionSurvivesActivityRecreationAndNextHumanMoveScrolls() {
        val runtime = InputRuntimeFactory()
        withGame(runtime) { scenario, model ->
            enter(model, "Астрахан"); send()
            waitState(model) { it.session!!.history.moves.size == 3 && it.operation == OperationPhase.Idle }
            ui.onNodeWithTag("game-history").performScrollToIndex(0)
            scenario.recreate(); scenario.onActivity { assertSame(model, it.model) }
            ui.onNodeWithTag("move-0").assertIsDisplayed()
            enter(model, "Казань"); send()
            waitState(model) { it.session!!.history.moves.size == 4 && it.operation == OperationPhase.Idle }
            ui.onNodeWithTag("move-3").assertIsDisplayed()
            assertEquals(1, runtime.commands.count { it is EngineCommand.Start })
            assertEquals(2, runtime.commands.count { it is EngineCommand.Submit })
        }
    }

    private fun tryLockedInput() {
        // High-level text helpers refuse disabled nodes before dispatching the action.
        val field = ui.onNodeWithTag("city-input").assertIsNotEnabled()
        field.performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString("Запрещено")) }
        field.performSemanticsAction(SemanticsActions.OnImeAction) { it() }
        shell("input text blocked")
    }

    private fun buttonPixels(): Map<String, List<Int>> {
        ui.onNodeWithTag("city-submit").performScrollTo()
        ui.waitForIdle()
        SystemClock.sleep(450) // Let press feedback settle before sampling the icon and its background.
        val areas = listOf("city-hint", "city-submit").associateWith {
            ui.onNodeWithTag(if (it == "city-hint") "city-hint-frame" else it, true)
                .assertIsDisplayed().fetchSemanticsNode().boundsInWindow
        }
        val image = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        return try {
            areas.mapValues { (_, rect) ->
                // Exclude the transparent touch padding on the notebook background.
                val width = rect.width.toInt()
                val height = rect.height.toInt()
                IntArray(width * height).also {
                    image.getPixels(it, 0, width, rect.left.toInt(), rect.top.toInt(), width, height)
                }.toList()
            }
        } finally { image.recycle() }
    }

    private fun submitFill(evidence: String? = null): List<Int> {
        val button = ui.onNodeWithContentDescription("Подтвердить город").performScrollTo()
        ui.waitForIdle()
        val rect = button.assertIsDisplayed().fetchSemanticsNode().boundsInWindow
        val ins = InstrumentationRegistry.getInstrumentation()
        val screen = ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand("screencap -p"))
            .use { requireNotNull(android.graphics.BitmapFactory.decodeStream(it)) }
        return try {
            if (evidence != null && InstrumentationRegistry.getArguments().getString("captureSubmit") == "true") {
                java.io.File(ins.targetContext.getExternalFilesDir(null), "submit-$evidence.png").outputStream().use {
                    screen.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
            }
            // Sample both sides away from the triangle and rounded corners.
            listOf(.1f, .5f, .9f).flatMap { y ->
                listOf(.15f, .85f).map { x ->
                    screen.getPixel((rect.left + rect.width * x).toInt(), (rect.top + rect.height * y).toInt())
                }
            }
        } finally { screen.recycle() }
    }

    @Test fun submitFillTracksTurnAndTheme() {
        val runtime = InputRuntimeFactory()
        withGame(runtime) { _, model ->
            enter(model, "Астрахань")
            for (mode in AppThemeMode.entries) {
                if (model.theme.value != mode) ui.onNodeWithTag("theme-toggle").performClick()
                ui.waitUntil(5000) { model.theme.value == mode }
                ui.onNodeWithTag("city-submit").assertIsEnabled()
                ui.onNodeWithTag("game-action-Skip").assertIsNotEnabled()
                val samples = submitFill(mode.name)
                val expected = when (mode) {
                    AppThemeMode.Light -> List(3) { 0x434343 }
                    AppThemeMode.Dark -> List(3) { 0xE2DFDA }
                    AppThemeMode.Notebook -> listOf(0x4378A3, 0x305E89, 0x1C446F)
                }
                samples.forEachIndexed { i, pixel ->
                    for (shift in 0..16 step 8) {
                        val delta = ((pixel shr shift) and 255) - ((expected[i / 2] shr shift) and 255)
                        assertTrue("$mode sample $i was ${pixel.toUInt().toString(16)}", kotlin.math.abs(delta) <= 5)
                    }
                }
            }
            val active = submitFill()
            val submit = CountDownLatch(1)
            val ai = CountDownLatch(1)
            runtime.before = {
                when (it) {
                    is EngineCommand.Submit -> check(submit.await(30, TimeUnit.SECONDS))
                    is EngineCommand.MakeAiMove -> check(ai.await(30, TimeUnit.SECONDS))
                    else -> Unit
                }
            }
            try {
                ui.onNodeWithTag("city-input").performImeAction()
                waitState(model) { !it.canSubmit }
                ui.onNodeWithTag("city-submit").assertIsNotEnabled()
                assertEquals(active, submitFill())
                submit.countDown()
                waitState(model) { it.session!!.history.moves.size == 2 }
                ui.onNodeWithTag("city-submit").assertIsNotEnabled()
                val muted = submitFill("waiting")
                assertTrue(muted.all { android.graphics.Color.red(it) > 120 })
                ai.countDown()
                waitState(model) { it.canSubmit && it.session!!.history.moves.size == 3 }
                assertEquals(active, submitFill())
            } finally {
                submit.countDown()
                ai.countDown()
            }
        }
    }

    @Test fun paidLookupKeepsOutlineAndBulbWhileBlockingDuplicateRequests() {
        val runtime = InputRuntimeFactory()
        withGame(runtime) { _, model ->
            val release = CountDownLatch(1)
            runtime.before = { if (it is EngineCommand.RequestCityHint) check(release.await(20, TimeUnit.SECONDS)) }
            val bulb = ui.onNodeWithTag("city-hint")
            val before = buttonPixels().getValue("city-hint")
            try {
                bulb.performSemanticsAction(SemanticsActions.OnClick) { it() }
                waitState(model) { !it.canSubmit }
                bulb.assertIsNotEnabled()
                assertTrue("Hint changed during lookup", before == buttonPixels().getValue("city-hint"))
                bulb.performTouchInput { click(androidx.compose.ui.geometry.Offset(width / 24f, center.y)) }
            } finally { release.countDown() }
            waitState(model) { it.canSubmit && it.session!!.paidHint != null }
            assertEquals(1, runtime.commands.count { it is EngineCommand.RequestCityHint })
            assertTrue("Hint changed after lookup", before == buttonPixels().getValue("city-hint"))
        }
    }

    @Test fun correctionKeepsButtonsBrightAndEditorActive() = withSoftIme {
        for (mode in AppThemeMode.entries) {
            val runtime = InputRuntimeFactory(startingTextHints = 1)
            withGame(runtime) { scenario, model ->
                repeat(mode.ordinal) { ui.onNodeWithTag("theme-toggle").performClick(); ui.waitForIdle() }
                assertEquals(mode, model.theme.value)
                val field = ui.onNodeWithTag("city-input")
                lateinit var probe: ImeFrames
                scenario.onActivity { probe = ImeFrames(it.window.decorView).also { it.start() } }
                try {
                    field.performClick()
                    enter(model, "Анапо")
                    ui.waitUntil(10000) { probe.shown.get() }
                    probe.recording.set(true)
                    requestTextHint(model)
                    val before = buttonPixels()
                    val score = model.state.value.session!!.humanScore
                    ui.onNodeWithTag("game-hint").performScrollTo().assertIsDisplayed().performClick()
                    waitState(model) { it.canSubmit && it.draft == "Анапа" }
                    field.assertIsEnabled().assertIsFocused().assertTextContains("Анапа")
                    field.assert(SemanticsMatcher.expectValue(
                        androidx.compose.ui.semantics.SemanticsProperties.TextSelectionRange,
                        androidx.compose.ui.text.TextRange("Анапа".length)))
                    before.keys.forEach { ui.onNodeWithTag(it).assertIsEnabled() }
                    assertEquals(score, model.state.value.session!!.humanScore)
                    assertEquals(0, runtime.commands.count { it is EngineCommand.Submit })
                    assertFalse(runtime.commands.any { it is EngineCommand.RequestCityHint })
                    assertTrue("$mode colors changed after copying the suggestion", before == buttonPixels())
                    field.performImeAction()
                    waitState(model) { it.canSubmit && it.session!!.history.moves.size == 3 }
                    field.assertIsFocused()
                    assertTrue(probe.shown.get())
                    assertFalse(probe.hidden.get())
                } finally {
                    InstrumentationRegistry.getInstrumentation().runOnMainSync { probe.stop() }
                }
            }
        }
    }

    @Test fun validationTimingInPortraitWithClosedKeyboard() = validationTiming(landscape = false, keyboardOpen = false)
    @Test fun validationTimingInPortraitWithOpenKeyboard() = validationTiming(landscape = false, keyboardOpen = true)
    @Test fun validationTimingInLandscapeWithClosedKeyboard() = validationTiming(landscape = true, keyboardOpen = false)
    @Test fun validationTimingInLandscapeWithOpenKeyboard() = validationTiming(landscape = true, keyboardOpen = true)

    private fun validationTiming(landscape: Boolean, keyboardOpen: Boolean) = withSoftIme {
        val runtime = InputRuntimeFactory(startingTextHints = 1)
        withGame(runtime) { scenario, model ->
            scenario.onActivity {
                it.requestedOrientation = if (landscape) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                    else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            val body = if (landscape) "landscape-game-body" else "game-body"
            ui.waitUntil(15000) { ui.onAllNodesWithTag(body).fetchSemanticsNodes().isNotEmpty() }
            if (keyboardOpen) ui.openEditorIme("city-input", landscape)

            val waiting = russianMessage(com.cosmicpickle.citychain.R.string.wait)
            val action = ui.onNodeWithTag("game-action-TextHint")
            val input = ui.onNodeWithTag("city-input")
            val submit = ui.onNodeWithTag("city-submit")
            fun dimensions() = listOf("game-feedback", "game-input-row").map {
                ui.onNodeWithTag(it).fetchSemanticsNode().size
            }
            fun draft(value: String) {
                ui.runOnIdle { model.coordinator.changeDraft(value) }
                waitState(model) { it.draft == value && it.canSubmit }
            }

            draft("Абракадабра")
            val before = dimensions()
            submit.performSemanticsAction(SemanticsActions.OnClick)
            waitState(model) { it.canSubmit && it.game.message is GameMessage.Rejected }
            ui.onNodeWithText(waiting).assertDoesNotExist()
            action.assertIsEnabled()

            val release = CountDownLatch(1)
            try {
                runtime.before = { if (it is EngineCommand.Submit) check(release.await(15, TimeUnit.SECONDS)) }
                draft("Абракадабры")
                submit.performSemanticsAction(SemanticsActions.OnClick)
                waitState(model) { it.checkingCity }
                submit.assertIsNotEnabled()
                action.assertIsNotEnabled()
                input.assertIsNotEnabled()
                ui.waitUntil(7000) { ui.onAllNodesWithText(waiting).fetchSemanticsNodes().isNotEmpty() }
                assertEquals(before, dimensions())
                release.countDown()
                waitState(model) { it.canSubmit && it.game.message is GameMessage.Rejected }
                ui.onNodeWithText(waiting).assertDoesNotExist()
                submit.assertIsEnabled()
                action.assertIsEnabled()
                if (keyboardOpen) input.assertIsFocused()
                var imeVisible = false
                scenario.onActivity {
                    imeVisible = ViewCompat.getRootWindowInsets(it.window.decorView)
                        ?.isVisible(WindowInsetsCompat.Type.ime()) == true
                }
                assertEquals(keyboardOpen, imeVisible)
                assertEquals(2, runtime.commands.count { it is EngineCommand.Submit })
            } finally { release.countDown() }
        }
    }

    @Test fun quickRejectionThenAcceptedMoveKeepsEditorAvailableOnReturn() = withSoftIme {
        for (mode in listOf(AppThemeMode.Light, AppThemeMode.Dark)) {
            withGame { scenario, model ->
                if (model.theme.value != mode) {
                    ui.onNodeWithTag("theme-toggle").performClick()
                    ui.waitUntil(5000) { model.theme.value == mode }
                }
                assertEquals(mode, model.theme.value)
                val field = ui.onNodeWithTag("city-input")
                lateinit var probe: ImeFrames
                scenario.onActivity { probe = ImeFrames(it.window.decorView).also { it.start() } }
                try {
                    ui.openEditorIme("city-input", landscape = false)
                    enter(model, "Абракадабра")
                    ui.waitUntil(10000) { probe.shown.get() }
                    probe.recording.set(true)
                    send()
                    waitState(model) { it.canSubmit && it.game.message is GameMessage.Rejected }
                    field.assertIsEnabled().assertIsFocused().assertTextContains("Абракадабра")
                    ui.onNodeWithTag("city-hint").assertIsEnabled()
                    enter(model, "Астрахань")
                    field.performImeAction()
                    waitState(model) { it.canSubmit && it.session!!.history.moves.size == 3 }
                    field.assertIsEnabled().assertIsFocused()
                    ui.onNodeWithTag("city-hint").assertIsEnabled()
                    ui.onNodeWithTag("city-submit").assertIsEnabled()
                    assertTrue(probe.shown.get())
                    assertFalse(probe.hidden.get())
                } finally {
                    InstrumentationRegistry.getInstrumentation().runOnMainSync { probe.stop() }
                }
            }
        }
    }

    @Test fun openImeAndFocusSurviveExactRankingAndAiWithoutAcceptingBusyInput() = withSoftIme {
        for (imeSubmit in listOf(false, true)) {
            val runtime = InputRuntimeFactory()
            withGame(runtime) { scenario, model ->
                val rank = CountDownLatch(1); val ai = CountDownLatch(1)
                lateinit var probe: ImeFrames
                scenario.onActivity { probe = ImeFrames(it.window.decorView).also { it.start() } }
                try {
                    ui.onNodeWithTag("city-input").performClick(); enter(model, "Анапа")
                    ui.waitUntil(10000) { probe.shown.get() }; probe.recording.set(true)
                    runtime.beforeRank = { check(rank.await(20, TimeUnit.SECONDS)) }
                    runtime.before = { if (it is EngineCommand.MakeAiMove) check(ai.await(20, TimeUnit.SECONDS)) }
                    if (imeSubmit) ui.onNodeWithTag("city-input").performImeAction() else send()
                    waitState(model) { it.game.step == GameStep.Ranking }
                    frames(probe); ui.onNodeWithTag("city-input").assertIsFocused()
                    tryLockedInput()
                    ui.runOnIdle { assertEquals("Анапа", model.state.value.draft) }
                    assertEquals(1, runtime.commands.count { it is EngineCommand.Submit })
                    assertTrue(probe.shown.get()); assertFalse(probe.hidden.get())
                    assertEquals(1, model.state.value.session!!.history.moves.size)
                    rank.countDown()
                    waitState(model) { it.session!!.history.moves.size == 2 && it.operation == OperationPhase.Executing }
                    frames(probe); ui.onNodeWithTag("city-input").assertIsFocused()
                    tryLockedInput()
                    ui.runOnIdle { assertEquals("", model.state.value.draft) }
                    // Executing now includes the intentional AI-reply delay; wait for dispatch.
                    ui.waitUntil(5000) { runtime.commands.count { it is EngineCommand.MakeAiMove } == 1 }
                    assertEquals(1, runtime.commands.count { it is EngineCommand.MakeAiMove })
                    ai.countDown(); waitState(model) { it.session!!.history.moves.size == 3 && it.operation == OperationPhase.Idle }
                    frames(probe); assertTrue(probe.shown.get()); assertFalse(probe.hidden.get())
                    assertEquals(1, runtime.commands.count { it is EngineCommand.Submit })
                } finally {
                    rank.countDown(); ai.countDown()
                    InstrumentationRegistry.getInstrumentation().runOnMainSync { probe.stop() }
                }
            }
        }
    }

    @Test fun explicitlyHiddenImeStaysHiddenAfterHintSubmitAndLateAi() = withSoftIme {
        val runtime = InputRuntimeFactory(startingTextHints = 1)
        withGame(runtime) { scenario, model ->
            lateinit var probe: ImeFrames
            val ai = CountDownLatch(1)
            scenario.onActivity { probe = ImeFrames(it.window.decorView).also { it.start() } }
            try {
                frames(probe); assertFalse(probe.shown.get()) // A new game does not open IME.
                ui.onNodeWithTag("city-input").performClick(); enter(model, "Анапо")
                ui.waitUntil(10000) { probe.shown.get() }
                requestTextHint(model)
                Espresso.pressBack(); ui.waitUntil(10000) { !probe.shown.get() }
                ui.onNodeWithTag("game-hint").performClick(); waitState(model) { it.canSubmit && it.draft == "Анапа" }
                frames(probe); assertFalse(probe.shown.get())
                // Open it explicitly, submit, then hide while the reply is still blocked.
                ui.onNodeWithTag("city-input").performClick(); ui.waitUntil(10000) { probe.shown.get() }
                runtime.before = { if (it is EngineCommand.MakeAiMove) check(ai.await(20, TimeUnit.SECONDS)) }
                send(); waitState(model) { it.session!!.history.moves.size == 2 }
                Espresso.pressBack(); ui.waitUntil(10000) { !probe.shown.get() }
                ai.countDown(); waitState(model) { it.session!!.history.moves.size == 3 && it.operation == OperationPhase.Idle }
                frames(probe); assertFalse(probe.shown.get()); assertEquals(SessionRoute.Game, model.state.value.route)
                // A submission with an already hidden keyboard must not reopen it either.
                model.coordinator.changeDraft("Абракадабра"); waitState(model) { it.draft == "Абракадабра" }
                send(); waitState(model) { it.operation == OperationPhase.Idle && it.game.message is GameMessage.Rejected }
                frames(probe); assertFalse(probe.shown.get())
            } finally {
                ai.countDown(); InstrumentationRegistry.getInstrumentation().runOnMainSync { probe.stop() }
            }
        }
    }

    @Test fun landscapeToolbarAppliesLiveSuggestionAndSubmitsAfterLetterActions() = withSoftIme {
        val runtime = InputRuntimeFactory(toolbarScenario = true)
        val ins = InstrumentationRegistry.getInstrumentation()
        withGame(runtime) { scenario, model ->
            fun rotate(orientation: Int, expectedBody: String) {
                scenario.onActivity { it.requestedOrientation = orientation }
                ui.waitUntil(10000) { ui.onAllNodesWithTag(expectedBody).fetchSemanticsNodes().isNotEmpty() }
            }
            fun chooseLetter(): Char {
                tapAction(GameAction.ChangeLetter)
                waitState(model) { it.game.letterDialog }
                val letter = model.state.value.session!!.actions.letters.first()
                ui.onNodeWithTag("action-letter-0").performClick()
                waitState(model) { it.canSubmit && it.session!!.requiredFirstLetter == letter }
                return letter
            }
            fun capture(name: String) {
                val directory = java.io.File(ins.targetContext.getExternalFilesDir(null), "landscape-correction-integrated")
                    .apply { mkdirs() }
                ui.waitForIdle()
                SystemClock.sleep(400)
                ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand("screencap -p")).use { png ->
                    java.io.File(directory, "$name.png").outputStream().use { assertTrue(png.copyTo(it) > 0) }
                }
            }
            fun awaitSummary() = ui.waitUntil(10000) { ui.onNodeWithTag("landscape-summary").isDisplayed() }
            fun session() = model.state.value.session!!

            rotate(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, "landscape-game-body")
            chooseLetter()
            val letter = chooseLetter()
            ui.openEditorIme("city-input", landscape = true)
            awaitSummary()
            ui.onNodeWithTag("landscape-summary-action").assertContentDescriptionContains(letter.uppercaseChar().toString(), substring = true)
            ui.onNodeWithTag("landscape-summary-city").assertDoesNotExist()
            capture("change-letter")
            enter(model, "${letter.uppercaseChar()}миргород")
            ui.onNodeWithTag("city-submit").performScrollTo().performClick()
            waitState(model) { it.canSubmit && it.session!!.humanCorrectMoves == 1 }
            val score = session().humanScore
            assertTrue(score > 0)
            Espresso.pressBack()
            ui.waitUntil(10000) { ui.onNodeWithTag("app-bar-title").isDisplayed() }

            repeat(2) { chooseLetter() }
            tapAction(GameAction.Joker)
            waitState(model) { it.canSubmit && it.session!!.actions.jokerActive }
            ui.openEditorIme("city-input", landscape = true)
            awaitSummary()
            ui.onNodeWithTag("landscape-summary-action").assertContentDescriptionContains("Джокер", substring = true)
            capture("joker")
            enter(model, "Афин")
            requestTextHint(model)
            val turns = session().history.moves.size
            val submits = runtime.commands.count { it is EngineCommand.Submit }
            val hint = ui.onNode(hasTestTag("game-hint") and hasAnyAncestor(hasTestTag("landscape-summary")))
            hint.assertIsDisplayed().assertTextContains("Может, «Афины»?")
            capture("hint")
            hint.performClick()
            waitState(model) { it.canSubmit && it.draft == "Афины" }
            val editor = ui.onNodeWithTag("city-input").assertIsFocused().assertIsDisplayed()
            assertEquals(androidx.compose.ui.text.TextRange(5), editor.fetchSemanticsNode()
                .config[androidx.compose.ui.semantics.SemanticsProperties.TextSelectionRange])
            assertEquals(turns, session().history.moves.size)
            assertEquals(submits, runtime.commands.count { it is EngineCommand.Submit })
            capture("applied")
            ui.onNodeWithTag("city-submit").assertIsDisplayed().performClick()
            waitState(model) { it.canSubmit && it.session!!.humanCorrectMoves == 2 }
            assertFalse(session().actions.jokerActive)
            assertTrue(session().humanScore > score)
            capture("accepted")
            val active = session().sessionId
            rotate(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, "game-body")
            ui.onNodeWithTag("landscape-summary").assertDoesNotExist()
            assertEquals(active, session().sessionId)
        }
    }

    @Test fun landscapeRoundTripRetainsSessionAndDraftWithoutWritingPortraitCache() = withSoftIme {
        val ins = InstrumentationRegistry.getInstrumentation()
        val memory = MemoryImeLayoutCache()
        val cache = object : ImeLayoutCachePort by memory {
            var observations = 0
            override fun observePortraitLayout(heightPx: Int?, acceptedBaseHeightPx: Int?, scale: Float?, window: PortraitWindow?) {
                observations++
                memory.observePortraitLayout(heightPx, acceptedBaseHeightPx, scale, window)
            }
        }
        val runtime = InputRuntimeFactory(hintCostPoints =
            ins.targetContext.resources.getInteger(com.cosmicpickle.citychain.R.integer.city_hint_cost_points))
        withGame(runtime, cache) { scenario, model ->
            fun rotate(landscape: Boolean) {
                scenario.onActivity { it.requestedOrientation = if (landscape) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
                ui.waitUntil(10000) {
                    var ready = false
                    scenario.onActivity { ready = it.resources.configuration.orientation == if (landscape) android.content.res.Configuration.ORIENTATION_LANDSCAPE else android.content.res.Configuration.ORIENTATION_PORTRAIT }
                    ready
                }
                ins.waitForIdleSync(); SystemClock.sleep(500); ui.waitForIdle()
            }
            fun ime(): Boolean {
                var visible = false
                scenario.onActivity { visible = ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == true }
                return visible
            }
            fun capture(name: String) {
                ui.waitForIdle(); SystemClock.sleep(500)
                val dir = java.io.File(ins.targetContext.getExternalFilesDir(null), "landscape-overview-integrated").apply { mkdirs() }
                val screenshot = java.io.File(dir, "$name.png")
                ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand("screencap -p")).use { png ->
                    screenshot.outputStream().use { png.copyTo(it) }
                }
                val dimensions = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeFile(screenshot.path, dimensions)
                val shown = ime()
                scenario.onActivity { a ->
                    val c = a.resources.configuration
                    java.io.File(dir, "$name.json").writeText(org.json.JSONObject().put("api", android.os.Build.VERSION.SDK_INT)
                        .put("widthPx", dimensions.outWidth).put("heightPx", dimensions.outHeight).put("densityDpi", a.resources.displayMetrics.densityDpi)
                        .put("screenWidthDp", c.screenWidthDp).put("screenHeightDp", c.screenHeightDp).put("fontScale", c.fontScale)
                        .put("orientation", c.orientation).put("imeVisible", shown).put("host", "MainActivity/MenuTestHost")
                        .put("fixture", "InputRuntimeFactory").toString(2))
                }
            }
            rotate(false)
            enter(model, "Анапо")
            // Text injection can finish before the keyboard appears.
            ui.onNodeWithTag("city-input").performClick()
            ui.waitUntil(10000) { ime() }
            Espresso.pressBack()
            ui.waitUntil(10000) { !ime() }
            val session = model.state.value.session!!
            val commands = runtime.commands.toList()
            val closed = ui.awaitPortrait(scenario, "before rotation", false) { cache.imeCache.value }
            // Use a valid base distinct from the default two-thirds fallback.
            val seed = maxOf(closed.minimum, closed.height * 3 / 4).coerceAtMost(closed.height)
            memory.observePortraitLayout(seed, seed, closed.scale, closed.window)
            val pair = ui.awaitPortrait(scenario, "seeded", false) { cache.imeCache.value }.cache
            val observations = cache.observations
            capture("portrait")
            rotate(true)
            if (ime()) { Espresso.pressBack(); ui.waitUntil(10000) { !ime() }; ui.waitForIdle() }
            scenario.onActivity { assertSame(model, it.model) }
            assertSame(session, model.state.value.session)
            val h = ui.onNodeWithTag("game-history").fetchSemanticsNode().boundsInRoot
            val score = ui.onNodeWithTag("game-score").fetchSemanticsNode().boundsInRoot
            assertEquals(.4f * (h.width + score.width), h.width, 1f)
            assertEquals(h.top, score.top, 1f)
            ui.onNodeWithTag("game-actions-grid").assertExists()
            ui.onNodeWithTag("game-actions-carousel").assertDoesNotExist()
            capture("landscape-closed")
            ui.onNodeWithTag("city-input").performClick(); ui.waitUntil(10000) { ime() }
            ui.onNodeWithTag("city-input").assertIsDisplayed()
            capture("landscape-ime")
            assertEquals(pair, cache.imeCache.value); assertEquals(observations, cache.observations)
            Espresso.pressBack(); ui.waitUntil(10000) { !ime() }
            rotate(false)
            if (ime()) { Espresso.pressBack(); ui.waitUntil(10000) { !ime() }; ui.waitForIdle() }
            scenario.onActivity { assertSame(model, it.model) }
            assertSame(session, model.state.value.session)
            assertEquals("Анапо", model.state.value.draft)
            assertEquals(commands, runtime.commands.toList()); assertEquals(1, runtime.opens.get())
            // A portrait window may restore editor focus/IME during recreation. Its fresh
            // measurement is valid; only landscape observations must leave the cache intact.
            val restored = ui.awaitPortrait(scenario, "returned", false) { cache.imeCache.value }
            assertEquals(closed.window, restored.window)
            val previousBase = requireNotNull(restored.cache.baseFor(restored.window))
            ui.onNodeWithTag("city-input").performClick()
            ui.waitUntil(10000) { ime() }
            val opened = ui.awaitPortrait(scenario, "reopened", true) { cache.imeCache.value }
            val portraitPair = opened.cache.heights
            val expected = if (opened.mode == ImeScenario.A) minOf(previousBase, opened.height) else previousBase
            assertEquals(expected, opened.cache.baseFor(restored.window))
            Espresso.pressBack(); ui.waitUntil(10000) { !ime() }; ui.waitForIdle()
            assertEquals(portraitPair, cache.imeCache.value.heights)
            assertSame(session, model.state.value.session)
            assertEquals("Анапо", model.state.value.draft)
            assertEquals(commands, runtime.commands.toList())
            capture("portrait-return")
            rotate(true)
            ui.openEditorIme("city-input", landscape = true)
            val editor = ui.onNodeWithTag("city-input")
            editor.assertTextContains("Анапо")
            enter(model, "Анапа")
            ui.onNodeWithTag("city-submit").performScrollTo().performClick()
            waitState(model) { it.canSubmit && it.session!!.history.moves.size == 3 }
            val earned = model.state.value.session!!.humanScore
            assertTrue(earned > 0)
            fun renderedScore() = ui.onNodeWithTag("game-score", useUnmergedTree = true).fetchSemanticsNode()
                .config[androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo].current
            val beforeHint = renderedScore()
            assertTrue(beforeHint > 0f)
            assertTrue(ime())
            capture("landscape-score")
            ui.onNodeWithTag("city-hint").performScrollTo().performClick()
            waitState(model) { it.canSubmit && it.session!!.paidHint != null }
            val afterHint = model.state.value.session!!
            assertEquals((earned - afterHint.config.hintCostPoints).coerceAtLeast(0L), afterHint.humanScore)
            editor.assertTextContains(afterHint.paidHint!!.name).assertIsFocused()
            ui.waitUntil(5000) { renderedScore() < beforeHint }
            assertTrue(ime())
            capture("landscape-paid-hint")
        }
    }

    @Test fun emptyFeedbackSurvivesKeyboardThemeAndRotation() = withSoftIme {
        withGame { scenario, model ->
            val editor = ui.onNodeWithTag("city-input")
            enter(model, "Черновик")
            ui.onNodeWithContentDescription("Очистить город").performClick()
            waitState(model) { it.draft.isEmpty() && it.canSubmit }
            assertNull(model.state.value.game.message)
            send()
            waitState(model) { it.canSubmit && it.game.message is GameMessage.Rejected }
            val chosen = model.state.value.game.message as GameMessage.Rejected
            val expected = russianMessage(chosen.text)
            assertTrue(expected in listOf("Введи название города", "Назови город", "Напиши название города", "Какой город назовёшь?"))
            fun verify() {
                assertEquals(chosen, model.state.value.game.message)
                ui.onNodeWithTag("game-message").assertTextEquals(expected)
                ui.onNodeWithTag("game-action-Skip").assertIsNotEnabled()
                assertEquals(1, model.state.value.session!!.history.moves.size)
            }
            editor.performClick()
            ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=true") }
            verify()
            val theme = model.theme.value
            ui.onNodeWithTag("theme-toggle").performClick()
            ui.waitUntil(10000) { model.theme.value != theme }
            verify()
            Espresso.pressBack()
            ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=false") }
            for (orientation in listOf(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)) {
                val landscape = orientation == android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                scenario.onActivity { it.requestedOrientation = orientation }
                // Resources can already report the new orientation on the outgoing window.
                ui.waitUntil(10000) {
                    var ready = false
                    scenario.onActivity {
                        val view = it.window.decorView
                        ready = view.hasWindowFocus() && view.width > 0 && view.height > 0 &&
                            (view.width > view.height) == landscape
                    }
                    ready
                }
                val drawn = CountDownLatch(1)
                scenario.onActivity { activity ->
                    val decor = activity.window.decorView
                    decor.doOnPreDraw { decor.post { drawn.countDown() } }
                    decor.invalidate()
                }
                assertTrue("Rotated game window did not draw", drawn.await(10, TimeUnit.SECONDS))
                ui.waitForIdle()
                verify()
            }
        }
    }

    @Test fun hintTapRecreationAndImeSubmissionRequireSeparateAcceptance() = withSoftIme {
        val runtime = InputRuntimeFactory(startingTextHints = 1)
        withGame(runtime) { scenario, model ->
            scenario.onActivity { it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
            ui.openEditorIme("city-input", landscape = false)
            enter(model, "Анапо")
            requestTextHint(model)
            ui.onNodeWithText("Может, «Анапа»?").assertExists()
            assertEquals(1, model.state.value.session!!.history.moves.size)
            val hint = model.state.value.game.hint
            scenario.recreate(); scenario.onActivity { assertSame(model, it.model) }
            assertEquals(hint, model.state.value.game.hint)
            ui.onNodeWithTag("game-hint").performClick()
            waitState(model) { it.draft == "Анапа" && it.canSubmit }
            assertEquals(androidx.compose.ui.text.TextRange(5), ui.onNodeWithTag("city-input").fetchSemanticsNode()
                .config[androidx.compose.ui.semantics.SemanticsProperties.TextSelectionRange])
            val cursorRequest = model.state.value.game.cursorRequest
            assertEquals(1, model.state.value.session!!.history.moves.size)
            assertEquals(0L, model.state.value.session!!.humanScore)
            scenario.recreate(); scenario.onActivity { assertSame(model, it.model) }
            assertEquals(cursorRequest, model.state.value.game.cursorRequest)
            assertEquals(0, runtime.commands.count { it is EngineCommand.Confirm })
            ui.onNodeWithTag("city-input").performImeAction()
            waitState(model) { it.session!!.history.moves.size == 3 && it.operation == OperationPhase.Idle }
            assertEquals("two", model.state.value.session!!.history.moves[1].cityId)
            ui.onNodeWithTag("game-message").assertTextEquals(
                russianMessage((model.state.value.game.message as GameMessage.Praise).text))
            ui.onNodeWithTag("city-input").assertTextContains("")
            assertEquals(1, runtime.commands.count { it is EngineCommand.MakeAiMove })
        }
    }

    @Test fun editAndClearCancelHintAndAliasHistoryKeepsOriginalName() {
        withGame(InputRuntimeFactory(startingTextHints = 1)) { _, model ->
            enter(model, "Анапо")
            requestTextHint(model)
            ui.onNodeWithContentDescription("Очистить город").assertIsEnabled()
                .performSemanticsAction(SemanticsActions.OnClick)
            waitState(model) { it.canSubmit && it.draft.isEmpty() }
            assertNull(model.state.value.game.hint); assertEquals(0L, model.state.value.session!!.humanScore)
            enter(model, "Астрахан"); send()
            waitState(model) { it.session!!.history.moves.size == 3 && it.operation == OperationPhase.Idle }
            ui.onNodeWithTag("game-history").performScrollToIndex(1)
            ui.onNodeWithText("Астрахан").assertExists()
            assertEquals("Астрахан", model.state.value.session!!.history.moves[1].playedName)
        }
    }

    @Test fun rankAndAiWorkSurviveRecreationWithoutDuplicateSideEffects() {
        for (phase in listOf("rank", "ai")) {
            val runtime = InputRuntimeFactory()
            val entered = CountDownLatch(1); val release = CountDownLatch(1)
            fun block() { entered.countDown(); check(release.await(20, TimeUnit.SECONDS)) }
            try {
                withGame(runtime) { scenario, model ->
                    if (phase == "rank") runtime.beforeRank = { block() }
                    if (phase == "ai") runtime.before = { if (it is EngineCommand.MakeAiMove) block() }
                    enter(model, if (phase == "ai") "Астрахан" else "Анапа"); send()
                    assertTrue(entered.await(10, TimeUnit.SECONDS))
                    val snapshot = model.state.value.session
                    scenario.recreate(); scenario.onActivity { assertSame(model, it.model) }
                    assertSame(snapshot, model.state.value.session)
                    ui.onNodeWithContentDescription("Подтвердить город").assertIsNotEnabled()
                    release.countDown()
                    waitState(model) { it.operation == OperationPhase.Idle }
                    assertEquals(1, runtime.commands.count { it is EngineCommand.Submit })
                    assertEquals(1, runtime.opens.get())
                }
            } finally { release.countDown() }
            assertEquals(1, runtime.closes.get())
        }
    }

    @Test fun keyboardBackKeepsInputAvailableAndDoesNotExitGame() {
        withGame { scenario, model ->
            ui.onNodeWithTag("city-input").performClick()
            ui.onNodeWithTag("city-input").performTextInput("Анапо")
            waitState(model) { it.draft == "Анапо" }
            ui.onNodeWithContentDescription("Подтвердить город").assertIsDisplayed()
            Espresso.pressBack(); ui.waitForIdle()
            assertEquals(SessionRoute.Game, model.state.value.route)
            Espresso.pressBack(); ui.waitForIdle()
            assertEquals(SessionRoute.Game, model.state.value.route)
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            assertEquals(1, model.state.value.session!!.history.moves.size)
            waitState(model) { it.completion?.kind == CompletionKind.Exit }
            assertEquals(CompletionKind.Exit, model.state.value.completion!!.kind)
            ui.onNodeWithText("Отмена").performClick()
            waitState(model) { it.completion == null }
        }
    }

    @Test fun earlierCityStillRejectsRepeatAndErrorKeepsManualHistoryPosition() {
        withGame { _, model ->
            enter(model, "Астрахан"); send()
            waitState(model) { it.session!!.history.moves.size == 3 && it.operation == OperationPhase.Idle }
            val accepted = model.state.value.session!!
            // Wait until the reply leaves the animated overlay before setting the manual position.
            val lastInList = hasTestTag("move-2") and hasAnyAncestor(hasTestTag("game-history") and hasScrollToIndexAction())
            ui.waitUntil(10_000) { ui.onAllNodes(lastInList).fetchSemanticsNodes().size == 1 }
            ui.onNodeWithTag("game-history").performScrollTo().performScrollToIndex(0)
            ui.onNodeWithTag("move-0").assertIsDisplayed()
            ui.onNodeWithTag("move-1").assertIsDisplayed()
            // On compact screens the editor and history share an outer scroll container.
            // Only move that container after setting the history index once above.
            fun reject(text: String) {
                ui.onNodeWithTag("city-submit").performScrollTo()
                enter(model, text)
                send()
                waitState(model) { it.canSubmit && it.game.message is GameMessage.Rejected }
                ui.onNodeWithTag("game-history").performScrollTo()
            }
            reject("Москва")
            ui.onNodeWithTag("game-message").assertTextEquals(
                russianMessage((model.state.value.game.message as GameMessage.Rejected).text))
            assertSame(accepted, model.state.value.session)
            assertEquals(accepted.humanScore, model.state.value.session!!.humanScore)
            ui.onNodeWithTag("move-0").assertIsDisplayed()
            reject("Абракадабра")
            ui.onNodeWithTag("move-0").assertIsDisplayed()
        }
    }

    @Test fun clearDuringRankIgnoresLateResultAndFreshOwnerHasNoGame() {
        val runtime = InputRuntimeFactory()
        val factory = Factory(runtime)
        val entered = CountDownLatch(1); val release = CountDownLatch(1)
        MenuTestHost.factory = factory
        try {
            ActivityScenario.launch(MenuTestHost::class.java).use { scenario ->
                lateinit var original: GameViewModel
                scenario.onActivity { original = it.model }
                waitState(original) { it.canStart }; ui.onNodeWithText("Новая игра").performClick()
                waitState(original) { it.canSubmit }
                runtime.beforeRank = { entered.countDown(); check(release.await(20, TimeUnit.SECONDS)) }
                enter(original, "Анапа"); send(); assertTrue(entered.await(10, TimeUnit.SECONDS))
                val old = original.state.value
                scenario.close(); assertEquals(0, runtime.closes.get())
                release.countDown(); factory.workers.first().awaitClosed()
                assertSame(old.session, original.state.value.session)
                assertEquals(old.draft, original.state.value.draft)
                assertNull(original.state.value.game.hint)
                assertFalse(runtime.commands.any { it is EngineCommand.Confirm || it is EngineCommand.MakeAiMove })
                ActivityScenario.launch(MenuTestHost::class.java).use { freshScenario ->
                    lateinit var fresh: GameViewModel
                    freshScenario.onActivity { fresh = it.model }
                    waitState(fresh) { it.canStart }
                    assertNotSame(original, fresh); assertNull(fresh.state.value.session)
                    assertEquals("", fresh.state.value.draft); assertEquals(GamePresentation(), fresh.state.value.game)
                    assertEquals(1, runtime.opens.get())
                }
            }
        } finally { release.countDown(); MenuTestHost.factory = null; factory.workers.forEach { it.awaitClosed() } }
    }
}
