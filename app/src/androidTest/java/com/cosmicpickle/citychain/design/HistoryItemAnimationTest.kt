package com.cosmicpickle.citychain.design

import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.*
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.domain.model.LetterRange
import com.cosmicpickle.citychain.ui.game.PlayedCity
import com.cosmicpickle.citychain.ui.game.HistoryItemDurationScale
import com.cosmicpickle.citychain.ui.game.HistoryFrame
import com.cosmicpickle.citychain.ui.game.HistoryPhase
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class HistoryItemAnimationTest {
    private val duration = object : MotionDurationScale { override var scaleFactor by mutableFloatStateOf(1f) }
    @get:Rule val ui = createEmptyComposeRule(effectContext = duration)
    private val ins get() = InstrumentationRegistry.getInstrumentation()
    private fun node(tag: String) = ui.onNodeWithTag(tag, useUnmergedTree = true)
    private fun step(ms: Long) { ui.mainClock.advanceTimeBy(ms); ui.waitForIdle() }
    private fun host(block: (ActivityScenario<GamePrototypeActivity>) -> Unit) {
        ActivityScenario.launch<GamePrototypeActivity>(Intent(ins.targetContext, GamePrototypeActivity::class.java)
            .putExtra("fixture", "ready")).use { scenario ->
            node("city-input").assertExists()
            // Activity/window transitions use real time, independently of mainClock.
            android.os.SystemClock.sleep(500)
            ui.waitForIdle()
            block(scenario)
        }
    }
    private fun capture(name: String): Bitmap {
        // Allow the Android draw/RenderThread to present the frozen Compose frame.
        android.os.SystemClock.sleep(150)
        ins.waitForIdleSync()
        val image = ins.uiAutomation.takeScreenshot()
        val dir = File(ins.targetContext.getExternalFilesDir(null), "history-item-animation").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return image
    }
    private fun ink(image: Bitmap, bounds: Rect): Long {
        var total = 0L
        for (y in bounds.top.toInt().coerceAtLeast(0) until bounds.bottom.toInt().coerceAtMost(image.height)) {
            for (x in bounds.left.toInt().coerceAtLeast(0) until bounds.right.toInt().coerceAtMost(image.width)) {
                val c = image.getPixel(x, y)
                total += 765 - Color.red(c) - Color.green(c) - Color.blue(c)
            }
        }
        return total
    }
    private val city get() = PlayedCity("Рим", LetterRange(2, 3), "Италия")

    private fun history(s: ActivityScenario<GamePrototypeActivity>): HistoryFrame {
        var result: HistoryFrame? = null
        s.onActivity { result = it.historyFrame }
        return requireNotNull(result)
    }
    private fun until(s: ActivityScenario<GamePrototypeActivity>, condition: (HistoryFrame) -> Boolean) {
        repeat(1000) { step(16); if (condition(history(s))) return }
        fail("History transition did not finish: ${history(s)}")
    }

    @Test fun scrollThenRevealEveryQueuedMoveWithoutDelayingScoreOrDuplicatingSemantics() = host { s ->
        s.onActivity { it.snapshot = GameFixtures.state("long-history") }
        ui.waitForIdle()
        node("game-history").performScrollToIndex(0)
        ui.mainClock.autoAdvance = false
        val first = 42
        val names = listOf("Рим", "Милан", "Петропавловск-Камчатский")
        s.onActivity { a -> a.snapshot = a.snapshot.copy(score = 1500,
            history = a.snapshot.history + PlayedCity(names[0], LetterRange(2, 3), "Италия")) }
        until(s) { it.phase == HistoryPhase.ScrollToTail }
        node("move-name-$first").assertDoesNotExist()
        node("game-score").assertContentDescriptionContains(com.cosmicpickle.citychain.ui.game.groupedScore(1500), substring = true)
        capture("two-phase-scroll").recycle()
        // Another accepted move arrives while the first is still scrolling.
        s.onActivity { a -> a.snapshot = a.snapshot.copy(history = a.snapshot.history + PlayedCity(names[1], LetterRange(4, 5), "Италия")) }
        until(s) { it.phase == HistoryPhase.Reveal }
        assertEquals(first, history(s).presentedCount)
        node("move-name-${first + 1}").assertDoesNotExist()
        step(96)
        capture("two-phase-reveal-first").recycle()
        s.onActivity { a -> a.snapshot = a.snapshot.copy(history = a.snapshot.history + PlayedCity(names[2], LetterRange(names[2].length - 1, names[2].length), "Россия")) }
        for (index in first..first + 2) {
            until(s) { it.phase == HistoryPhase.Reveal && it.presentedCount == index }
            step(64) // Enter-transition content is composed on the following frame.
            node("move-name-$index").assertTextEquals(names[index - first])
            node("move-name-${index + 1}").assertDoesNotExist()
            ui.onAllNodesWithText(names[index - first]).assertCountEquals(1)
            step(160)
            capture("two-phase-reveal-$index").recycle()
            until(s) { it.phase == HistoryPhase.Commit && it.presentedCount == index + 1 }
            capture("two-phase-commit-$index").recycle()
        }
        until(s) { it.phase == HistoryPhase.Idle && it.presentedCount == 45 }
        node("move-name-44").assertIsDisplayed()
        ui.mainClock.autoAdvance = true
        node("game-history").performScrollToIndex(0)
        node("move-name-0").assertIsDisplayed()
    }

    @Test fun gestureAndRecreationDoNotReplayAnEntryOrLoseQueuedMoves() = host { s ->
        s.onActivity { it.snapshot = GameFixtures.state("long-history") }
        ui.waitForIdle()
        ui.mainClock.autoAdvance = false
        s.onActivity { it.snapshot = it.snapshot.copy(history = it.snapshot.history + city) }
        until(s) { it.phase == HistoryPhase.Reveal }
        s.onActivity { it.snapshot = it.snapshot.copy(history = it.snapshot.history + PlayedCity("Милан", LetterRange(4, 5), "Италия")) }
        node("game-history").performTouchInput { down(center); moveBy(androidx.compose.ui.geometry.Offset(0f, 100f)) }
        step(16) // Release before Commit completes; the gesture must still win.
        node("game-history").performTouchInput { advanceEventTime(200); up() }
        until(s) { it.phase == HistoryPhase.Idle && it.presentedCount == 44 }
        node("move-name-43").assertTextEquals("Милан").assertIsDisplayed()
        ui.mainClock.autoAdvance = true
        node("game-history").performScrollToIndex(0)
        s.recreate()
        node("move-name-0").assertIsDisplayed()
        // This static Activity reloads its ready fixture on recreation; the
        // presentation must use that supplied baseline, without replaying it.
        assertEquals(GameFixtures.state("ready").history.size, history(s).presentedCount)
        assertEquals(HistoryPhase.Idle, history(s).phase)
        s.onActivity { it.snapshot = GameFixtures.state("long-history").copy(sessionId = "after-recreate") }
        ui.waitForIdle()
        node("game-history").performScrollToIndex(0)
        ui.mainClock.autoAdvance = false
        s.onActivity { it.snapshot = it.snapshot.copy(history = it.snapshot.history + city) }
        until(s) { it.phase == HistoryPhase.ScrollToTail }
        s.onActivity { it.snapshot = GameFixtures.state("ready").copy(sessionId = "fresh", history = listOf(city)) }
        step(2000)
        node("move-name-0").assertTextEquals("Рим").assertIsDisplayed()
        node("move-name-1").assertDoesNotExist()
    }

    @Test fun tallEntryKeepsItsBottomAnchoredAcrossCommit() = host { s ->
        ui.mainClock.autoAdvance = false
        val title = List(4) { "Петропавловск-Камчатский" }.joinToString(" ")
        s.onActivity { it.snapshot = it.snapshot.copy(history = it.snapshot.history + PlayedCity(title,
            LetterRange(title.length - 1, title.length), "Россия")) }
        until(s) { it.phase == HistoryPhase.Commit }
        val frame = history(s)
        assertTrue(frame.items.single { it.index == 2 }.height > frame.viewport)
        val before = node("move-caption-2").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        capture("two-phase-tall-commit").recycle()
        until(s) { it.phase == HistoryPhase.Idle }
        val after = node("move-caption-2").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(before.bottom, after.bottom, 1f)
        assertEquals(before.left, after.left, 1f)
        capture("two-phase-tall-idle").recycle()
    }

    @Test fun appendedPairHasAnIntermediateFrameAndSettlesWithoutChangingOtherComponents() = host { s ->
        for (count in listOf(1, 2)) {
            ui.mainClock.autoAdvance = false
            s.onActivity { it.snapshot = GameFixtures.state("ready").copy(sessionId = "motion-$count",
                history = GameFixtures.state("ready").history.take(count)) }
            step(2000) // Complete the new session's initial positioning before append.
            val tags = listOf("game-history", "game-score", "game-feedback", "city-input", "city-submit")
            val before = tags.map { node(it).fetchSemanticsNode().boundsInRoot }
            val baseline = capture("append-$count-before")
            s.onActivity { it.snapshot = it.snapshot.copy(history = it.snapshot.history + city) }
            // Default springs have no fixed duration: inspect several actual frames
            // rather than assuming an arbitrary timestamp is their midpoint.
            val samples = (1..kotlin.math.ceil(12 * HistoryItemDurationScale).toInt()).map { frame ->
                step(16)
                capture("append-$count-frame-$frame")
            }
            step(2000)
            val settled = capture("append-$count-settled")
            for (tag in listOf("move-name-$count", "move-caption-$count")) {
                val bounds = node(tag).fetchSemanticsNode().boundsInRoot
                val originalInk = ink(baseline, bounds)
                val finalInk = ink(settled, bounds)
                // An older row can pass through this area during placement, so the
                // intermediate ink may be greater OR less than the final ink.
                val amounts = samples.map { ink(it, bounds) }
                assertTrue("Expected a frame distinct from both endpoints for $tag: $originalInk -> $amounts -> $finalInk",
                    amounts.any { kotlin.math.abs(it - finalInk) > finalInk * .05 &&
                        kotlin.math.abs(it - originalInk) > finalInk * .05 })
                assertTrue(finalInk > 0)
            }
            node("move-name-$count").assertTextEquals("Рим").assertIsDisplayed()
            node("move-caption-$count").assertTextEquals("Италия").assertIsDisplayed()
            assertEquals(before, tags.map { node(it).fetchSemanticsNode().boundsInRoot })
            baseline.recycle(); samples.forEach { it.recycle() }; settled.recycle()
            ui.mainClock.autoAdvance = true
        }
    }

    @Test fun rapidAppendManualScrollAndNewSessionKeepHistoryWithMotionDisabled() = host { s ->
        s.onActivity { it.snapshot = GameFixtures.state("long-history") }
        ui.waitForIdle()
        ui.mainClock.autoAdvance = false
        s.onActivity { it.snapshot = it.snapshot.copy(history = it.snapshot.history + city) }
        step(64) // A second update supersedes a still-running automatic scroll.
        var movingLast = 0
        s.onActivity {
            it.snapshot = it.snapshot.copy(history = it.snapshot.history + listOf(city, city))
            movingLast = it.snapshot.history.lastIndex
        }
        step(2000)
        node("move-name-$movingLast").assertTextEquals("Рим").assertIsDisplayed()
        node("move-caption-$movingLast").assertTextEquals("Италия").assertIsDisplayed()
        ui.mainClock.autoAdvance = true
        duration.scaleFactor = 0f
        node("game-history").performScrollToIndex(0)
        node("move-0").assertIsDisplayed()
        s.onActivity { it.snapshot = it.snapshot.copy(message = "Другое сообщение", draft = "Черновик") }
        node("move-0").assertIsDisplayed()
        var last = 0
        s.onActivity {
            repeat(3) { _ -> it.snapshot = it.snapshot.copy(history = it.snapshot.history + city) }
            last = it.snapshot.history.lastIndex
        }
        ui.waitForIdle()
        node("move-name-$last").assertTextEquals("Рим").assertIsDisplayed()
        node("move-caption-$last").assertTextEquals("Италия").assertIsDisplayed()
        node("move-${last + 1}").assertDoesNotExist()
        node("game-history").performScrollToIndex(0)
        node("move-0").assertIsDisplayed()
        s.onActivity { it.snapshot = GameFixtures.state("ready").copy(sessionId = "fresh", history = listOf(city)) }
        node("move-name-0").assertTextEquals("Рим").assertIsDisplayed()
        node("move-1").assertDoesNotExist()
    }

    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
        ins.uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText().trim() }

    @Test fun portraitAndLandscapeAppendPreserveKeyboardFocusAndLayout() {
        val old = shell("settings get secure show_ime_with_hard_keyboard")
        try {
            shell("settings put secure show_ime_with_hard_keyboard 1")
            host { s ->
                for (orientation in listOf(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)) {
                    s.onActivity { it.requestedOrientation = orientation }
                    ui.waitForIdle()
                    var root: android.view.View? = null
                    s.onActivity { root = it.window.decorView }
                    fun ime() = ViewCompat.getRootWindowInsets(root!!)?.isVisible(WindowInsetsCompat.Type.ime()) == true
                    for (keyboard in listOf(false, true)) {
                        if (keyboard) {
                            node("city-input").performClick()
                            ui.waitUntil(10000) { ime() }
                            // Let the platform IME resize finish; it uses the Android clock.
                            android.os.SystemClock.sleep(500); ui.waitForIdle()
                            node("city-input").assertIsFocused()
                        }
                        val input = node("city-input").fetchSemanticsNode().boundsInRoot
                        val history = node("game-history").fetchSemanticsNode().boundsInRoot
                        s.onActivity { it.snapshot = it.snapshot.copy(history = it.snapshot.history + city) }
                        ui.waitForIdle()
                        var index = 0
                        s.onActivity { index = it.snapshot.history.lastIndex }
                        node("move-name-$index").assertTextEquals("Рим")
                        node("move-caption-$index").assertTextEquals("Италия")
                        // Existing compact IME layouts may clip the history while
                        // bringing the focused editor into view; do not scroll it here.
                        if (!keyboard) node("move-name-$index").assertIsDisplayed()
                        assertEquals(input, node("city-input").fetchSemanticsNode().boundsInRoot)
                        assertEquals(history, node("game-history").fetchSemanticsNode().boundsInRoot)
                        if (keyboard) { assertTrue(ime()); node("city-input").assertIsFocused() }
                        capture("orientation-$orientation-ime-$keyboard").recycle()
                    }
                    s.onActivity { WindowCompat.getInsetsController(it.window, it.window.decorView).hide(WindowInsetsCompat.Type.ime()) }
                    ui.waitUntil(10000) { !ime() }
                }
            }
        } finally {
            shell(if (old == "null") "settings delete secure show_ime_with_hard_keyboard" else "settings put secure show_ime_with_hard_keyboard $old")
            assertEquals(old, shell("settings get secure show_ime_with_hard_keyboard"))
        }
    }
}
