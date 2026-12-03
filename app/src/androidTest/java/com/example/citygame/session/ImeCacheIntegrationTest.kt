package com.example.citygame.session

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.citygame.data.settings.*
import com.example.citygame.domain.model.Difficulty
import com.example.citygame.domain.model.GameLanguage
import com.example.citygame.ui.game.ImeScenario
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID

/** Real shared settings owner through MainActivity/AppRoot/GameScreen; no user preferences or records. */
class ImeCacheIntegrationTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
        .bufferedReader().use { it.readText().trim() }
    private data class LayoutSample(val height: Int, val scrollable: Boolean, val scoreVisible: Boolean) {
        val openScenario get() = when {
            scrollable -> ImeScenario.C
            scoreVisible -> ImeScenario.A
            else -> ImeScenario.B
        }
    }

    private fun sampleLayout(): LayoutSample {
        val body = ui.onNodeWithTag("game-body").fetchSemanticsNode()
        val scroll = body.config[SemanticsProperties.VerticalScrollAxisRange]
        return LayoutSample(ui.onNodeWithTag("game-viewport").fetchSemanticsNode().boundsInRoot.height.toInt(),
            scroll.maxValue() > 0f, ui.onNodeWithTag("game-score").isDisplayed())
    }

    private fun awaitKeyboard(visible: Boolean) {
        ui.waitUntil(10_000) { shell("dumpsys input_method").contains("mInputShown=true") == visible }
    }

    private fun awaitLayout(matches: (LayoutSample) -> Boolean): LayoutSample {
        var last = sampleLayout()
        var since = SystemClock.uptimeMillis()
        ui.waitUntil(10_000) {
            val current = sampleLayout()
            val now = SystemClock.uptimeMillis()
            val ready = matches(current)
            if (current != last || !ready) since = now
            last = current
            ready && now - since >= 250
        }
        return last
    }

    @Test fun acceptedImeBaseSurvivesReopenWithoutInvalidatingGameOrDifficulty() {
        val directory = File(instrumentation.targetContext.cacheDir, "ime-cache-${UUID.randomUUID()}")
        val file = File(directory, "last_game_settings.preferences_pb")
        val jobs = mutableListOf<Job>()
        val workers = mutableListOf<TrackedWorker>()
        fun owner(): SharedSettingsRepository {
            val job = SupervisorJob().also(jobs::add)
            return SettingsStorage.create(file, CoroutineScope(job + Dispatchers.IO))
        }
        fun factory(settings: SharedSettingsRepository) = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                val worker = TrackedWorker().also(workers::add)
                @Suppress("UNCHECKED_CAST")
                return GameViewModel(settings) { GameCoordinator(it, settings, TestScores, InputRuntimeFactory(), worker) } as T
            }
        }
        val previous = shell("settings get secure show_ime_with_hard_keyboard")
        try {
            shell("settings put secure show_ime_with_hard_keyboard 1")
            val first = owner()
            runBlocking {
                first.setLanguage(GameLanguage.Russian)
                first.setDifficulty(Difficulty.Hard)
            }
            val seededBase = 1000
            // The on-device window is available only after the first closed measurement.
            ui.waitUntil(10000) { !first.imeCache.value.pending }
            MenuTestHost.factory = factory(first)
            lateinit var closedBounds: androidx.compose.ui.geometry.Rect
            var expectedBase = seededBase
            ActivityScenario.launch(MenuTestHost::class.java).use { scenario ->
                lateinit var model: GameViewModel
                scenario.onActivity { model = it.model }
                ui.waitUntil(20000) { model.state.value.canStart }
                ui.onNodeWithText("Старт").performClick()
                ui.waitUntil(20000) { model.state.value.canSubmit }
                ui.mainClock.advanceTimeBy(600); ui.waitForIdle(); SystemClock.sleep(500)
                val token = model.state.value.actionToken
                val session = model.state.value.session
                val closed = awaitLayout { it.height > 0 }
                val window = PortraitWindow(ui.onNodeWithTag("game-body").fetchSemanticsNode().size.width,
                    closed.height, instrumentation.targetContext.resources.displayMetrics.densityDpi)
                // Some keyboards first report their previous landscape height on first show.
                // Establish the portrait keyboard configuration before seeding the cache under test.
                ui.onNodeWithTag("city-input").performClick()
                awaitKeyboard(true)
                awaitLayout { it.height < closed.height }
                shell("input keyevent KEYCODE_BACK")
                awaitKeyboard(false)
                awaitLayout { it.height == closed.height }
                ui.waitUntil(10000) { !first.imeCache.value.pending }
                first.observePortraitLayout(seededBase, seededBase, null, window)
                ui.waitForIdle()
                ui.onNodeWithTag("city-input").performClick()
                awaitKeyboard(true)
                val opened = awaitLayout { it.height < closed.height }
                assertEquals(opened.scoreVisible, ui.onNodeWithTag("score-booster").isDisplayed())
                expectedBase = if (opened.openScenario == ImeScenario.A) minOf(opened.height, seededBase) else seededBase
                ui.waitUntil(10000) { first.imeCache.value.let { !it.pending && it.heights.imeAvailableHeightPx == opened.height } }
                val observed = first.imeCache.value.heights
                assertEquals("scenario=${opened.openScenario} layout=$opened seededBase=$seededBase cache=$observed",
                    ImeLayoutCache(opened.height, expectedBase), observed)
                assertEquals(token, model.state.value.actionToken); assertSame(session, model.state.value.session)
                shell("input keyevent KEYCODE_BACK")
                awaitKeyboard(false)
                awaitLayout { it.height == closed.height }
                closedBounds = ui.onNodeWithTag("city-input").fetchSemanticsNode().boundsInRoot
                ui.onNodeWithContentDescription("В главное меню").performClick()
                ui.waitUntil(10000) { model.state.value.completion != null }
                val before = first.imeCache.value.heights
                ui.onNodeWithTag("record-name").performClick()
                awaitKeyboard(true)
                assertEquals(before, first.imeCache.value.heights)
                ui.onNodeWithText("Отмена").performClick()
                ui.waitUntil(10000) { model.state.value.completion == null }
            }
            workers.forEach { it.awaitClosed() }; workers.clear()
            val expectedHeights = ImeLayoutCache(500, expectedBase)
            fun assertCompletedCache(stage: String, settings: SharedSettingsRepository) {
                val state = runBlocking {
                    withTimeoutOrNull(10_000) {
                        settings.imeCache.first { it.error != null || (it.ready && !it.pending) }
                    }
                } ?: throw AssertionError("$stage timed out: expected=$expectedHeights state=${settings.imeCache.value}")
                val details = "$stage expected=$expectedHeights state=$state"
                assertNull(details, state.error)
                assertEquals(details, expectedHeights, state.heights)
            }
            first.observeImeHeight(500, null)
            assertCompletedCache("write", first)
            runBlocking { jobs.last().cancelAndJoin() }
            val fresh = owner()
            assertEquals(Difficulty.Hard, runBlocking { fresh.read() }.difficulty)
            assertCompletedCache("reload", fresh)
            MenuTestHost.factory = factory(fresh)
            ActivityScenario.launch(MenuTestHost::class.java).use { scenario ->
                lateinit var model: GameViewModel
                scenario.onActivity { model = it.model }
                ui.waitUntil(20000) { model.state.value.canStart }
                ui.onNodeWithText("Старт").performClick()
                ui.waitUntil(20000) { model.state.value.canSubmit }
                ui.mainClock.advanceTimeBy(600); ui.waitForIdle(); SystemClock.sleep(500)
                awaitLayout { it.height > 0 }
                assertEquals(closedBounds, ui.onNodeWithTag("city-input").fetchSemanticsNode().boundsInRoot)
                assertEquals(Difficulty.Hard, model.state.value.session!!.config.difficulty)
            }
        } finally {
            MenuTestHost.factory = null
            workers.forEach { it.awaitClosed() }
            runBlocking { jobs.forEach { it.cancelAndJoin() } }
            shell(if (previous == "null") "settings delete secure show_ime_with_hard_keyboard" else "settings put secure show_ime_with_hard_keyboard $previous")
            check(directory.canonicalPath.startsWith(instrumentation.targetContext.cacheDir.canonicalPath + File.separator))
            directory.deleteRecursively()
        }
    }
}
