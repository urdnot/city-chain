package com.cosmicpickle.citychain.design

import android.content.Intent
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.Choreographer
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.ui.game.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class ImeResizePresentationTest {
    @get:Rule val trace = ImeTrace()
    @get:Rule val ui = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private fun node(tag: String) = ui.onNodeWithTag(tag, useUnmergedTree = true)
    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
        .bufferedReader().use { it.readText().trim() }
    private fun host(fixture: String = "three-lines", recordInput: Boolean = false, block: (ActivityScenario<GamePrototypeActivity>) -> Unit) {
        ActivityScenario.launch<GamePrototypeActivity>(Intent(instrumentation.targetContext, GamePrototypeActivity::class.java)
            .putExtra("resize", true).putExtra("baseHeight", 900).putExtra("fixture", fixture)
            .putExtra("recordInputConnection", recordInput)).use {
            node("city-input").assertExists(); ui.waitForIdle(); block(it)
        }
    }
    private fun settle() { ui.mainClock.advanceTimeBy(500); ui.waitForIdle(); SystemClock.sleep(450); ui.waitForIdle() }

    @Test fun measuredScenariosPromoteOnlyAAndRestoreLastBase() = host { scenario ->
        settle()
        var model: ResizeFixtureModel? = null
        scenario.onActivity { model = it.resizeModel }
        val controller = model!!.controller
        assertEquals(900, controller.placement!!.targetHeight)
        scenario.onActivity { it.resizeHeightPx = 1000; it.resizeIme = true }
        ui.awaitMeasurement(scenario, 1000)
        assertEquals(ImeScenario.A, controller.placement!!.scenario)
        assertEquals(900, model!!.cache.imeCache.value.heights.baseAvailableHeightPx)
        val a = node("city-input").fetchSemanticsNode().boundsInRoot
        scenario.onActivity { it.resizeHeightPx = null; it.resizeIme = false }
        settle()
        assertEquals(a, node("city-input").fetchSemanticsNode().boundsInRoot)
        val minimum = (8 * instrumentation.targetContext.resources.displayMetrics.density).toInt()
        val sizes = controller.placement!!.sectionHeights
        val all = sizes.sum() + minimum * 5
        val without = all - sizes[1] - minimum
        scenario.onActivity { it.resizeHeightPx = all - 1; it.resizeIme = true }
        settle()
        assertEquals(ImeScenario.C, controller.placement!!.scenario)
        node("game-score").assertIsDisplayed()
        assertEquals(900, model!!.cache.imeCache.value.heights.baseAvailableHeightPx)
        scenario.onActivity { it.resizeHeightPx = without - 1 }
        settle()
        assertEquals(ImeScenario.C, controller.placement!!.scenario)
        node("city-input").assertIsDisplayed()
        node("game-history").performScrollTo().assertIsDisplayed()
        node("game-score").performScrollTo().assertIsDisplayed()
        node("city-input").performScrollTo().assertIsDisplayed()
        scenario.onActivity { it.resizeHeightPx = null; it.resizeIme = false }
        settle()
        node("game-score").assertIsDisplayed()
        assertEquals(a, node("city-input").fetchSemanticsNode().boundsInRoot)
        assertEquals(0, scenarioEventCount(scenario))
        scenario.recreate(); settle()
        scenario.onActivity { assertSame(model, it.resizeModel) }
        assertEquals(900, controller.placement!!.targetHeight)
    }
    private fun scenarioEventCount(scenario: ActivityScenario<GamePrototypeActivity>): Int {
        var count = 0; scenario.onActivity { count = it.eventCount }; return count
    }

    private class Probe(private val root: View) : Choreographer.FrameCallback {
        val shown = AtomicBoolean(); val hidden = AtomicBoolean(); val recording = AtomicBoolean(); val frames = AtomicInteger()
        private val choreographer = Choreographer.getInstance()
        fun start() = choreographer.postFrameCallback(this)
        fun stop() = choreographer.removeFrameCallback(this)
        override fun doFrame(time: Long) {
            val visible = ViewCompat.getRootWindowInsets(root)?.isVisible(WindowInsetsCompat.Type.ime()) == true
            shown.set(visible); if (recording.get() && !visible) hidden.set(true)
            frames.incrementAndGet(); choreographer.postFrameCallback(this)
        }
    }
    @Test fun realImeRetainsFocusHintSubmitBusyAndExplicitDismissal() {
        val previous = shell("settings get secure show_ime_with_hard_keyboard")
        try {
            shell("settings put secure show_ime_with_hard_keyboard 1")
            host("hint", recordInput = true) { scenario ->
                lateinit var probe: Probe
                scenario.onActivity { probe = Probe(it.window.decorView).also { it.start() } }
                try {
                    node("city-input").performClick()
                    ui.waitUntil(10000) { probe.shown.get() }; probe.recording.set(true)
                    settle()
                    node("game-hint").performClick(); settle()
                    node("city-input").assertTextContains("Рыбинск").assertIsFocused()
                    node("city-submit").performClick(); settle()
                    assertTrue(scenarioEventCount(scenario) >= 2)
                    scenario.onActivity { it.snapshot = GameFixtures.state("busy") }
                    settle()
                    val before = node("city-input").fetchSemanticsNode().config
                    node("city-input").assertIsNotEnabled().assertIsFocused()
                    val count = scenarioEventCount(scenario)
                    scenario.onActivity {
                        val connection = requireNotNull(it.liveInputConnection)
                        connection.commitText("Запрещено", 1)
                        connection.performEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE)
                    }
                    ui.waitForIdle()
                    val after = node("city-input").fetchSemanticsNode().config
                    assertEquals(before[SemanticsProperties.EditableText], after[SemanticsProperties.EditableText])
                    assertEquals(before[SemanticsProperties.TextSelectionRange], after[SemanticsProperties.TextSelectionRange])
                    assertEquals(count, scenarioEventCount(scenario))
                    assertTrue(probe.shown.get())
                    node("city-submit").assertIsNotEnabled()
                    node("city-input").assertIsFocused()
                    assertFalse(probe.hidden.get())
                    scenario.onActivity { it.snapshot = GameFixtures.state("hint") }
                    settle()
                    val input = node("city-input").fetchSemanticsNode()
                    val button = node("city-submit").fetchSemanticsNode()
                    ui.runOnIdle {
                        assertEquals(input.boundsInRoot.top, button.boundsInRoot.top, 1f)
                        assertEquals(input.boundsInRoot.bottom, button.boundsInRoot.bottom, 1f)
                        assertEquals(button.boundsInRoot.width, button.boundsInRoot.height, 1f)
                    }
                    node("city-submit").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
                    scenario.onActivity {
                        val flags = it.editorFlags!!.first
                        assertTrue(flags and android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0)
                        assertEquals(0, flags and (android.text.InputType.TYPE_TEXT_FLAG_AUTO_CORRECT or android.text.InputType.TYPE_TEXT_FLAG_AUTO_COMPLETE))
                    }
                    node("city-input").performTextClearance()
                    settle()
                    scenario.onActivity { activity ->
                        // Drive the same connection created by Android for the visible IME.
                        val connection = requireNotNull(activity.liveInputConnection)
                        assertTrue(connection.beginBatchEdit())
                        try {
                            assertTrue(connection.setComposingText("Рыб", 1))
                            assertTrue(connection.finishComposingText())
                            assertTrue(connection.commitText("инск", 1))
                        } finally { connection.endBatchEdit() }
                    }
                    node("city-input").assertTextContains("Рыбинск").assertIsFocused()
                    probe.recording.set(false); Espresso.pressBack()
                    ui.waitUntil(10000) { !probe.shown.get() }
                    scenario.onActivity { it.snapshot = GameFixtures.state("three-lines") }
                    settle(); assertFalse(probe.shown.get())
                } finally { instrumentation.runOnMainSync { probe.stop() } }
            }
        } finally { shell(if (previous == "null") "settings delete secure show_ime_with_hard_keyboard" else "settings put secure show_ime_with_hard_keyboard $previous") }
    }

    @Test fun historyAndCompletedMeasurementsRemainIndependent() = host("history-scroll") { scenario ->
        settle()
        node("game-history").performScrollToIndex(1)
        val old = node("move-name-1").fetchSemanticsNode().config[SemanticsProperties.Text].single().text
        scenario.onActivity {
            it.resizeModel!!.cache.imeCache.value = it.resizeModel!!.cache.imeCache.value.copy(ready = false)
            it.resizeHeightPx = 1000; it.resizeIme = true
        }
        ui.observeFor(650)
        scenario.onActivity {
            assertTrue(it.resizeModel!!.cache.writes.isEmpty())
            it.resizeModel!!.cache.imeCache.value = it.resizeModel!!.cache.imeCache.value.copy(ready = true)
        }
        ui.awaitMeasurement(scenario, 1000)
        scenario.onActivity { assertEquals(1, it.resizeModel!!.cache.writes.size) }
        node("move-name-1").assertTextEquals(old)
        scenario.onActivity { it.snapshot = it.snapshot.copy(message = "Другое сообщение") }
        ui.observeFor(650)
        scenario.onActivity {
            assertEquals(1, it.resizeModel!!.cache.writes.size)
            assertEquals(0, it.eventCount); assertEquals(1000L, it.snapshot.score)
            assertTrue(it.historyFrame!!.mainIndex!! < it.snapshot.history.lastIndex)
            it.snapshot = it.snapshot.copy(history = it.snapshot.history + PlayedCity("Рим", com.cosmicpickle.citychain.domain.model.LetterRange(2, 3)))
        }
        settle(); node("move-name-11").assertIsDisplayed()
    }

    @Test fun largeTextAndOriginalLetterRangesRemainReachable() = host("long-content") { scenario ->
        scenario.onActivity { activity ->
            activity.setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                    GameContent(activity.snapshot, {}, {}, {}, {}, {}, resize = activity.resizeModel!!.controller)
                }
            }
        }
        settle()
        node("game-score").performScrollTo().assertContentDescriptionContains(com.cosmicpickle.citychain.ui.game.groupedScore(Long.MAX_VALUE), substring = true)
        node("city-input").performScrollTo().assertIsDisplayed()
        node("city-submit").assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        node("game-history").performScrollTo().performScrollToIndex(0)
        val original = node("move-name-0").fetchSemanticsNode().config[SemanticsProperties.Text].single()
        assertEquals("Петропавловск-Камчатский", original.text)
        assertEquals(original.text.lastIndex, original.spanStyles.single().start)
        assertEquals(original.text.length, original.spanStyles.single().end)
        assertEquals(0, scenarioEventCount(scenario))
    }
}
