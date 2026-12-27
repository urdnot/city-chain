package com.cosmicpickle.citychain.ui.completion

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.design.CompletionPrototypeActivity
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.ui.localization.LocalGameLanguage
import com.cosmicpickle.citychain.session.CompletionKind
import com.cosmicpickle.citychain.session.CompletionPhase
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class CompletionDialogPresentationTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val ins get() = InstrumentationRegistry.getInstrumentation()
    private fun node(tag: String) = ui.onNodeWithTag(tag, useUnmergedTree = true)
    private fun host(fixture: String, block: (ActivityScenario<CompletionPrototypeActivity>) -> Unit) {
        ActivityScenario.launch<CompletionPrototypeActivity>(Intent(ins.targetContext, CompletionPrototypeActivity::class.java)
            .putExtra("fixture", fixture)).use { s ->
            ui.waitUntil(10000) { ui.onAllNodesWithTag("completion-dialog").fetchSemanticsNodes().size == 1 }
            ui.waitForIdle(); block(s)
        }
    }
    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(command))
        .bufferedReader().use { it.readText().trim() }

    @Test fun eachKindKeepsItsActionsAndEmitsOneEvent() {
        for (kind in listOf("exit", "level", "full")) host(kind) { s ->
            node("record-name").assertDoesNotExist()
            if (kind == "exit") node("completion-crown").assertDoesNotExist() else node("completion-crown").assertExists()
            node("completion-confirm").assertIsEnabled()
            if (kind == "full") node("completion-dismiss").assertDoesNotExist()
            else node("completion-dismiss").assertIsEnabled()
            node("completion-confirm").performClick()
            s.onActivity { assertEquals("confirm", it.lastEvent); assertEquals(1, it.eventCount) }
            node("completion-dialog").assertDoesNotExist()
        }
    }

    @Test fun hiddenImeWithDisabledAnimationsDoesNotWaitForAnEndCallback() {
        val keys = listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale")
        val previous = keys.associateWith { shell("settings get global $it") }
        val trace = java.util.concurrent.CopyOnWriteArrayList<String>()
        CompletionHandoffTrace.sink = { trace.add(it) }
        try {
            keys.forEach { shell("settings put global $it 0") }
            host("exit") {
                node("record-name").assertDoesNotExist()
                node("completion-confirm").assertIsEnabled()
                assertFalse(shell("dumpsys input_method").contains("mInputShown=true"))
            }
        } finally {
            java.io.File(ins.targetContext.getExternalFilesDir(null), "no-animation-trace.txt").writeText(trace.joinToString("\n"))
            CompletionHandoffTrace.sink = null
            previous.forEach { (key, value) -> shell(if (value == "null") "settings delete global $key" else "settings put global $key $value") }
        }
    }

    @Test fun disposedRequestIgnoresLateHiddenFrameAndNextRequestCanOpen() {
        val monitor = CompletionImeMonitor()
        val request = mutableStateOf<String?>("old")
        val events = java.util.concurrent.CopyOnWriteArrayList<String>()
        val hidden = ImeObservation(known = true, settled = true)
        CompletionHandoffTrace.sink = { events.add(it) }
        try {
            val intent = Intent(ins.targetContext, CompletionPrototypeActivity::class.java)
                .putExtra("deferDialog", true)
            ActivityScenario.launch<CompletionPrototypeActivity>(intent).use { scenario ->
                scenario.onActivity { activity ->
                    monitor.update(ImeObservation(known = true, visible = true, bottom = 300), "open")
                    activity.setContent {
                        request.value?.let { id ->
                            DisposableEffect(id) { onDispose { events.add("disposed $id") } }
                            CompletionDialogHost(id, monitor) {
                                androidx.compose.material3.Text("Opened $id")
                            }
                        }
                    }
                }
                ui.waitUntil(10000) { events.any { "waiting id=old" in it } && events.any { "ime-hide-request" in it } }
                ui.runOnIdle { request.value = null }
                ui.waitUntil(10000) { "disposed old" in events }
                ui.runOnIdle { monitor.update(hidden, "late") }
                ui.waitForIdle()
                ui.onNodeWithText("Opened old").assertDoesNotExist()
                ui.runOnIdle { request.value = "next" }
                ui.waitUntil(10000) { events.any { "waiting id=next" in it } }
                ui.runOnIdle { monitor.update(hidden, "next-hidden") }
                ui.onNodeWithText("Opened next").assertIsDisplayed()
                assertFalse(events.toString(), events.any { " visible id=old" in it })
                assertEquals(1, events.count { " visible id=next" in it })
            }
        } finally { CompletionHandoffTrace.sink = null }
    }

    @Test fun removingPendingDialogCancelsItsLateImeCompletion() {
        var activity: CompletionPrototypeActivity? = null
        val editorImeSettled = java.util.concurrent.atomic.AtomicBoolean()
        val waiting = java.util.concurrent.atomic.AtomicBoolean()
        val visible = java.util.concurrent.atomic.AtomicBoolean()
        val disposed = java.util.concurrent.atomic.AtomicBoolean()
        val laidOut = java.util.concurrent.atomic.AtomicBoolean()
        val old = shell("settings get secure show_ime_with_hard_keyboard")
        shell("settings put secure show_ime_with_hard_keyboard 1")
        CompletionHandoffTrace.sink = { event ->
            android.util.Log.i("ImeCheck", event)
            if ("root-settled known=true visible=true" in event && "animations=0 settled=true" in event) editorImeSettled.set(true)
            if ("waiting id=" in event) { waiting.set(true); activity?.dialogVisible = false }
            if (" visible id=" in event) visible.set(true)
            if ("host-disposed id=prototype" in event) disposed.set(true)
            if ("dialog-layout id=prototype" in event) laidOut.set(true)
        }
        try {
            ActivityScenario.launch<CompletionPrototypeActivity>(Intent(ins.targetContext, CompletionPrototypeActivity::class.java)
                .putExtra("fixture", "exit").putExtra("deferDialog", true)).use { scenario ->
                scenario.onActivity { activity = it }
                node("city-input").performClick()
                ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=true") }
                ui.waitUntil(10000) { editorImeSettled.get() }
                scenario.onActivity { it.dialogVisible = true }
                ui.waitUntil(10000) { waiting.get() }
                // Allow Compose to remove the host before blocking the test clock on a shell call.
                ui.waitUntil(10000) { disposed.get() }
                ui.waitUntil(10000) { !shell("dumpsys input_method").contains("mInputShown=true") }
                ui.waitForIdle()
                node("completion-dialog").assertDoesNotExist()
                assertFalse(visible.get())
                assertFalse(laidOut.get())
            }
        } finally {
            CompletionHandoffTrace.sink = null
            shell(if (old == "null") "settings delete secure show_ime_with_hard_keyboard" else "settings put secure show_ime_with_hard_keyboard $old")
        }
    }

    @Test fun failedAndBusyCompletionActions() {
        for (fixture in listOf("exit:save-failed", "full:finalize-failed")) host(fixture) { s ->
            node("completion-retry").assertIsEnabled()
            node("completion-exit-after-failure").assertIsEnabled().performClick()
            s.onActivity { assertEquals("exit-after-failure", it.lastEvent) }
        }
        host("level:finalizing") {
            node("completion-confirm").assertIsNotEnabled()
            node("completion-dismiss").assertIsNotEnabled()
        }
    }

    @Test fun compactButtonsRetainTouchTargets() = host("level") {
        node("completion-confirm").assertHeightIsAtLeast(48.dp)
        node("completion-dismiss").assertHeightIsAtLeast(48.dp)
        node("completion-crown").assertIsDisplayed()
    }
}
