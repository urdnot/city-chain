package com.cosmicpickle.citychain.design

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.domain.model.LetterRange
import com.cosmicpickle.citychain.ui.game.PlayedCity
import org.junit.Assert.*
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

internal class CityInputScenario(
    private val ui: ComposeTestRule,
    private val host: ActivityScenario<GamePrototypeActivity>,
) {
    private fun node(tag: String) = ui.onNodeWithTag(tag, useUnmergedTree = true)
    private fun bounds(tag: String) = node(tag).fetchSemanticsNode().boundsInRoot
    private fun ime(): Boolean {
        var shown = false
        host.onActivity {
            shown = ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == true
        }
        return shown
    }

    private val scroll by lazy {
        node("game-input-row").onAncestors()
            .filter(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))[0]
    }

    private fun position() = scroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

    private fun trace(stage: String) {
        val tags = listOf("game-viewport", "game-score", "game-hint", "city-input", "city-submit")
        val boxes = tags.associateWith { runCatching { bounds(it) }.getOrNull() }
        val editor = node("city-input").fetchSemanticsNode().config
        val details = "$boxes scroll=${runCatching { position() }.getOrNull()} ime=${ime()} " +
            "text=${editor[SemanticsProperties.EditableText]} cursor=${editor[SemanticsProperties.TextSelectionRange]} " +
            "focus=${editor[SemanticsProperties.Focused]}"
        host.onActivity {
            Log.i("CityInputTest", "$stage orientation=${it.resources.configuration.orientation} events=${it.eventCount} last=${it.lastEvent} $details")
        }
    }

    private fun settle(tag: String) {
        var last: List<Any>? = null
        var since = 0L
        ui.waitUntil(10000) {
            val current = listOf(bounds("game-viewport"), bounds("game-score"), bounds(tag), position(), ime())
            val now = SystemClock.uptimeMillis()
            if (current != last) {
                last = current
                since = now
            }
            now - since >= 200
        }
    }

    // Compose clips at the viewport but cannot infer occlusion by the pinned score.
    private fun exposed(tag: String): Rect {
        val viewport = bounds("game-viewport")
        val score = bounds("game-score")
        val target = bounds(tag).intersect(viewport)
        return if (score.overlaps(target)) target.copy(top = score.bottom) else target
    }

    private fun reveal(tag: String): Rect {
        node(tag).performScrollTo()
        settle(tag)
        var area = exposed(tag)
        if (area.isEmpty || !area.contains(bounds(tag).center)) {
            val direction = if (tag == "game-hint") -1f else 1f
            val delta = direction * bounds("game-viewport").height
            scroll.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, delta) }
            settle(tag)
            area = exposed(tag)
        }
        check(!area.isEmpty) { "$tag is obscured: $area" }
        return area
    }

    private fun tap(tag: String) {
        val point = reveal(tag).center
        trace("tap $tag at $point")
        val local = point - bounds("game-viewport").topLeft
        node("game-viewport").performTouchInput { click(local) }
    }

    private fun editor(text: String) {
        val config = node("city-input").assertIsFocused().fetchSemanticsNode().config
        assertEquals(text, config[SemanticsProperties.EditableText].text)
        assertEquals(TextRange(text.length), config[SemanticsProperties.TextSelectionRange])
        assertTrue(ime())
    }

    fun correct() = diagnosed {
        assertTrue(ime())
        trace("before correction")
        tap("game-hint")
        reveal("city-input")
        check(!exposed("city-submit").isEmpty)
        node("city-submit").assertIsDisplayed()
        editor("Рыбинск")
        host.onActivity {
            assertEquals("Hint", it.lastEvent)
            assertEquals(1, it.eventCount)
            assertEquals(2, it.snapshot.history.size)
        }
    }

    private fun diagnosed(block: () -> Unit) {
        try {
            block()
        } catch (failure: Throwable) {
            runCatching { trace("failure") }.exceptionOrNull()?.let(failure::addSuppressed)
            throw failure
        }
    }

    private fun busy(initial: String) {
        // Prove both commands reach the editor before testing rejection on the same connection.
        val before = eventCount()
        lateinit var connection: android.view.inputmethod.InputConnection
        host.onActivity {
            connection = checkNotNull(it.liveInputConnection)
            assertTrue(connection.commitText("а", 1))
        }
        ui.waitForIdle()
        editor(initial + "а")
        host.onActivity {
            assertEquals("Draft:${initial}а", it.lastEvent)
            connection.deleteSurroundingText(1, 0)
        }
        ui.waitForIdle()
        editor(initial)
        host.onActivity { assertTrue(connection.performEditorAction(EditorInfo.IME_ACTION_DONE)) }
        ui.waitForIdle()
        host.onActivity {
            assertEquals("Submit:$initial", it.lastEvent)
            assertEquals(before + 3, it.eventCount)
            it.snapshot = it.snapshot.copy(canEdit = false, canSubmit = false, hint = null, message = "Подождите…")
        }
        node("city-input").assertIsNotEnabled()
        node("city-submit").assertIsNotEnabled()
        host.onActivity {
            assertSame("The positive control must exercise the current connection", connection, it.liveInputConnection)
            assertTrue(connection.commitText("ЗАПРЕЩЕНО", 1))
            assertTrue(connection.performEditorAction(EditorInfo.IME_ACTION_DONE))
        }
        ui.waitForIdle()
        editor(initial)
        host.onActivity { assertEquals(before + 3, it.eventCount) }
    }

    private fun eventCount(): Int {
        var count = 0
        host.onActivity { count = it.eventCount }
        return count
    }

    fun run(correction: Boolean, blocking: Boolean) {
        lateinit var probe: CityImeFrames
        host.onActivity { probe = CityImeFrames(it.window.decorView).also { it.start() } }
        try {
            diagnosed {
                node("city-input").performScrollTo().performClick()
                ui.waitUntil(10000) { probe.shown.get() }
                ui.awaitFrames(probe)
                probe.record.set(true)
                if (correction) {
                    node("game-hint").assertHeightIsAtLeast(48.dp)
                    correct()
                    ui.waitUntil(10000) {
                        node("city-input-label").isDisplayed() && abs(bounds("city-input").top - bounds("city-input-label").center.y) <= 2f
                    }
                    tap("city-submit")
                    host.onActivity { assertEquals("Submit:Рыбинск", it.lastEvent) }
                    node("city-input").performImeAction()
                    host.onActivity { assertEquals(3, it.eventCount) }
                }
                if (blocking) busy(if (correction) "Рыбинск" else "Рыбинк")
                if (blocking && correction) {
                    host.onActivity { it.snapshot = it.snapshot.copy(history = GameFixtures.state("long-history").history) }
                    node("game-history").performScrollTo().performScrollToIndex(0)
                    host.onActivity { it.snapshot = it.snapshot.copy(message = "Проверяем варианты…") }
                    node("move-0").assertIsDisplayed()
                    host.onActivity { it.snapshot = it.snapshot.copy(history = it.snapshot.history + PlayedCity("Рим", LetterRange(2, 3))) }
                    ui.waitUntil(10000) { node("move-42").isDisplayed() }
                }
                ui.awaitFrames(probe)
                assertFalse("IME hidden during callback/reflow", probe.hidden.get())
                probe.record.set(false)
                Espresso.pressBack()
                ui.waitUntil(10000) { !probe.shown.get() }
                host.onActivity { it.snapshot = it.snapshot.copy(canEdit = true, canSubmit = true, hint = "Рим") }
                val count = eventCount()
                tap("game-hint")
                tap("city-submit")
                host.onActivity {
                    assertEquals(count + 2, it.eventCount)
                    assertEquals("Submit:Рим", it.lastEvent)
                }
                ui.awaitFrames(probe)
                assertFalse(probe.shown.get())
            }
        } finally {
            host.onActivity { probe.stop() }
        }
    }
}

