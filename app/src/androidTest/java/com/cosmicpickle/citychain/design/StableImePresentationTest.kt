package com.cosmicpickle.citychain.design

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.runtime.CompositionLocalProvider
import androidx.activity.compose.setContent
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.ui.game.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class StableImePresentationTest {
    @get:Rule(order = 0) val animations = NativeAnimationSettings()
    @get:Rule(order = 1) val trace = ImeTrace()
    @get:Rule val ui = createEmptyComposeRule()
    private val ins get() = InstrumentationRegistry.getInstrumentation()
    private fun node(tag: String) = ui.onNodeWithTag(tag, useUnmergedTree = true)
    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(command))
        .bufferedReader().use { it.readText().trim() }
    private fun host(base: Int = 0, fixture: String = "three-lines", block: (ActivityScenario<GamePrototypeActivity>) -> Unit) {
        ActivityScenario.launch<GamePrototypeActivity>(Intent(ins.targetContext, GamePrototypeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
            .putExtra("stableResize", true).putExtra("recordFrames", true).putExtra("baseHeight", base)
            .apply {
                putExtra("previewOrientation", ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
                if (fixture == "battle") {
                    putExtra("shields", 4)
                    putExtra("slots", 5)
                    putExtra("longLength", true)
                }
            }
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
        ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand("screencap -p")).use { png ->
            File(root, "$name.png").outputStream().use { assertTrue(png.copyTo(it) > 0) }
        }
        shell("mkdir -p /data/local/tmp/$evidence")
        shell("cp ${root.absolutePath}/$name.json /data/local/tmp/$evidence/$name.json")
        shell("cp ${root.absolutePath}/$name.png /data/local/tmp/$evidence/$name.png")
    }
    private fun step(s: ActivityScenario<GamePrototypeActivity>, available: Int?, motion: ImeMotion) {
        s.onActivity { it.resizeHeightPx = available; it.motionOverride = motion }
        ui.mainClock.advanceTimeByFrame(); ui.waitForIdle()
    }
    @Test fun rotatedPortraitShowsSettledInputWithoutAnExtraSlide() = checkPortraitReturn(false)
    @Test fun rotatedPortraitUsesMatchingBaseOnFirstSettledDraw() = checkPortraitReturn(true)

    private fun checkPortraitReturn(seedBase: Boolean) {
        val intent = Intent(ins.targetContext, GamePrototypeActivity::class.java)
            .putExtra("previewOrientation", if (seedBase) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)
            .putExtra("recordFrames", true)
        ActivityScenario.launch<GamePrototypeActivity>(intent).use { scenario ->
            var savedBase: Int? = null
            if (seedBase) {
                node("city-input").assertExists()
                scenario.onActivity {
                    val model = requireNotNull(it.resizeModel)
                    val window = requireNotNull(model.controller.policy.window)
                    savedBase = window.heightPx * 3 / 4
                    model.cache.observePortraitLayout(savedBase, savedBase, null, window)
                    it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                }
            }
            ui.waitUntil(10000) { ui.onAllNodesWithTag("landscape-game-body").fetchSemanticsNodes().isNotEmpty() }
            node("landscape-game-body").assertExists()
            node("city-input").performClick()
            ui.waitUntil(10000) {
                var open = false
                scenario.onActivity {
                    open = ViewCompat.getRootWindowInsets(it.window.decorView)
                        ?.isVisible(WindowInsetsCompat.Type.ime()) == true
                }
                open
            }
            val start = ui.runOnIdle { trace.draws.size }
            val before = frames(scenario).size
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
            ui.waitUntil(10000) { frames(scenario).drop(before).lastOrNull()?.phase == ImePhase.Closed }
            ui.observeFor(600)
            val portrait = ui.runOnIdle { trace.draws.drop(start) }
            val viewport = portrait.last().getValue("game-viewport")
            val tops = portrait.filter { it["game-viewport"] == viewport }.mapNotNull { it["city-input"]?.top }
            assertTrue("No portrait input draw", tops.isNotEmpty())
            assertTrue("Input moved after viewport settled: $tops", tops.all { kotlin.math.abs(it - tops.last()) <= 1f })
            if (seedBase) assertEquals(savedBase, frames(scenario).last().targetHeight)
        }
    }
    @Test fun firstVisibleFrameAndFittingAStayStillThroughEveryControlledFrame() {
        for (base in listOf(0, 900)) {
            val startDraw = ui.runOnIdle { trace.draws.size }
            host(base) { s ->
                // Recorder is attached before setContent: do not settle away the first visible placement.
                node("city-input").assertExists(); ui.waitForIdle()
                val initial = frames(s).first().offsets
                val origin = frames(s).first().originY
                repeat(16) { ui.mainClock.advanceTimeByFrame(); ui.waitForIdle() }
                val drawn = ui.runOnIdle { trace.draws.drop(startDraw) }
                assertTrue(drawn.isNotEmpty())
                drawn.forEach { assertEquals(drawn.first(), it) }
                assertTrue(frames(s).all { it.offsets == initial })
                assertTrue(frames(s).all { kotlin.math.abs(it.originY-origin) <= 1f })
                capture(s, "controlled-first-$base", true)
                val full = frames(s).first().available
                val delta = (full - frames(s).first().targetHeight) / 4
                assertTrue(delta > 0)
                val inset = 3 * delta
                for (i in 1..3) step(s, full-i*delta, ImeMotion(i*delta, 0, inset))
                step(s, full-inset, ImeMotion(inset, inset, inset))
                val before = frames(s).last().offsets
                assertEquals(initial, before)
                val writes = s.let { var n=0; it.onActivity { a -> n=a.resizeModel!!.cache.writes.size }; n }
                for (i in 2 downTo 1) step(s, full-i*delta, ImeMotion(i*delta, inset, 0))
                step(s, null, ImeMotion(0, 0, 0))
                assertTrue(frames(s).all { it.offsets == initial && it.scroll == 0 })
                s.onActivity { assertEquals(writes, it.resizeModel!!.cache.writes.size) }
                capture(s, "controlled-a-hide-$base", true)
            }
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
            assertEquals(ImeScenario.C, open.scenario)
            assertEquals(1f, open.scale, 0f)
            s.onActivity { assertEquals(closed.scale, it.resizeModel!!.cache.imeCache.value.portraitScale) }
            node("game-score").assertExists()
            val start = frames(s).size
            for (i in 3 downTo 1) {
                val remaining = (closed.available - available) * i / 4
                step(s, closed.available - remaining, ImeMotion(remaining, closed.available - available, 0))
            }
            assertTrue(frames(s).drop(start).count { it.phase == ImePhase.Closing } >= 2)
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
    @Test fun closeBeforeConfirmationKeepsPreviousBase() = host(900) { s ->
        node("city-input").assertExists()
        val closed = frames(s).last()
        assertEquals(900, closed.targetHeight)
        ui.mainClock.autoAdvance = false
        try {
            val inset = closed.available - 880
            step(s, 880, ImeMotion(inset, inset, inset))
            assertEquals(ImeScenario.A, frames(s).last().scenario)
            assertEquals(880, frames(s).last().targetHeight)
            step(s, null, ImeMotion(0, 0, 0))
        } finally { ui.mainClock.autoAdvance = true }
        ui.observeFor(650)
        assertEquals(closed.offsets, frames(s).last().offsets)
        s.onActivity {
            val model = requireNotNull(it.resizeModel)
            assertTrue(model.cache.writes.isEmpty())
            val key = requireNotNull(model.controller.policy.window)
            val snapshot = model.cache.imeCache.value
            assertEquals(900, model.cache.restoredBase(snapshot, key))
            assertNull(model.cache.restoredBase(snapshot, key.copy(heightPx = key.heightPx + 1)))
        }
    }

    @NativeMotion(0)
    @Test fun nativeCloseWithoutAnimationsRestoresConfirmedPose() = host(900) { s ->
        node("city-input").assertExists()
        val initial = frames(s).last()
        node("city-input").performClick()
        ui.waitUntil(10000) { frames(s).lastOrNull()?.phase == ImePhase.Opened }
        ui.awaitMeasurement(s, frames(s).last().available)
        ui.mainClock.advanceTimeBy(250)
        ui.waitForIdle()
        val open = frames(s).last()
        assertTrue(open.available < initial.available)
        Espresso.pressBack()
        ui.waitUntil(10000) { frames(s).lastOrNull()?.phase == ImePhase.Closed }
        ui.mainClock.advanceTimeBy(250)
        ui.waitForIdle()
        val closed = frames(s).last()
        assertEquals(initial.available, closed.available)
        assertEquals(0, closed.scroll)
        val expected = if (open.scenario == ImeScenario.A) open else initial
        assertEquals(expected.targetHeight, closed.targetHeight)
        assertEquals(expected.offsets, closed.offsets)
        node("game-score").assertIsDisplayed()
    }

    @NativeMotion
    @Test fun nativeImeTrajectoryHintAndSubmit() {
        host(900, "hint") { s ->
            node("city-input").assertExists(); ui.waitForIdle()
            capture(s, "native-first", false)
            node("city-input").performClick()
            ui.waitUntil(10000) { frames(s).lastOrNull()?.phase == ImePhase.Opened }
            ui.mainClock.advanceTimeBy(250); ui.waitForIdle()
            node("game-hint").performClick(); node("city-input").assertTextContains("Рыбинск").assertIsFocused()
            node("city-submit").performClick(); node("city-input").assertIsFocused()
            node("city-submit").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            ui.awaitMeasurement(s, frames(s).last().available)
            capture(s, "native-open", false)
            val before = frames(s).last(); val start = frames(s).size
            if (ins.targetContext.resources.displayMetrics.widthPixels == 786) {
                assertEquals(ImeScenario.A, before.scenario)
            }
            s.onActivity {
                val model = requireNotNull(it.resizeModel)
                val state = model.cache.imeCache.value
                model.cache.trace?.invoke("before Back window=${model.controller.policy.window} cache=$state")
                if (before.scenario == ImeScenario.A)
                    assertEquals(before.targetHeight, state.baseFor(model.controller.policy.window))
            }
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
    }
    /** Run on the compact profile: native C must freeze its scrolled pose until Closed. */
    @NativeMotion
    @Test fun nativeCompactCClosingFreezesScrolledPoseAndRestoresBase() = host(1000, "long-content") { s ->
        val metrics = ins.targetContext.resources.displayMetrics
        org.junit.Assume.assumeFalse("Standard API 24 fits A. Native C runs on Compact.",
            metrics.widthPixels == 786 && metrics.densityDpi == 320 && metrics.heightPixels >= 1600)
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
                GameContent(a.snapshot, {}, {}, {}, {}, {}, resize = a.resizeModel!!.controller,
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

    private val portraitTags = listOf("game-score", "game-history", "game-actions-grid", "game-feedback",
        "score-booster", "city-input", "city-submit")

    private fun portraitBounds() = portraitTags.associateWith { node(it).fetchSemanticsNode().boundsInRoot }

    private fun assertSamePortraitBounds(expected: Map<String, androidx.compose.ui.geometry.Rect>) {
        portraitBounds().forEach { (tag, actual) ->
            val before = expected.getValue(tag)
            assertEquals("$tag left", before.left, actual.left, 1f)
            assertEquals("$tag top", before.top, actual.top, 1f)
            assertEquals("$tag right", before.right, actual.right, 1f)
            assertEquals("$tag bottom", before.bottom, actual.bottom, 1f)
        }
    }

    @Test fun samsungPortraitModesFitAndKeepTheirConfirmedBase() {
        val display = ins.targetContext.resources.displayMetrics
        org.junit.Assume.assumeTrue(display.widthPixels == 1080 && display.densityDpi == 450)
        val base = 1078
        for (fixture in listOf("landscape-layout", "survival", "battle")) {
            host(base, fixture) { s ->
                node("city-input").assertExists()
                ui.waitUntil(10000) { frames(s).isNotEmpty() }
                ui.waitForIdle()
                val closed = frames(s).last()
                assertEquals("$fixture initial base", base, closed.targetHeight)
                val expected = portraitBounds()
                val inset = closed.available - base
                assertTrue(inset > 0)
                if (fixture == "battle") capture(s, "battle-1078-closed", true)
                repeat(2) { cycle ->
                    step(s, base, ImeMotion(inset, inset, inset))
                    ui.observeFor(650)
                    val opened = frames(s).last()
                    assertEquals("$fixture cycle $cycle", ImeScenario.A, opened.scenario)
                    assertEquals(0, opened.scroll)
                    assertEquals(base, opened.targetHeight)
                    assertEquals(closed.scale, opened.scale, .001f)
                    assertSamePortraitBounds(expected)
                    s.onActivity { activity ->
                        val model = activity.resizeModel!!
                        assertEquals(base, model.cache.imeCache.value.baseFor(model.controller.policy.window))
                    }
                    if (fixture == "battle" && cycle == 0) capture(s, "battle-1078-open", true)
                    step(s, null, ImeMotion(0, 0, 0))
                    ui.mainClock.advanceTimeBy(250)
                    ui.waitForIdle()
                    assertSamePortraitBounds(expected)
                    assertEquals(closed.scale, frames(s).last().scale, .001f)
                }
                val smaller = 700
                val highInset = closed.available - smaller
                step(s, smaller, ImeMotion(highInset, highInset, highInset))
                ui.observeFor(650)
                assertEquals(ImeScenario.C, frames(s).last().scenario)
                node("city-submit").performScrollTo().assertIsDisplayed()
                s.onActivity { activity ->
                    val model = activity.resizeModel!!
                    assertEquals(base, model.cache.imeCache.value.baseFor(model.controller.policy.window))
                }
                step(s, null, ImeMotion(0, 0, 0))
                ui.mainClock.advanceTimeBy(250)
                ui.waitForIdle()
                assertSamePortraitBounds(expected)
            }
        }
    }

    @NativeMotion
    @Test fun samsungPortraitModesStayStillWithRealIme() {
        val display = ins.targetContext.resources.displayMetrics
        org.junit.Assume.assumeTrue(display.widthPixels == 1080 && display.densityDpi == 450)
        for (fixture in listOf("landscape-layout", "survival", "battle")) {
            host(1078, fixture) { s ->
                node("city-input").assertExists()
                ui.waitUntil(10000) { frames(s).isNotEmpty() }
                if (fixture == "battle") {
                    // Confirm the real keyboard height before checking repeat opens.
                    node("city-input").performClick().assertIsFocused()
                    ui.waitUntil(10000) { frames(s).lastOrNull()?.phase == ImePhase.Opened }
                    ui.awaitMeasurement(s, frames(s).last().available)
                    assertEquals(ImeScenario.A, frames(s).last().scenario)
                    Espresso.pressBack()
                    ui.waitUntil(10000) { frames(s).lastOrNull()?.phase == ImePhase.Closed }
                    ui.observeFor(600)
                }
                ui.waitForIdle()
                val initial = frames(s).last()
                val expected = portraitBounds()
                repeat(2) { cycle ->
                    node("city-input").performClick().assertIsFocused()
                    ui.waitUntil(10000) { frames(s).lastOrNull()?.phase == ImePhase.Opened }
                    ui.awaitMeasurement(s, frames(s).last().available)
                    val open = frames(s).last()
                    assertEquals("$fixture cycle $cycle", ImeScenario.A, open.scenario)
                    assertEquals(0, open.scroll)
                    assertEquals(initial.scale, open.scale, .001f)
                    assertSamePortraitBounds(expected)
                    if (fixture == "battle" && cycle == 0) capture(s, "battle-native-open", false)
                    Espresso.pressBack()
                    ui.waitUntil(10000) { frames(s).lastOrNull()?.phase == ImePhase.Closed }
                    ui.mainClock.advanceTimeBy(250)
                    ui.waitForIdle()
                    assertSamePortraitBounds(expected)
                    assertEquals(initial.scale, frames(s).last().scale, .001f)
                    if (fixture == "battle" && cycle == 0) capture(s, "battle-native-hidden", false)
                }
                if (fixture == "battle") {
                    s.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
                    ui.waitUntil(10000) { node("landscape-game-body").isDisplayed() }
                    node("city-input").performScrollTo().performClick().assertIsFocused()
                    ui.waitUntil(10000) {
                        var visible = false
                        s.onActivity {
                            visible = ViewCompat.getRootWindowInsets(it.window.decorView)
                                ?.isVisible(WindowInsetsCompat.Type.ime()) == true
                        }
                        visible
                    }
                    s.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
                    ui.waitUntil(10000) { node("game-body").isDisplayed() && frames(s).lastOrNull()?.phase == ImePhase.Closed }
                    ui.observeFor(600)
                    assertSamePortraitBounds(expected)
                    assertEquals(initial.scale, frames(s).last().scale, .001f)
                    s.recreate()
                    ui.waitUntil(10000) { node("city-input").isDisplayed() }
                    ui.observeFor(600)
                    assertSamePortraitBounds(expected)
                    assertEquals(initial.scale, frames(s).last().scale, .001f)
                }
            }
        }
    }
}
