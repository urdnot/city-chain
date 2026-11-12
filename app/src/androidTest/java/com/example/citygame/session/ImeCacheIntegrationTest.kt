package com.example.citygame.session

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.citygame.data.settings.*
import com.example.citygame.domain.model.Difficulty
import kotlinx.coroutines.*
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
    @Test fun latestAReopensAfterBAndCWithoutInvalidatingGameOrDifficulty() {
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
            runBlocking { first.read(); first.setDifficulty(Difficulty.Hard) }
            // Controlled successful A, then genuine keyboard B through the production screen.
            first.observeImeHeight(1000, 1000)
            ui.waitUntil(10000) { !first.imeCache.value.pending }
            MenuTestHost.factory = factory(first)
            var initialBounds: androidx.compose.ui.geometry.Rect? = null
            ActivityScenario.launch(MenuTestHost::class.java).use { scenario ->
                lateinit var model: GameViewModel
                scenario.onActivity { model = it.model }
                ui.waitUntil(20000) { model.state.value.canStart }
                ui.onNodeWithText("Старт").performClick()
                ui.waitUntil(20000) { model.state.value.canSubmit }
                ui.mainClock.advanceTimeBy(600); ui.waitForIdle(); SystemClock.sleep(500)
                initialBounds = ui.onNodeWithTag("city-input").fetchSemanticsNode().boundsInRoot
                val token = model.state.value.actionToken
                val session = model.state.value.session
                ui.onNodeWithTag("city-input").performClick()
                ui.waitUntil(10000) { first.imeCache.value.heights.imeAvailableHeightPx.let { it != null && it < 1000 } && !first.imeCache.value.pending }
                assertEquals(1000, first.imeCache.value.heights.baseAvailableHeightPx)
                assertEquals(token, model.state.value.actionToken); assertSame(session, model.state.value.session)
                ui.onNodeWithContentDescription("В главное меню").performClick()
                ui.waitUntil(10000) { model.state.value.completion != null }
                val before = first.imeCache.value.heights
                ui.onNodeWithTag("record-name").performClick(); SystemClock.sleep(600)
                assertEquals(before, first.imeCache.value.heights)
                ui.onNodeWithText("Отмена").performClick()
                ui.waitUntil(10000) { model.state.value.completion == null }
            }
            workers.forEach { it.awaitClosed() }; workers.clear()
            first.observeImeHeight(500, null)
            ui.waitUntil(10000) { !first.imeCache.value.pending }
            runBlocking { jobs.last().cancelAndJoin() }
            val fresh = owner()
            assertEquals(Difficulty.Hard, runBlocking { fresh.read() }.difficulty)
            assertEquals(ImeLayoutCache(500, 1000), fresh.imeCache.value.heights)
            MenuTestHost.factory = factory(fresh)
            ActivityScenario.launch(MenuTestHost::class.java).use { scenario ->
                lateinit var model: GameViewModel
                scenario.onActivity { model = it.model }
                ui.waitUntil(20000) { model.state.value.canStart }
                ui.onNodeWithText("Старт").performClick()
                ui.waitUntil(20000) { model.state.value.canSubmit }
                ui.mainClock.advanceTimeBy(600); ui.waitForIdle(); SystemClock.sleep(500)
                assertEquals(initialBounds, ui.onNodeWithTag("city-input").fetchSemanticsNode().boundsInRoot)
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
