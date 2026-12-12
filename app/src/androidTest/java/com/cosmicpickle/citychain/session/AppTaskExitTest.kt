package com.cosmicpickle.citychain.session

import com.cosmicpickle.citychain.data.scores.configuredStarters
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.WindowManager
import android.view.ViewTreeObserver
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.MainActivity
import com.cosmicpickle.citychain.data.scores.*
import com.cosmicpickle.citychain.data.settings.*
import com.cosmicpickle.citychain.domain.engine.EngineCommand
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.domain.model.GameLanguage
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class AppTaskExitTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val ins get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = ins.targetContext
    private val manager get() = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager

    private class Factory(
        val settings: LastGameSettingsRepository = CompletionActivityTest.Settings(Difficulty.Hard),
        val scores: HighScoresRepository = CompletionActivityTest.Scores(),
        val runtime: CompletionActivityTest.Runtime = CompletionActivityTest.Runtime(),
    ) : ViewModelProvider.Factory {
        val workers = mutableListOf<TrackedWorker>()
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val worker = TrackedWorker().also { workers.add(it) }
            @Suppress("UNCHECKED_CAST")
            return GameViewModel(settings as? ImeLayoutCachePort ?: MemoryImeLayoutCache()) {
                GameCoordinator(it, settings, scores, runtime, worker)
            } as T
        }
    }

    private fun launchIntent(type: Class<out MainActivity>) = Intent(Intent.ACTION_MAIN)
        .setClass(context, type).addCategory(Intent.CATEGORY_LAUNCHER)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)

    @Suppress("DEPRECATION")
    private fun taskId(task: ActivityManager.AppTask): Int = task.taskInfo.let {
        if (Build.VERSION.SDK_INT >= 29) it.taskId else it.persistentId
    }
    private fun present(id: Int) = manager.appTasks.any { runCatching { taskId(it) == id }.getOrDefault(false) }
    private fun trace(message: String) {
        File(context.getExternalFilesDir(null), "task-exit.txt").appendText("${System.nanoTime()} $message\n")
    }
    private fun assertPresent(id: Int) {
        assertTrue("Expected task $id in appTasks during navigation", present(id))
        trace("task=$id present")
    }
    private fun ready(model: GameViewModel, predicate: (AppSessionState) -> Boolean = { it.canStart }) {
        ui.waitUntil(20000) { predicate(model.state.value) }
        ui.waitForIdle()
    }
    private fun dialog(model: GameViewModel) {
        ready(model) { it.completion != null }
        ui.waitUntil(10000) {
            ui.onAllNodesWithTag("completion-dialog").fetchSemanticsNodes().size == 1 &&
                ui.onNodeWithTag("record-name").isDisplayed()
        }
    }
    private fun start(model: GameViewModel) {
        ui.onNodeWithText("Новая игра").performClick()
        ready(model) { it.canSubmit }
    }
    private fun earnScore(model: GameViewModel) {
        // Establish focus through the placed touch target before the semantic text action.
        // RequestFocus from performTextReplacement alone can race the scroll parent's placement.
        ui.onNodeWithTag("city-input").performClick().performTextReplacement("Аба")
        ready(model) { it.draft == "Аба" }
        ui.onNodeWithContentDescription("Подтвердить город").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        ready(model) { it.canSubmit && it.session!!.humanScore > 0 }
    }
    private fun withHost(factory: Factory = Factory(), action: (ActivityScenario<MenuTestHost>, GameViewModel, Int) -> Unit) {
        MenuTestHost.factory = factory
        try {
            ActivityScenario.launch<MenuTestHost>(launchIntent(MenuTestHost::class.java)).use { scenario ->
                lateinit var model: GameViewModel
                var id = -1
                scenario.onActivity {
                    assertTrue(it.isTaskRoot)
                    it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    model = it.model; id = it.taskId
                }
                // A resumed new task is not necessarily the focused, drawn input window yet.
                // Compose's synthetic click must not race the task/window transition.
                ui.waitUntil(10000) {
                    var focused = false
                    scenario.onActivity { focused = it.hasWindowFocus() && it.window.decorView.isAttachedToWindow }
                    focused
                }
                val drawn = CountDownLatch(1)
                scenario.onActivity { activity ->
                    val decor = activity.window.decorView
                    decor.viewTreeObserver.addOnDrawListener(object : ViewTreeObserver.OnDrawListener {
                        override fun onDraw() {
                            decor.post {
                                if (decor.viewTreeObserver.isAlive) decor.viewTreeObserver.removeOnDrawListener(this)
                                drawn.countDown()
                            }
                        }
                    })
                    decor.invalidate()
                }
                assertTrue("New task window did not draw", drawn.await(10, TimeUnit.SECONDS))
                assertPresent(id)
                try { action(scenario, model, id) }
                finally {
                    // Only clean up our own task after all action/result assertions have run.
                    if (scenario.state != Lifecycle.State.DESTROYED) scenario.onActivity { it.finishAndRemoveTask() }
                    manager.appTasks.filter { taskId(it) == id }.forEach { it.finishAndRemoveTask() }
                }
            }
        } finally {
            MenuTestHost.factory = null
            factory.workers.forEach { it.awaitClosed() }
        }
    }

    @Test fun cancellationAndMenuTargetKeepTheTask() = withHost { _, model, id ->
        ready(model); start(model)
        val session = model.state.value.session
        ui.onNodeWithContentDescription("В главное меню").performClick(); dialog(model)
        ui.onNodeWithTag("completion-dismiss").performClick()
        ready(model) { it.completion == null && it.canSubmit }
        assertSame(session, model.state.value.session); assertPresent(id)
        ui.onNodeWithContentDescription("В главное меню").performClick(); dialog(model)
        assertEquals(CompletionKind.Exit, model.state.value.completion!!.kind)
        ui.onNodeWithTag("completion-confirm").performScrollTo().performClick()
        ready(model); assertPresent(id)
    }

    @Test fun failedRetryKeepsTaskUntilExplicitExitForEitherFailure() {
        for (saveFails in listOf(true, false)) {
            val scores = CompletionActivityTest.Scores().apply { if (saveFails) failure = IOException("Save fails") }
            val runtime = CompletionActivityTest.Runtime().apply {
                if (!saveFails) before = { if (it is EngineCommand.Surrender) throw IOException("Finalize fails") }
            }
            withHost(Factory(scores = scores, runtime = runtime)) { scenario, model, id ->
                ready(model); start(model); earnScore(model)
                ui.onNodeWithContentDescription("В главное меню").performClick()
                dialog(model)
                ui.onNodeWithTag("record-name").performClick().performTextReplacement("Alex")
                ready(model) { it.completion?.name == "Alex" }
                ui.onNodeWithTag("completion-confirm").performScrollTo().performClick()
                val phase = if (saveFails) CompletionPhase.SaveFailed else CompletionPhase.FinalizeFailed
                ready(model) { it.completion?.phase == phase }; assertPresent(id)
                ui.onNodeWithTag("completion-retry").performScrollTo().performClick()
                ready(model) { it.completion?.phase == phase }; assertPresent(id)
                ui.waitUntil(10000) { scores.calls.get() == (if (saveFails) 2 else 1) && model.state.value.completion?.phase == phase }
                val saves = scores.calls.get()
                val commands = runtime.commands.size
                ui.onNodeWithTag("completion-exit-after-failure").performScrollTo().performClick()
                ready(model); assertPresent(id)
                assertEquals(saves, scores.calls.get()); assertEquals(commands, runtime.commands.size)
                if (!saveFails) assertEquals(1, scores.calls.get())
            }
        }
    }

    @Test fun homeAndMenuBackUseSystemBehaviorWithoutExplicitTaskRemoval() = withHost { scenario, model, id ->
        ready(model); start(model)
        model.coordinator.changeDraft("Черновик")
        ready(model) { it.draft == "Черновик" }
        val snapshot = model.state.value.session
        ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME)
        ui.waitUntil(10000) { scenario.state == Lifecycle.State.CREATED }
        assertPresent(id)
        manager.appTasks.first { taskId(it) == id }.moveToFront()
        ui.waitUntil(10000) { scenario.state == Lifecycle.State.RESUMED }
        assertSame(snapshot, model.state.value.session); assertEquals("Черновик", model.state.value.draft)
        model.coordinator.requestExit(); dialog(model)
        ui.onNodeWithTag("completion-confirm").performScrollTo().performClick(); ready(model)
        Espresso.pressBackUnconditionally()
        ui.waitUntil(10000) { scenario.state != Lifecycle.State.RESUMED }
        assertPresent(id)
    }

    @Test fun relaunchUsesNewOwnerAndPreservesIsolatedDurableSettingsCacheAndRecord() {
        val directory = File(context.cacheDir, "task-exit-${UUID.randomUUID()}").apply { mkdirs() }
        val job = SupervisorJob()
        val settings = SettingsStorage.create(File(directory, "settings.preferences_pb"), CoroutineScope(job + Dispatchers.IO))
        val db = HighScoresStorage.openDatabase(context, File(directory, "scores.sqlite"))
        val scores = RoomHighScoresRepository(db, configuredStarters)
        lateinit var old: GameViewModel
        try {
            runBlocking {
                settings.setLanguage(GameLanguage.Russian)
                settings.setDifficulty(Difficulty.Hard)
                settings.observeImeHeight(600, 580)
                withTimeout(10000) { settings.imeCache.first { it.ready && !it.pending } }
                scores.save("ACE", 12345)
            }
            withHost(Factory(settings, scores)) { scenario, model, id ->
                old = model; ready(model); start(model)
                model.coordinator.changeDraft("Черновик"); ready(model) { it.draft == "Черновик" }
                ui.onNodeWithContentDescription("В главное меню").performClick(); dialog(model)
                ui.onNodeWithTag("completion-confirm").performScrollTo().performClick(); ready(model); assertPresent(id)
            }
            withHost(Factory(settings, scores)) { _, model, id ->
                ready(model); assertNotSame(old, model); assertNull(model.state.value.session)
                assertEquals("", model.state.value.draft)
                assertEquals(Difficulty.Hard, model.state.value.selectedSettings!!.difficulty)
                assertEquals(ImeLayoutCache(600, 580), model.imeLayoutCache.imeCache.value.heights)
                assertTrue(runBlocking { scores.readTopTen() }.any { it.playerName == "ACE" && it.score == 12345L })
                assertPresent(id)
            }
        } finally { runBlocking { job.cancelAndJoin() }; db.close() }
    }

}
