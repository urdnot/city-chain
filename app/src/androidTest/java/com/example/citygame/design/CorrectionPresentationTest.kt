package com.example.citygame.design

import android.content.Intent
import android.os.ParcelFileDescriptor
import android.view.Choreographer
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.example.citygame.domain.model.LetterRange
import com.example.citygame.ui.game.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class CorrectionPresentationTest {
    @get:Rule val ui = createEmptyComposeRule()
    private fun node(tag: String) = ui.onNodeWithTag(tag, useUnmergedTree = true)
    private fun host(fixture: String = "ready", block: (ActivityScenario<GamePrototypeActivity>) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ActivityScenario.launch<GamePrototypeActivity>(Intent(context, GamePrototypeActivity::class.java).putExtra("fixture", fixture).putExtra("correction", true)).use {
            node("city-input").assertExists(); block(it)
        }
    }
    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText().trim() }
    private fun softIme(block: () -> Unit) {
        val previous = shell("settings get secure show_ime_with_hard_keyboard")
        try { shell("settings put secure show_ime_with_hard_keyboard 1"); block() }
        finally {
            shell(if (previous == "null") "settings delete secure show_ime_with_hard_keyboard" else "settings put secure show_ime_with_hard_keyboard $previous")
            assertEquals(previous, shell("settings get secure show_ime_with_hard_keyboard"))
        }
    }
    private class Frames(private val root: View) : Choreographer.FrameCallback {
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
    private fun frames(probe: Frames) { val next = probe.count.get() + 8; ui.waitUntil(10000) { probe.count.get() >= next } }
    private fun labelStaysOnOutline() {
        // IME window animations run outside Compose's clock; sample a matching settled frame.
        ui.waitUntil(10000) {
            val label = node("city-input-label").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val editor = node("city-input").fetchSemanticsNode().boundsInRoot
            kotlin.math.abs(editor.top - label.center.y) <= 2f
        }
    }
    @Test fun baselineGeometryAccessibilityAndDistinctCallbacks() = host { scenario ->
        scenario.onActivity {
            assertFalse("Prototype starts with keyboard closed", ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == true)
        }
        node("city-input").assertIsNotFocused()
        labelStaysOnOutline()
        ui.onNodeWithText("Города").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        node("move-name-0").assertTextEquals("Волгоград").assertIsDisplayed()
        node("move-name-1").assertTextEquals("Днепр").assertIsDisplayed()
        val annotated = node("move-name-1").fetchSemanticsNode().config[SemanticsProperties.Text].single()
        assertEquals(4, annotated.spanStyles.single().start)
        assertEquals(5, annotated.spanStyles.single().end)
        val history = node("game-history").fetchSemanticsNode().boundsInRoot
        val score = node("game-score").assertTextEquals("1000").fetchSemanticsNode().boundsInRoot
        val message = node("game-message").fetchSemanticsNode().boundsInRoot
        val input = node("city-input").fetchSemanticsNode().boundsInRoot
        assertTrue(history.bottom <= score.top && score.bottom <= message.top && message.bottom <= input.top)
        listOf("В главное меню", "Закрыть приложение", "Подтвердить город").forEach {
            ui.onNodeWithContentDescription(it).assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        }
        node("city-input").performTextReplacement("Тест")
        labelStaysOnOutline()
        ui.onNodeWithContentDescription("Очистить город").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        node("city-input").assertTextContains("")
        labelStaysOnOutline()
        ui.onNodeWithContentDescription("В главное меню").performClick()
        scenario.onActivity { assertEquals("Back", it.lastEvent) }
        ui.onNodeWithContentDescription("Закрыть приложение").performClick()
        scenario.onActivity { assertEquals("Close", it.lastEvent) }
    }

    @Test fun historyEmptyOneTwoAppendAndReflowKeepFullNames() = host { scenario ->
        val original = GameFixtures.state("ready")
        for (count in 0..2) {
            scenario.onActivity { it.snapshot = original.copy(history = original.history.take(count)) }
            if (count > 0) node("move-name-${count - 1}").assertIsDisplayed()
            node("move-$count").assertDoesNotExist()
        }
        scenario.onActivity { it.snapshot = GameFixtures.state("long-history") }
        node("move-41").assertIsDisplayed()
        node("game-history").performScrollToIndex(0)
        node("move-0").assertIsDisplayed()
        node("city-input").performTextReplacement("Новый черновик")
        scenario.onActivity { it.snapshot = it.snapshot.copy(hint = "Рыбинск") }
        node("move-0").assertIsDisplayed()
        for (name in listOf("Астрахань", "Нью-Йорк", "Казань")) {
            scenario.onActivity { it.snapshot = it.snapshot.copy(history = it.snapshot.history + PlayedCity(name, LetterRange(0, 1))) }
        }
        node("move-44").assertIsDisplayed()
        node("move-name-44").assertTextEquals("Казань")
        scenario.onActivity { it.snapshot = original.copy(sessionId = "new", history = original.history.take(1)) }
        node("move-0").assertIsDisplayed(); node("move-1").assertDoesNotExist()
    }

    @Test fun manualHistorySurvivesRecreation() = host("long-history") { scenario ->
        node("move-41").assertIsDisplayed()
        node("game-history").performScrollToIndex(0)
        scenario.recreate()
        node("move-0").assertIsDisplayed()
        scenario.onActivity { it.snapshot = it.snapshot.copy(history = it.snapshot.history + PlayedCity("Рим", LetterRange(2, 3))) }
        node("move-42").assertIsDisplayed()
    }

    @Test fun realMeasuredFitBoundariesAndLatestScoreRecovery() = host { scenario ->
        var height by mutableStateOf(650.dp)
        var ime by mutableStateOf(true)
        var score by mutableLongStateOf(1000)
        var report: GameLayoutInfo? = null
        var density = 1f
        scenario.onActivity { it.setContent {
            density = LocalDensity.current.density
            Box(Modifier.height(height)) {
                GameContent(GameFixtures.state("ready").copy(score = score), {}, {}, {}, {}, {}, {}, presentation = GamePresentation.CorrectionPreview, imeOverride = ime, onLayout = { measured -> report = measured })
            }
        } }
        ui.waitForIdle()
        fun viewport(target: Int) {
            ui.runOnIdle { height += ((target - report!!.viewport) / density).dp }
            ui.waitForIdle()
            assertTrue(kotlin.math.abs(target - report!!.viewport) <= 2)
        }
        fun balanced() {
            val view = node("game-viewport").fetchSemanticsNode().boundsInRoot
            val history = node("game-history").fetchSemanticsNode().boundsInRoot
            val button = node("city-submit").fetchSemanticsNode().boundsInRoot
            assertEquals(history.top - view.top, view.bottom - button.bottom, 1f)
        }
        viewport(report!!.compactWithScore + (16 * density).toInt() * 5 + 5)
        assertEquals(GameLayoutMode.FullBalanced, report!!.mode)
        balanced()
        viewport(report!!.compactWithScore)
        assertEquals(GameLayoutMode.CompactBalanced, report!!.mode)
        balanced()
        node("game-score").assertIsDisplayed()
        viewport(report!!.compactWithScore - 3)
        assertEquals(GameLayoutMode.WithoutScoreBalanced, report!!.mode)
        assertFalse(report!!.scrollable)
        balanced()
        ui.runOnIdle { score = 2000 }
        viewport(report!!.compactWithoutScore)
        assertEquals(GameLayoutMode.WithoutScoreBalanced, report!!.mode)
        viewport(report!!.compactWithoutScore - 3)
        assertEquals(GameLayoutMode.FullScroll, report!!.mode)
        assertTrue(report!!.scrollable)
        node("game-score").performScrollTo().assertTextEquals("2000")
        node("city-submit").performScrollTo().assertIsDisplayed()
        ui.runOnIdle { score = Long.MAX_VALUE; ime = false; height = 650.dp }
        node("game-score").assertTextEquals(Long.MAX_VALUE.toString()).assertIsDisplayed()
        assertEquals(GameLayoutMode.Full, report!!.mode)
        val naturalHeight = report!!.contentHeight
        ui.runOnIdle { ime = true }
        viewport(naturalHeight)
        assertEquals(GameLayoutMode.Stable, report!!.mode)
        balanced()
    }

    @Test fun hintDoesNotSubmitAndBusyRejectsEditsWithoutLosingIme() = softIme {
        host("hint") { scenario ->
            lateinit var probe: Frames
            scenario.onActivity { probe = Frames(it.window.decorView).also { it.start() } }
            try {
                node("city-input").performClick()
                ui.waitUntil(10000) { probe.shown.get() }; frames(probe); probe.record.set(true)
                node("game-hint").assertHeightIsAtLeast(48.dp).performClick()
                node("city-input").assertTextContains("Рыбинск").assertIsFocused()
                labelStaysOnOutline()
                scenario.onActivity { assertEquals("Hint", it.lastEvent); assertEquals(1, it.eventCount); assertEquals(2, it.snapshot.history.size) }
                node("city-submit").performClick()
                scenario.onActivity { assertEquals("Submit:Рыбинск", it.lastEvent) }
                node("city-input").performImeAction()
                scenario.onActivity { assertEquals(3, it.eventCount); it.snapshot = it.snapshot.copy(canEdit = false, canSubmit = false, hint = null, message = "Подождите…") }
                node("city-input").performTextInput("ЗАПРЕЩЕНО")
                node("city-input").performImeAction()
                node("city-submit").assertIsNotEnabled()
                scenario.onActivity { assertEquals(3, it.eventCount) }
                node("city-input").assertTextContains("Рыбинск").assertIsFocused()
                scenario.onActivity { it.snapshot = it.snapshot.copy(history = GameFixtures.state("long-history").history) }
                node("game-history").performScrollToIndex(0)
                scenario.onActivity { it.snapshot = it.snapshot.copy(message = "Проверяем варианты…") }
                node("move-0").assertIsDisplayed()
                scenario.onActivity { it.snapshot = it.snapshot.copy(history = it.snapshot.history + PlayedCity("Рим", LetterRange(2, 3))) }
                node("move-42").assertIsDisplayed()
                frames(probe); assertFalse("IME hidden during callback/reflow", probe.hidden.get())
                probe.record.set(false)
                Espresso.pressBack(); ui.waitUntil(10000) { !probe.shown.get() }
                scenario.onActivity { it.snapshot = it.snapshot.copy(canEdit = true, canSubmit = true, hint = "Рим") }
                node("game-hint").performClick()
                node("city-submit").performClick()
                frames(probe); assertFalse(probe.shown.get())
            } finally { scenario.onActivity { probe.stop() } }
        }
    }

    @Test fun largeFontLongNamesAndRealImeFinalScrollKeepEditor() = softIme {
        host("long-content") { scenario ->
            var scale by mutableFloatStateOf(1.3f)
            var report: GameLayoutInfo? = null
            scenario.onActivity { it.setContent {
                val original = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(original.density, scale)) {
                    var draft by remember { mutableStateOf("Черновик") }
                    GameContent(GameFixtures.state("long-content").copy(draft = draft), { draft = it }, {}, {}, {}, {}, {}, presentation = GamePresentation.CorrectionPreview, onLayout = { measured -> report = measured })
                }
            } }
            lateinit var probe: Frames
            scenario.onActivity { probe = Frames(it.window.decorView).also { it.start() } }
            try {
                node("city-input").performScrollTo().performClick()
                ui.waitUntil(10000) { probe.shown.get() }; frames(probe); probe.record.set(true)
                ui.runOnIdle { scale = 2f }
                ui.waitForIdle(); frames(probe)
                assertEquals(GameLayoutMode.FullScroll, report!!.mode)
                node("city-input").assertIsFocused().assertIsDisplayed()
                node("city-submit").assertIsDisplayed()
                node("city-input").performTextInput("X")
                assertFalse("IME hidden during measured font reflow", probe.hidden.get())
                var keyboardTop = 0
                scenario.onActivity {
                    val root = it.window.decorView
                    val insets = ViewCompat.getRootWindowInsets(root)!!
                    keyboardTop = root.height - insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
                }
                assertTrue(node("city-submit").fetchSemanticsNode().boundsInRoot.bottom <= keyboardTop + 2)
                probe.record.set(false)
                Espresso.pressBack(); ui.waitUntil(10000) { !probe.shown.get() }
                node("game-score").performScrollTo().assertTextEquals(Long.MAX_VALUE.toString())
                node("game-history").performScrollTo().performScrollToIndex(0)
                node("move-name-0").assertTextEquals("Петропавловск-Камчатский")
            } finally { scenario.onActivity { probe.stop() } }
        }
    }

    @Test fun errorRetryAndSubmitArePresentationEventsOnly() {
        for (fixture in listOf("no-match", "wrong-letter", "retry", "busy")) host(fixture) { scenario ->
            val expected = GameFixtures.state(fixture)
            node("game-message").assertTextEquals(expected.message)
            if (fixture == "retry") ui.onNodeWithText("Повторить действие").performClick()
            else if (expected.canSubmit) node("city-submit").performClick()
            else node("city-submit").assertIsNotEnabled()
            scenario.onActivity { assertEquals(expected.history, it.snapshot.history); assertEquals(expected.score, it.snapshot.score) }
        }
    }
    @Test fun squareBoundsAndMarginsAcrossFontScalesAndWidths() = host { scenario ->
        var scale by mutableFloatStateOf(1f)
        var width by mutableStateOf(411.dp)
        scenario.onActivity { it.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
                Box(androidx.compose.ui.Modifier.width(width).testTag("controlled-width")) {
                    var draft by remember { mutableStateOf("") }
                    GameContent(GameFixtures.state("ready").copy(draft = draft), { draft = it }, {}, {}, {}, {}, {},
                        presentation = GamePresentation.CorrectionPreview)
                }
            }
        } }
        for (w in listOf(411.dp, 320.dp)) for (font in listOf(1f, 1.3f, 2f)) {
            ui.runOnIdle { width = w; scale = font }
            node("city-input").performScrollTo()
            fun geometry() {
                val inputNode = node("city-input").fetchSemanticsNode()
                val buttonNode = node("city-submit").fetchSemanticsNode()
                val bodyNode = node("controlled-width").fetchSemanticsNode()
                // All three bounds must be read in one UI frame while IME animates.
                ui.runOnIdle {
                    val input = inputNode.boundsInRoot
                    val button = buttonNode.boundsInRoot
                    val body = bodyNode.boundsInRoot
                    assertEquals(input.top, button.top, 1f); assertEquals(input.bottom, button.bottom, 1f)
                    assertEquals(button.width, button.height, 1f)
                    assertEquals(input.left - body.left, body.right - button.right, 1f)
                }
                node("city-submit").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
                labelStaysOnOutline()
            }
            geometry()
            node("city-input").performTextReplacement("Рыбинск")
            geometry()
            ui.onNodeWithContentDescription("Очистить город").performClick()
            geometry()
        }
    }

    @Test fun mixedHistoryFitsAndManualZoomFollowsPosition() = host("mixed-lines") { scenario ->
        node("move-name-0").assertTextEquals("Петропавловск-Камчатский").assertIsDisplayed()
        node("move-name-1").assertTextEquals("Рим").assertIsDisplayed()
        val height = node("game-history").fetchSemanticsNode().boundsInRoot.height
        val two = node("move-0").fetchSemanticsNode().boundsInRoot.height
        val one = node("move-1").fetchSemanticsNode().boundsInRoot.height
        assertTrue(height >= two + one - 1f)
        scenario.onActivity { it.snapshot = GameFixtures.state("mixed-reversed") }
        node("move-name-1").assertTextEquals("Петропавловск-Камчатский").assertIsDisplayed()
        scenario.onActivity { it.snapshot = GameFixtures.state("three-lines") }
        for (index in 0..2) node("move-$index").assertIsDisplayed()
        scenario.onActivity { it.snapshot = GameFixtures.state("long-history") }
        node("game-history").performScrollToIndex(3)
        var main: Int? = null
        scenario.onActivity { main = it.historyFrame!!.mainIndex; assertEquals(1000L, it.snapshot.score); assertEquals("р", it.snapshot.requiredLetter) }
        assertNotNull(main); assertTrue(main!! < 41)
        node("game-history").performTouchInput { swipeUp() }
        scenario.onActivity {
            assertTrue(it.historyFrame!!.items.all { row -> row.scale in (1f / 1.1f)..1f })
            assertEquals(0, it.eventCount)
        }
        scenario.onActivity { it.snapshot = GameFixtures.state("long-name") }
        node("game-history").performScrollToIndex(0)
        node("move-name-0").assertTextEquals("Сан-Хосе-де-лос-Арройос-Петропавловск-Камчатский")
    }

    @Test fun actualEditorFlagsAndCompositionRemainTextAndKeepGameHint() = softIme {
        host("hint") { scenario ->
            node("city-input").performClick()
            var flags: Pair<Int, Int>? = null
            ui.waitUntil(10000) { scenario.onActivity { flags = it.editorFlags }; flags != null }
            val input = flags!!.first
            assertEquals(android.text.InputType.TYPE_CLASS_TEXT, input and android.text.InputType.TYPE_MASK_CLASS)
            assertTrue(input and android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0)
            assertEquals(0, input and (android.text.InputType.TYPE_TEXT_FLAG_AUTO_CORRECT or android.text.InputType.TYPE_TEXT_FLAG_AUTO_COMPLETE))
            assertEquals(android.view.inputmethod.EditorInfo.IME_ACTION_DONE, flags!!.second and android.view.inputmethod.EditorInfo.IME_MASK_ACTION)
            node("city-input").performTextClearance()
            scenario.onActivity { activity ->
                fun editor(view: View): View? {
                    if (view.onCheckIsTextEditor()) return view
                    if (view is android.view.ViewGroup) for (index in 0 until view.childCount) editor(view.getChildAt(index))?.let { return it }
                    return null
                }
                val target = requireNotNull(editor(activity.window.decorView))
                val connection = requireNotNull(target.onCreateInputConnection(android.view.inputmethod.EditorInfo()))
                connection.setComposingText("Рыб", 1)
                connection.finishComposingText()
                connection.commitText("инск", 1)
            }
            node("city-input").assertTextContains("Рыбинск").assertIsFocused()
            node("game-hint").assertExists().performClick()
            scenario.onActivity { assertEquals("Hint", it.lastEvent); assertEquals(2, it.snapshot.history.size) }
            node("city-input").performImeAction()
            scenario.onActivity { assertEquals("Submit:Рыбинск", it.lastEvent) }
        }
    }
}
