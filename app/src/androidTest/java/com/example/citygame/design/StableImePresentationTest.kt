package com.example.citygame.design

import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.runtime.CompositionLocalProvider
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.example.citygame.ui.game.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class StableImePresentationTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val ins get() = InstrumentationRegistry.getInstrumentation()
    private fun node(tag: String) = ui.onNodeWithTag(tag, useUnmergedTree = true)
    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(command))
        .bufferedReader().use { it.readText().trim() }
    private fun host(base: Int = 0, fixture: String = "three-lines", block: (ActivityScenario<GamePrototypeActivity>) -> Unit) {
        ActivityScenario.launch<GamePrototypeActivity>(Intent(ins.targetContext, GamePrototypeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
            .putExtra("stableResize", true).putExtra("recordFrames", true).putExtra("baseHeight", base)
            .putExtra("fixture", fixture)).use(block)
    }
    private fun frames(s: ActivityScenario<GamePrototypeActivity>): List<ImeFrame> {
        var result = emptyList<ImeFrame>(); s.onActivity { result = it.resizeModel!!.frames.toList() }; return result
    }
    private fun capture(s: ActivityScenario<GamePrototypeActivity>, name: String, controlled: Boolean) {
        // The recorder already includes the first placement. Wait only for screenshot pixels:
        // semantics can exist before the Android window has drawn its first buffer.
        ins.waitForIdleSync(); SystemClock.sleep(600)
        val evidence = "country-caption-evidence"
        val root = File(ins.targetContext.getExternalFilesDir(null), evidence).apply { mkdirs() }
        val list = JSONArray()
        for (f in frames(s)) list.put(JSONObject().put("timeNanos", f.timeNanos).put("phase", f.phase)
            .put("scenario", f.scenario).put("available", f.available).put("offsets", JSONArray(f.offsets))
            .put("scroll", f.scroll).put("generation", f.generation).put("originY", f.originY.toDouble()))
        val data = JSONObject().put("controlled", controlled).put("api", Build.VERSION.SDK_INT)
            .put("model", Build.MODEL).put("frames", list)
        val bounds = JSONObject()
        for (tag in listOf("game-history", "city-input", "city-submit")) {
            val r = node(tag).fetchSemanticsNode().boundsInRoot
            bounds.put(tag, JSONArray(listOf(r.left, r.top, r.right, r.bottom)))
        }
        data.put("bounds", bounds)
        File(root, "$name.json").writeText(data.toString(2))
        File(root, "$name.png").outputStream().use { ins.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
        shell("mkdir -p /data/local/tmp/$evidence")
        shell("cp ${root.absolutePath}/$name.json /data/local/tmp/$evidence/$name.json")
        shell("cp ${root.absolutePath}/$name.png /data/local/tmp/$evidence/$name.png")
    }
    private fun step(s: ActivityScenario<GamePrototypeActivity>, available: Int?, motion: ImeMotion) {
        s.onActivity { it.resizeHeightPx = available; it.motionOverride = motion }
        ui.mainClock.advanceTimeByFrame(); ui.waitForIdle()
    }
    @Test fun firstVisibleFrameAndFittingAStayStillThroughEveryControlledFrame() {
        for (base in listOf(0, 900)) host(base) { s ->
            // Recorder is attached before setContent: do not settle away the first visible placement.
            node("city-input").assertExists(); ui.waitForIdle()
            val initial = frames(s).first().offsets
            val origin = frames(s).first().originY
            repeat(16) { ui.mainClock.advanceTimeByFrame(); ui.waitForIdle() }
            assertTrue(frames(s).all { it.offsets == initial })
            assertTrue(frames(s).all { kotlin.math.abs(it.originY-origin) <= 1f })
            capture(s, "controlled-first-$base", true)
            val height = if (base == 0) 1200 else 1100
            for (a in listOf(1400, 1300, height)) step(s, a, ImeMotion(1500-a, 0, 1500-height))
            step(s, height, ImeMotion(1500-height, 1500-height, 1500-height))
            val before = frames(s).last().offsets
            assertEquals(initial, before)
            val writes = s.let { var n=0; it.onActivity { a -> n=a.resizeModel!!.cache.writes.size }; n }
            for (a in listOf(height+20, 1400, 1450)) step(s, a, ImeMotion(1500-a, 1500-height, 0))
            step(s, null, ImeMotion(0, 0, 0))
            assertTrue(frames(s).all { it.offsets == initial && it.scroll == 0 })
            s.onActivity { assertEquals(writes, it.resizeModel!!.cache.writes.size) }
            capture(s, "controlled-a-hide-$base", true)
        }
    }
    @Test fun bAndCFreezeUntilClosedAndRestoreOnce() = host(1000) { s ->
        node("city-input").assertExists(); ui.waitForIdle()
        val closed = frames(s).last()
        val original = closed.offsets
        var heights = emptyList<Int>(); s.onActivity { heights = it.resizeModel!!.controller.policy.placement!!.sectionHeights }
        val min = (8*ins.targetContext.resources.displayMetrics.density).toInt()
        val all = heights.sum()+5*min
        for (available in listOf(all-1, all-heights[1]-min-1)) {
            step(s, available, ImeMotion(800, 800, 800))
            ui.mainClock.advanceTimeBy(250); ui.waitForIdle()
            val open = frames(s).last()
            assertEquals(if (available == all - 1) ImeScenario.B else ImeScenario.C, open.scenario)
            assertEquals(1f, open.scale, 0f)
            s.onActivity { assertEquals(closed.scale, it.resizeModel!!.cache.imeCache.value.portraitScale) }
            if (open.scenario == ImeScenario.B) node("game-score").assertIsNotDisplayed()
            val start = frames(s).size
            for (a in listOf(available+20, 1300, 1400)) step(s, a, ImeMotion(400, 800, 0))
            assertTrue(frames(s).drop(start).all { it.offsets == open.offsets && it.scroll == open.scroll })
            assertTrue(frames(s).drop(start).all { kotlin.math.abs(it.originY-open.originY) <= 1f })
            capture(s, "controlled-${open.scenario}-closing", true)
            s.onActivity { assertEquals(closed.scale, it.resizeModel!!.cache.imeCache.value.portraitScale) }
            step(s, null, ImeMotion(0, 0, 0))
            ui.mainClock.advanceTimeBy(250); ui.waitForIdle()
            assertEquals(original, frames(s).last().offsets)
            assertEquals(closed.scale, frames(s).last().scale, 0f)
            assertEquals(closed.targetHeight, frames(s).last().targetHeight)
            node("game-score").assertIsDisplayed()
        }
    }
    @Test fun nativeImeTrajectoryHintAndSubmit() {
        val previous = shell("settings get secure show_ime_with_hard_keyboard")
        try {
            shell("settings put secure show_ime_with_hard_keyboard 1")
            host(900, "hint") { s ->
                node("city-input").assertExists(); ui.waitForIdle()
                capture(s, "native-first", false)
                node("city-input").performClick()
                ui.waitUntil(10000) { frames(s).lastOrNull()?.phase == ImePhase.Opened }
                ui.mainClock.advanceTimeBy(250); ui.waitForIdle()
                node("game-hint").performClick(); node("city-input").assertTextContains("Рыбинск").assertIsFocused()
                node("city-submit").performClick(); node("city-input").assertIsFocused()
                node("city-submit").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
                capture(s, "native-open", false)
                val before = frames(s).last(); val start = frames(s).size
                Espresso.pressBack()
                ui.waitUntil(10000) { frames(s).lastOrNull()?.phase == ImePhase.Closed }
                ui.mainClock.advanceTimeBy(250); ui.waitForIdle()
                val closing = frames(s).drop(start).filter { it.phase == ImePhase.Closing }
                assertTrue("Native transition must contain intermediate closing frames", closing.size >= 2)
                assertTrue(closing.all { it.offsets == before.offsets && it.scroll == before.scroll })
                assertTrue(closing.all { kotlin.math.abs(it.originY-before.originY) <= 1f })
                if (before.scenario == ImeScenario.A) assertEquals(before.offsets, frames(s).last().offsets)
                capture(s, "native-hidden", false)
                s.onActivity { assertEquals(2, it.eventCount) }
            }
        } finally {
            shell(if (previous == "null") "settings delete secure show_ime_with_hard_keyboard" else "settings put secure show_ime_with_hard_keyboard $previous")
        }
    }
    /** Run on the compact profile: native C must freeze its scrolled pose until Closed. */
    @Test fun nativeCompactCClosingFreezesScrolledPoseAndRestoresBase() = host(1000, "long-content") { s ->
        val previous = shell("settings get secure show_ime_with_hard_keyboard")
        try {
            shell("settings put secure show_ime_with_hard_keyboard 1")
            node("city-input").assertExists(); ui.waitForIdle()
            val original = frames(s).last().offsets
            node("city-input").performClick()
            ui.waitUntil(10000) { frames(s).lastOrNull()?.phase == ImePhase.Opened }
            ui.mainClock.advanceTimeBy(250); ui.waitForIdle()
            assertEquals("This scenario requires the compact profile", ImeScenario.C, frames(s).last().scenario)
            node("city-input").assertIsDisplayed()
            capture(s, "native-c-open", false)
            val before = frames(s).last(); val start = frames(s).size
            Espresso.pressBack()
            ui.waitUntil(10000) { frames(s).lastOrNull()?.phase == ImePhase.Closed }
            ui.mainClock.advanceTimeBy(250); ui.waitForIdle()
            val closing = frames(s).drop(start).filter { it.phase == ImePhase.Closing }
            assertTrue("Native C must include intermediate closing frames", closing.size >= 2)
            assertTrue(closing.all { it.offsets == before.offsets && it.scroll == before.scroll })
            assertTrue(closing.all { kotlin.math.abs(it.originY-before.originY) <= 1f })
            assertEquals(original, frames(s).last().offsets)
            capture(s, "native-c-hidden", false)
        } finally {
            shell(if (previous == "null") "settings delete secure show_ime_with_hard_keyboard" else "settings put secure show_ime_with_hard_keyboard $previous")
        }
    }
    @Test fun interruptedAnimationFreezesAndReopensFromShownPose() = host(1100) { s ->
        node("city-input").assertExists(); ui.waitForIdle()
        ui.mainClock.autoAdvance = false
        try {
            step(s, 930, ImeMotion(400,0,500))
            ui.mainClock.advanceTimeBy(64); ui.waitForIdle()
            val shown = frames(s).last().offsets
            val start = frames(s).size
            step(s, 950, ImeMotion(350,500,0))
            assertTrue(frames(s).drop(start).all { it.offsets == shown })
            val reopen = frames(s).size
            step(s, 900, ImeMotion(420,350,500))
            assertEquals(shown, frames(s).drop(reopen).first().offsets)
        } finally { ui.mainClock.autoAdvance = true }
        ui.waitForIdle()
        capture(s, "controlled-interrupted-reopen", true)
    }
    @Test fun largeFontCRemainsReachableAndHiddenBScoreIsAbsent() = host(1000, "long-content") { s ->
        s.onActivity { a -> a.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, 2f)) {
                GameContent(a.snapshot, {}, {}, {}, {}, {}, {}, resize = a.resizeModel!!.controller,
                    resizeViewportPx = 500, motionOverride = ImeMotion(1000,1000,1000))
            }
        } }
        ui.mainClock.advanceTimeBy(250); ui.waitForIdle()
        node("city-input").performScrollTo().performClick().assertIsFocused()
        node("city-submit").performScrollTo().assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        node("game-score").performScrollTo().assertIsDisplayed()
        node("game-history").performScrollTo().assertIsDisplayed()
        capture(s, "controlled-large-font-c", true)
    }
}
