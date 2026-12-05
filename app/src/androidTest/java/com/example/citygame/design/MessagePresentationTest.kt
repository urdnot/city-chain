package com.example.citygame.design

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class MessagePresentationTest {
    @get:Rule val ui = createEmptyComposeRule()
    private fun node(tag: String) = ui.onNodeWithTag(tag, useUnmergedTree = true)
    private fun bounds(tag: String) = node(tag).fetchSemanticsNode().boundsInRoot
    private fun layout(tag: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        node(tag).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }

    private fun withKeyboard(block: () -> Unit) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command))
            .bufferedReader().use { it.readText().trim() }
        val setting = "secure show_ime_with_hard_keyboard"
        val previous = shell("settings get $setting")
        try {
            shell("settings put $setting 1")
            block()
        } finally {
            shell(if (previous == "null") "settings delete $setting" else "settings put $setting $previous")
        }
    }

    @Test fun centeredReserveAndLocalFitSurviveRotation() = withKeyboard {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(context, GamePrototypeActivity::class.java)
            .putExtra("scoreBar", true).putExtra("messageSample", "one")
            .putExtra("previewOrientation", ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
        ActivityScenario.launch<GamePrototypeActivity>(intent).use { s ->
            fun rotate(land: Boolean) {
                s.onActivity { it.requestedOrientation = if (land) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                    else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
                ui.waitUntil(10000) {
                    var ready = false
                    s.onActivity { ready = (it.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) == land }
                    ready && ui.onAllNodesWithTag(if (land) "landscape-game-body" else "game-body", true)
                        .fetchSemanticsNodes().size == 1
                }
                ui.waitForIdle()
            }
            fun message(value: String, hint: String? = null) {
                s.onActivity { it.snapshot = it.snapshot.copy(message = value, hint = hint) }
                ui.waitForIdle()
            }
            fun geometry() = listOf("game-score", "game-history", "game-feedback", "score-booster", "game-input-row").map(::bounds)
            rotate(false)
            val before = geometry()
            val center = bounds("game-viewport").center.x
            val box = bounds("game-feedback")
            assertEquals(center, box.center.x, 1f)
            assertEquals(box.left - bounds("game-body").left, bounds("game-body").right - box.right, 1f)
            val normal = layout("game-message").layoutInput.style.fontSize
            for ((lines, value) in listOf("", "Да", "Да\nДа", "Да\nДа\nДа", "Ш".repeat(90), "Да").withIndex()) {
                message(value)
                assertEquals(before, geometry())
                if (value.isEmpty()) continue
                val result = layout("game-message")
                assertFalse(result.hasVisualOverflow)
                assertEquals(value.length, result.getLineEnd(result.lineCount - 1))
                assertTrue(result.lineCount <= 3)
                if (lines == 4) assertTrue(result.layoutInput.style.fontSize.value < normal.value)
                else {
                    assertEquals(normal, result.layoutInput.style.fontSize)
                    assertEquals(value.lines().size, result.lineCount)
                }
                repeat(result.lineCount) { line ->
                    assertEquals(center, box.left + (result.getLineLeft(line) + result.getLineRight(line)) / 2f, 1f)
                }
            }
            val city = "Сан-Фернандо-дель-Валье-де-Катамарка"
            message("", city)
            node("game-hint").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
                .assertTextEquals("Может, «$city»?").assertHasClickAction()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            assertFalse(layout("game-hint").hasVisualOverflow)
            assertEquals(before, geometry())
            rotate(true)
            message("Да")
            val initial = bounds("game-feedback").height
            message("Да\nДа\nДа\nДа")
            assertEquals(4, layout("game-message").lineCount)
            assertEquals(normal, layout("game-message").layoutInput.style.fontSize)
            assertTrue(bounds("game-feedback").height > initial)
            rotate(false)
            message("Да")
            assertEquals(normal, layout("game-message").layoutInput.style.fontSize)
            assertEquals(bounds("game-viewport").center.x, bounds("game-feedback").center.x, 1f)
            node("city-input").performClick()
            ui.waitUntil(10000) {
                var visible = false
                s.onActivity { visible = ViewCompat.getRootWindowInsets(it.window.decorView)
                    ?.isVisible(WindowInsetsCompat.Type.ime()) == true }
                visible
            }
            ui.waitUntil(10000) {
                var settled = false
                s.onActivity { settled = it.resizeModel?.controller?.placement?.scenario?.name in listOf("A", "C") }
                settled
            }
            s.onActivity { Log.i("MessageLayout", "IME ${it.resizeModel?.controller?.placement}") }
            message("", city)
            val result = layout("game-hint")
            assertFalse(result.hasVisualOverflow)
            assertEquals(result.layoutInput.text.length, result.getLineEnd(result.lineCount - 1))
            node("game-hint").performClick()
            node("city-input").assertIsFocused().assertTextContains(city)
        }
    }
}
