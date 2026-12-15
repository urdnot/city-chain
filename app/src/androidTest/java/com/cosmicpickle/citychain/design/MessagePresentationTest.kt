package com.cosmicpickle.citychain.design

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

    @Test fun chainWithoutMultiplierKeepsMessageCentered() {
        val intent = Intent(InstrumentationRegistry.getInstrumentation().targetContext, GamePrototypeActivity::class.java)
            .putExtra("previewOrientation", ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
        ActivityScenario.launch<GamePrototypeActivity>(intent).use {
            node("score-booster").assertDoesNotExist()
            node("chain-length").assertIsDisplayed().assertHasNoClickAction()
            assertEquals(bounds("game-viewport").center.x, bounds("game-feedback").center.x, 1f)
        }
    }

    @Test fun chainRowFitsAndStaysCentered() = withKeyboard {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        val capture = args.getString("captureChain") == "true"
        for (land in listOf(false, true)) {
            val intent = Intent(instrumentation.targetContext, GamePrototypeActivity::class.java)
                .putExtra("scoreBar", true)
                .putExtra("previewOrientation", if (land) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                    else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
            ActivityScenario.launch<GamePrototypeActivity>(intent).use { s ->
                ui.waitUntil(15000) { ui.onAllNodesWithTag(if (land) "landscape-game-body" else "game-body")
                    .fetchSemanticsNodes().isNotEmpty() }
                lateinit var base: com.cosmicpickle.citychain.ui.game.GameContentState
                s.onActivity { base = it.snapshot }
                val last = base.history.filterIsInstance<com.cosmicpickle.citychain.ui.game.PlayedCity>().single()
                val previous = last.copy(playedName = "Минск", countryName = "Беларусь",
                    letterRange = com.cosmicpickle.citychain.domain.model.LetterRange(4, 5), population = 2_000_000)
                fun show(count: Int, message: String = "", hint: String? = null) {
                    s.onActivity { activity ->
                        activity.snapshot = base.copy(history = List(count) { i ->
                            when (i) {
                                count - 1 -> last
                                count - 2 -> previous
                                else -> last.copy(playedName = "Город $i")
                            }
                        }, message = message, hint = hint)
                    }
                    ui.waitForIdle()
                }
                val center = bounds(if (land) "game-score" else "game-viewport").center.x
                val normal = layout("chain-digits").layoutInput.style.fontSize
                for (count in listOf(0, 9, 10, 99, 100, 999, 1000)) {
                    show(count)
                    node("chain-digits").assertTextEquals(count.toString())
                    val digits = layout("chain-digits")
                    assertFalse("Clipped chain length $count, landscape=$land", digits.hasVisualOverflow)
                    assertEquals(count.toString().length, digits.getLineEnd(0))
                    if (count < 1000) assertEquals(normal, digits.layoutInput.style.fontSize)
                    assertEquals(center, bounds("game-feedback").center.x, 1f)
                    assertEquals(bounds("chain-length").width, bounds("score-booster").width, 1f)
                }
                show(123, hint = "Сан-Фернандо-дель-Валье-де-Катамарка")
                node("game-hint").assertHasClickAction().assertWidthIsAtLeast(48.dp)
                assertFalse(layout("game-hint").hasVisualOverflow)
                if (capture) {
                    show(123, "Молодец!")
                    fun shot(open: Boolean) {
                        ui.waitUntil(10000) {
                            var ready = false
                            s.onActivity { ready = ViewCompat.getRootWindowInsets(it.window.decorView)
                                ?.isVisible(WindowInsetsCompat.Type.ime()) == open }
                            ready
                        }
                        android.os.SystemClock.sleep(1300)
                        ui.waitForIdle()
                        val name = (if (land) "landscape" else "portrait") + (if (open) "-open" else "-closed")
                        val file = java.io.File(instrumentation.targetContext.getExternalFilesDir(null), "$name.png")
                        val fd = instrumentation.uiAutomation.executeShellCommand("screencap -p")
                        ParcelFileDescriptor.AutoCloseInputStream(fd).use { input ->
                            file.outputStream().use { check(input.copyTo(it) > 0) }
                        }
                    }
                    shot(false)
                    node("city-input").performClick()
                    shot(true)
                }
            }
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
