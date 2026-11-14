package com.example.citygame.ui.completion

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.example.citygame.design.CompletionPrototypeActivity
import com.example.citygame.session.CompletionPhase
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class CompletionDialogPresentationTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val ins get() = InstrumentationRegistry.getInstrumentation()
    private fun node(tag: String) = ui.onNodeWithTag(tag, useUnmergedTree = true)
    private fun host(fixture: String, block: (ActivityScenario<CompletionPrototypeActivity>) -> Unit) {
        ActivityScenario.launch<CompletionPrototypeActivity>(Intent(ins.targetContext, CompletionPrototypeActivity::class.java)
            .putExtra("fixture", fixture)).use { s -> ui.waitForIdle(); block(s) }
    }
    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(command))
        .bufferedReader().use { it.readText().trim() }

    @Test fun eachKindKeepsItsActionsAndEmitsOneEvent() {
        for (kind in listOf("exit", "level", "full")) host(kind) { s ->
            node("record-name").assertIsEnabled()
            ui.onNodeWithText("Введите имя").assertExists()
            node("completion-confirm").assertIsEnabled()
            if (kind == "full") node("completion-dismiss").assertDoesNotExist()
            else node("completion-dismiss").assertIsEnabled()
            node("completion-confirm").performClick()
            s.onActivity { assertEquals("confirm", it.lastEvent); assertEquals(1, it.eventCount) }
            node("completion-dialog").assertDoesNotExist()
        }
    }

    @Test fun nameValidationClearAndRecreationRetainCallerState() = host("exit") { s ->
        node("record-name").performTextReplacement("AlexanderMax")
        node("record-name").assertTextContains("AlexanderMax")
        node("record-name").performTextReplacement("AlexanderMaxY")
        node("record-name").assertTextContains("AlexanderMax")
        node("record-name").performTextReplacement("Москва")
        node("record-name").assertTextContains("AlexanderMax")
        s.recreate(); ui.waitForIdle()
        node("record-name").assertTextContains("AlexanderMax")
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
                recordSaved = true, error = "Не удалось завершить игру. Повторите действие.") }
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
    @Test fun accessibleNamesTargetsAndHeadingArePresent() = host("exit:named") {
        ui.onNode(hasText("Закончить игру?") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).assertExists()
        node("record-name").assertContentDescriptionEquals("Имя для рекорда")
        node("record-name-clear").assertContentDescriptionEquals("Очистить имя").assertWidthIsAtLeast(48.dp)
        node("completion-confirm").assertHeightIsAtLeast(48.dp)
        node("completion-score").assertContentDescriptionEquals("Очки: 2500")
    }
}
