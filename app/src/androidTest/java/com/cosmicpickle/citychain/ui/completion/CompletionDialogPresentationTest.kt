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
            node("record-name").assertIsEnabled()
            ui.onNodeWithText("Придумай ник").assertExists()
            node("completion-confirm").assertIsEnabled()
            if (kind == "full") node("completion-dismiss").assertDoesNotExist()
            else node("completion-dismiss").assertIsEnabled()
            node("completion-confirm").performClick()
            s.onActivity { assertEquals("confirm", it.lastEvent); assertEquals(1, it.eventCount) }
            node("completion-dialog").assertDoesNotExist()
        }
    }

    @Test fun nicknameHintFollowsGameLanguageAndOnlyAppearsWhenEmpty() {
        val language = mutableStateOf(GameLanguage.English)
        val kind = mutableStateOf(CompletionKind.Exit)
        val name = mutableStateOf("")
        val intent = Intent(ins.targetContext, CompletionPrototypeActivity::class.java)
            .putExtra("deferDialog", true)
        ActivityScenario.launch<CompletionPrototypeActivity>(intent).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    CompositionLocalProvider(LocalGameLanguage provides language.value) {
                        CompletionDialogPresentation(
                            activity.snapshot.copy(kind = kind.value, name = name.value), Difficulty.Easy,
                            onName = { name.value = it }, onConfirm = {}, onDismiss = {},
                            onRetry = {}, onExitAfterFailure = {},
                        )
                    }
                }
            }
            for ((locale, hint, victoryTitle) in listOf(
                Triple(GameLanguage.English, "Nickname", "Complete victory! No cities left!"),
                Triple(GameLanguage.Russian, "Придумай ник", "Полная победа! Города закончились!"),
                Triple(GameLanguage.Ukrainian, "Придумай нік", "Повна перемога! Міст більше немає!"),
            )) {
                for (dialog in CompletionKind.entries) {
                    ui.runOnIdle {
                        language.value = locale
                        kind.value = dialog
                    }
                    if (dialog == CompletionKind.FullWin) {
                        ui.onNodeWithText(victoryTitle).performScrollTo().assertIsDisplayed()
                    }
                    val field = node("record-name")
                    val placeholder = ui.onNodeWithText(hint, useUnmergedTree = true)
                    field.performScrollTo()
                    placeholder.assertIsDisplayed()
                    assertEquals("", field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
                    field.performTextReplacement("Fox")
                    placeholder.assertDoesNotExist()
                    Espresso.closeSoftKeyboard()
                    node("record-name-clear").performScrollTo().performClick()
                    placeholder.assertIsDisplayed()
                    assertEquals("", field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
                    node("completion-confirm").assertIsEnabled()
                }
            }
        }
    }

    @Test fun nameValidationClearAndRecreationRetainCallerState() = host("exit") { s ->
        node("record-name").performTextReplacement("AlexanderMax")
        node("record-name").assertTextContains("AlexanderMax")
        node("record-name").performTextReplacement("AlexanderMaxY")
        node("record-name").assertTextContains("AlexanderMaxY")
        node("record-name").performTextReplacement("Москва")
        node("record-name").assertTextContains("Москва")
        s.recreate(); ui.waitForIdle()
        node("record-name").assertTextContains("Москва")
        node("record-name-clear").performClick()
        node("record-name").assertTextContains("")
        node("completion-confirm").assertIsEnabled()
    }

    @Test fun phasesExposeStatusAndOnlyAllowedActions() {
        for (phase in listOf("saving", "finalizing", "finalize-failed", "save-failed")) host("exit:$phase") { s ->
            node("completion-score").assertExists()
            if (phase == "save-failed") node("record-name").assertIsEnabled()
            else node("record-name").assertIsNotEnabled()
            if (phase.endsWith("failed")) {
                node("completion-confirm").assertDoesNotExist()
                ui.onAllNodesWithText("Повторить").assertCountEquals(1)
                node("completion-retry").performScrollTo().performClick()
                s.onActivity { assertEquals("retry", it.lastEvent); assertEquals(1, it.eventCount) }
            } else {
                node("completion-retry").assertDoesNotExist(); node("completion-confirm").assertIsNotEnabled()
            }
            if (phase.startsWith("finaliz")) ui.onNodeWithText("Рекорд сохранён").assertExists()
        }
    }

    @Test fun largeScoreStacksInsteadOfSqueezingName() = host("exit:long") {
        ui.onNode(hasStateDescription("stacked"), useUnmergedTree = true).assertExists()
        node("record-name").assertTextContains("AlexanderMax")
        node("completion-score").assertContentDescriptionEquals("Очки: ${Long.MAX_VALUE}")
        node("completion-confirm").performScrollTo().assertIsDisplayed()
    }

    @Test fun realKeyboardBackHidesOnlyImeBeforeDismissing() {
        val previous = shell("settings get secure show_ime_with_hard_keyboard")
        shell("settings put secure show_ime_with_hard_keyboard 1")

        try {
            for (kind in listOf("exit", "level", "full")) host(kind) { s ->
                node("record-name").performClick()
                ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=true") }
                Espresso.pressBack(); SystemClock.sleep(400); ui.waitForIdle()
                node("completion-dialog").assertExists()
                s.onActivity { assertEquals(0, it.eventCount) }
                ui.waitUntil(10000) { !shell("dumpsys input_method").contains("mInputShown=true") }
                Espresso.pressBack(); ui.waitForIdle()
                s.onActivity { assertEquals("dismiss", it.lastEvent); assertEquals(1, it.eventCount) }
            }
        } finally { shell(if (previous == "null") "settings delete secure show_ime_with_hard_keyboard" else "settings put secure show_ime_with_hard_keyboard $previous") }
    }

    @Test fun landscapeImeScrollKeepsControlsReachableAndInsideDoesNotDismissFullWin() {
        val previous = shell("settings get secure show_ime_with_hard_keyboard")
        shell("settings put secure show_ime_with_hard_keyboard 1")
        try { host("full:save-failed") { s ->
            s.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            ui.waitForIdle(); SystemClock.sleep(600)
            node("record-name").performScrollTo().performClick()
            ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=true") }
            node("completion-scroll").performTouchInput { swipeUp() }
            s.onActivity { assertNull(it.lastEvent) }
            node("completion-score").performScrollTo().assertIsDisplayed()
            node("completion-confirm").assertDoesNotExist()
            node("completion-retry").performScrollTo().assertIsDisplayed()
            s.onActivity { assertTrue(it.dialogVisible) }
        }} finally { shell(if (previous == "null") "settings delete secure show_ime_with_hard_keyboard" else "settings put secure show_ime_with_hard_keyboard $previous") }
    }

    @Test fun recordFinalizeFailureWithRealKeyboard() {
        host("full:named") { s ->
            node("record-name").performClick()
            ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=true") }
            s.onActivity { it.snapshot = it.snapshot.copy(phase = CompletionPhase.FinalizeFailed,
                recordSaved = true, error = com.cosmicpickle.citychain.session.CompletionError.FinalizeRetry) }
            ui.waitForIdle(); SystemClock.sleep(500)
            val dir = java.io.File(ins.targetContext.getExternalFilesDir(null), "stage18-controls").apply { mkdirs() }
            val orientation = ins.targetContext.resources.configuration.orientation
            java.io.File(dir, "finalize-failed-$orientation.png").outputStream().use {
                ins.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
            java.io.File(dir, "finalize-failed-$orientation-ime.txt").writeText(shell("dumpsys input_method"))
            node("completion-retry").performScrollTo().assertIsDisplayed()
            java.io.File(dir, "finalize-failed-$orientation-actions.png").outputStream().use {
                ins.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
            node("completion-confirm").assertDoesNotExist()
        }
    }
    @Test fun failureExitExistsOnlyInErrorsAndEmitsItsOwnEvent() {
        for (kind in listOf("exit", "level", "full")) for (phase in listOf("save-failed", "finalize-failed"))
            host("$kind:$phase") { s ->
                node("completion-confirm").assertDoesNotExist()
                ui.onAllNodesWithText("Сохранить и выйти").assertCountEquals(0)
                ui.onAllNodesWithText("Повторить").assertCountEquals(1)
                node("completion-exit-after-failure").performScrollTo().assertIsEnabled().performClick()
                s.onActivity { assertEquals("exit-after-failure", it.lastEvent); assertEquals(1, it.eventCount) }
                node("completion-dialog").assertDoesNotExist()
            }
        for (phase in listOf("ready", "saving", "finalizing")) host("exit:$phase") {
            node("completion-exit-after-failure").assertDoesNotExist()
        }
    }
    @Test fun initialFocusAndNameWidthsRespectSeventyPercentAndFullScore() {
        var shortField = 0f
        for (fixture in listOf("exit", "exit:wide-score")) host(fixture) {
            node("record-name").assertIsNotFocused()
            assertFalse(shell("dumpsys input_method").contains("mInputShown=true"))
            val row = node("completion-name-score").fetchSemanticsNode().boundsInRoot
            val field = node("record-name").fetchSemanticsNode().boundsInRoot
            val score = node("completion-score").fetchSemanticsNode().boundsInRoot
            assertTrue(field.width <= row.width * .7f + 1f)
            assertTrue(score.right <= row.right + 1f)
            assertTrue(score.left > field.right)
            if (fixture == "exit") shortField = field.width else assertTrue(field.width < shortField)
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
                node("record-name").assertIsNotFocused()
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
    @Test fun accessibleNamesTargetsAndHeadingArePresent() = host("exit:named") {
        ui.onNode(hasText("Закончить игру?") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).assertExists()
        node("record-name").assertContentDescriptionEquals("Имя для рекорда")
        node("record-name-clear").assertContentDescriptionEquals("Очистить имя").assertWidthIsAtLeast(48.dp)
        node("completion-confirm").assertHeightIsAtLeast(48.dp)
        node("completion-score").assertContentDescriptionEquals("Очки: 2500")
    }
}
