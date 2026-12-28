package com.cosmicpickle.citychain.session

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
        val runtime: CompletionActivityTest.Runtime = CompletionActivityTest.Runtime(),
    ) : ViewModelProvider.Factory {
        val workers = mutableListOf<TrackedWorker>()
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val worker = TrackedWorker().also { workers.add(it) }
            @Suppress("UNCHECKED_CAST")
            return GameViewModel(settings as? ImeLayoutCachePort ?: MemoryImeLayoutCache()) {
                // Keep the booster on the same test clock as the other completion scenarios.
                GameCoordinator(it, settings, runtime, worker, nanoTime = runtime.clock)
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
            ui.onAllNodesWithTag("completion-dialog").fetchSemanticsNodes().size == 1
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
        ready(model) { it.route == SessionRoute.Results }; assertPresent(id)
        ui.onNodeWithTag("results-exit").performClick()
        ready(model); assertPresent(id)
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
        ready(model) { it.paused }
        assertSame(snapshot, model.state.value.session); assertEquals("Черновик", model.state.value.draft)
        // Leaving a paused game returns straight to the menu. Resume before requesting confirmation.
        ui.onNodeWithTag("pause-toggle").performClick()
        ready(model) { it.canSubmit }
        assertEquals("Черновик", model.state.value.draft)
        model.coordinator.requestExit(); dialog(model)
        ui.onNodeWithTag("completion-confirm").performScrollTo().performClick()
        ready(model) { it.route == SessionRoute.Results }
        ui.onNodeWithTag("results-exit").performClick(); ready(model)
        Espresso.pressBackUnconditionally()
        ui.waitUntil(10000) { scenario.state != Lifecycle.State.RESUMED }
        assertPresent(id)
    }


    @Test fun failedFinalizationKeepsTaskAndExplicitExitShowsResults() {
        val runtime = CompletionActivityTest.Runtime().apply {
            before = { if (it is EngineCommand.Surrender) throw IOException("Finalize fails") }
        }
        withHost(Factory(runtime = runtime)) { _, model, id ->
            ready(model); start(model); earnScore(model)
            ui.onNodeWithContentDescription("В главное меню").performClick()
            dialog(model)
            ui.onNodeWithTag("completion-confirm").performClick()
            ready(model) { it.completion?.phase == CompletionPhase.FinalizeFailed }
            assertPresent(id)
            ui.onNodeWithTag("completion-retry").performClick()
            ready(model) { it.completion?.phase == CompletionPhase.FinalizeFailed }
            ui.onNodeWithTag("completion-exit-after-failure").performClick()
            ready(model) { it.route == SessionRoute.Results }
            assertPresent(id)
            ui.onNodeWithTag("results-exit").performClick()
            ready(model)
        }
    }
}