internal class CityImeFrames(private val root: View) : Choreographer.FrameCallback {
    val shown = AtomicBoolean()
    val record = AtomicBoolean()
    val hidden = AtomicBoolean()
    val count = AtomicInteger()
    private val choreographer = Choreographer.getInstance()
    fun start() = choreographer.postFrameCallback(this)
    fun stop() = choreographer.removeFrameCallback(this)
    override fun doFrame(frameTimeNanos: Long) {
        val visible = ViewCompat.getRootWindowInsets(root)?.isVisible(WindowInsetsCompat.Type.ime()) == true
        shown.set(visible)
        if (record.get() && !visible) hidden.set(true)
        count.incrementAndGet(); choreographer.postFrameCallback(this)
    }
}
internal fun ComposeTestRule.awaitFrames(probe: CityImeFrames) { val next = probe.count.get() + 8; waitUntil(10000) { probe.count.get() >= next } }

internal fun ComposeTestRule.checkCityInput(
    correctionHost: Boolean, landscape: Boolean = false, correction: Boolean = true, blocking: Boolean = true,
) {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val intent = Intent(context, GamePrototypeActivity::class.java)
        .putExtra("fixture", "hint")
        .putExtra("recordInputConnection", true)
        .putExtra("previewOrientation", if (landscape) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
    if (correctionHost) intent.putExtra("correction", true)
    // Only the fixture Activity requests rotation. Closing the scenario releases the request.
    ActivityScenario.launch<GamePrototypeActivity>(intent).use { scenario ->
        val expected = if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
        waitUntil(10000) {
            var ready = false
            scenario.onActivity { ready = it.resources.configuration.orientation == expected }
            ready
        }
        waitForIdle()
        CityInputScenario(this, scenario).run(correction, blocking)
    }
}
