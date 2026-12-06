package com.example.citygame.design

import android.graphics.Bitmap
import androidx.compose.ui.layout.boundsInWindow
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.citygame.data.settings.AppThemeMode
import com.example.citygame.session.ScoreGainEvent
import com.example.citygame.domain.scoring.ScoreBooster
import com.example.citygame.domain.model.GameLanguage
import com.example.citygame.ui.localization.LocalGameLanguage
import com.example.citygame.ui.game.*
import com.example.citygame.ui.theme.CityGameTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import org.json.JSONObject
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class ScoreGainPresentationTest {
    private val duration = object : MotionDurationScale { override var scaleFactor by mutableFloatStateOf(1f) }
    @get:Rule val ui = createEmptyComposeRule(effectContext = duration)
    private fun step(ms: Long) { ui.mainClock.advanceTimeBy(ms); ui.waitForIdle() }
    private fun capture(name: String) {
        val ins = InstrumentationRegistry.getInstrumentation()
        // The Compose clock is paused at the requested animation frame. Android's
        // Activity/window transitions use real time and must finish before export.
        android.os.SystemClock.sleep(500)
        ins.waitForIdleSync()
        val dir = File(ins.targetContext.getExternalFilesDir(null), "score-gain-issues").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { ins.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
        val metrics = ins.targetContext.resources.displayMetrics
        File(dir, "$name.json").writeText(JSONObject().put("iteration", 1).put("api", android.os.Build.VERSION.SDK_INT)
            .put("widthPx", metrics.widthPixels).put("heightPx", metrics.heightPixels).put("density", metrics.density)
            .put("fontScale", InstrumentationRegistry.getArguments().getString("scoreGainFontScale") ?: "1.0")
            .put("composeTimeMs", ui.mainClock.currentTime).put("fixture", name).toString(2))
    }

    @Test fun notebookBoundaryIsVerticalAndOnlyTheTrackHasRoundedCorners() {
        var score by mutableLongStateOf(50)
        var event by mutableStateOf<ScoreGainEvent?>(null)
        val ins = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(GamePrototypeActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                CityGameTheme(AppThemeMode.Notebook, {}) {
                    GameContent(GameFixtures.state("ready").copy(score = score), {}, {}, {}, {}, {},
                        scoreTarget = 100, pendingGain = event)
                }
            } }
            ui.waitForIdle()
            val node = ui.onNodeWithTag("game-score")
            val bar = node.fetchSemanticsNode().boundsInWindow
            val w = bar.width.toInt()
            val h = bar.height.toInt()
            val dp = ins.targetContext.resources.displayMetrics.density
            val inset = (2 * dp).toInt()
            val yellow = 0xffda66
            val track = 0xbedaf4
            val outline = 0x416f9d
            // A 1 dp stroke can straddle pixels. Accept a blend with either
            // background, excluding the darker navy label ink.
            fun isStroke(rgb: Int) = android.graphics.Color.green(rgb) < 180 &&
                android.graphics.Color.blue(rgb) >= 135
            fun checkFrame(check: ((Int, Int) -> Int) -> Unit) {
                ui.waitForIdle()
                assertEquals(bar, node.fetchSemanticsNode().boundsInWindow)
                // API 24 presents the window independently of the Compose clock.
                android.os.SystemClock.sleep(300)
                val image = ins.uiAutomation.takeScreenshot()
                try {
                    check { x, y -> image.getPixel(bar.left.toInt() + x, bar.top.toInt() + y) and 0xffffff }
                } finally { image.recycle() }
            }
            fun boundary(): Double {
                var edge = 0.0
                checkFrame { pixel ->
                    for (y in listOf(inset, h / 2, h - inset - 1)) {
                        val line = (w / 3 until 2 * w / 3).filter { isStroke(pixel(it, y)) }
                        assertTrue("Missing vertical stroke at y=$y", line.isNotEmpty())
                        assertEquals("Stroke width", dp.toDouble(), line.size.toDouble(), 1.0)
                        val center = line.average() + .5
                        if (y == inset) edge = center
                        assertEquals("Boundary at y=$y", edge, center, 1.0)
                        assertEquals(yellow, pixel(center.toInt() - inset, y))
                        assertEquals(track, pixel(center.toInt() + inset, y))
                    }
                }
                return edge
            }
            capture("notebook-half")
            assertEquals(w / 2.0, boundary(), 1.0)
            for (value in listOf(0L, 2L, 98L, 100L, 125L)) {
                ui.runOnUiThread { score = value }
                checkFrame { pixel ->
                    for (x in listOf(0, w - 1)) {
                        for (y in listOf(0, h - 1)) {
                            assertFalse(pixel(x, y) in listOf(yellow, track, outline))
                        }
                    }
                    if (value == 2L || value == 98L) {
                        val x = w * value.toInt() / 100
                        // On tablets 2% may already reach the label. Sample above it
                        // when there is enough room beyond the rounded corner.
                        val y = if (w * .02f > 12 * dp + inset) inset else h / 2
                        assertEquals(yellow, pixel(x - inset, y))
                        assertEquals(track, pixel(x + inset, y))
                        assertTrue((x - 1..x + 1).any { isStroke(pixel(it, y)) })
                    } else {
                        val expected = if (value == 0L) track else yellow
                        // Above the labels, clear of the outer curves.
                        for (x in (12 * dp).toInt() until w - (12 * dp).toInt()) {
                            assertEquals(expected, pixel(x, inset))
                        }
                        for (x in listOf(inset, w - inset - 1)) assertEquals(expected, pixel(x, h / 2))
                    }
                }
            }
            ui.mainClock.autoAdvance = false
            try {
                ui.runOnUiThread { score = 60; event = ScoreGainEvent("edge", 1, 20, 40) }
                step(176)
                val rising = boundary()
                assertTrue(rising > w * .40 && rising < w * .60)
                step(432)
                ui.runOnUiThread { score = 40; event = ScoreGainEvent("edge", 2, -20, 60) }
                step(176)
                val falling = boundary()
                assertTrue(falling > w * .40 && falling < w * .60)
            } finally { ui.mainClock.autoAdvance = true }
        }
    }

    @Test fun reversingBeforeCompletionStartsAtTheVisibleEdge() {
        var score by mutableLongStateOf(10)
        val events = mutableStateListOf<ScoreGainEvent>()
        val ins = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(GamePrototypeActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                CityGameTheme(AppThemeMode.Light, {}) {
                    GameContent(GameFixtures.state("ready").copy(score = score), {}, {}, {}, {}, {},
                        scoreTarget = 100, scoreGains = events,
                        onScoreGainFinished = { events.remove(it) })
                }
            } }
            ui.waitForIdle()
            ui.mainClock.autoAdvance = false
            fun fill(): Float {
                val bounds = ui.onNodeWithTag("game-score").fetchSemanticsNode().layoutInfo.coordinates.boundsInWindow()
                // Sample above the glyphs, after Android presents the frozen Compose frame.
                android.os.SystemClock.sleep(250)
                ins.waitForIdleSync()
                val image = ins.uiAutomation.takeScreenshot()
                return try {
                    val dark = (bounds.left.toInt() until bounds.right.toInt()).count { x ->
                        android.graphics.Color.red(image.getPixel(x, bounds.top.toInt() + 2)) < 80
                    }
                    dark / bounds.width
                } finally { image.recycle() }
            }
            try {
                // After leaving landscape, API 24 may still composite the window transition.
                // Wait for visible ink with Compose frozen, then check its exact extent.
                var initial = 0f
                ui.waitUntil(5_000) {
                    initial = fill()
                    initial > 0f
                }
                assertEquals(.1f, initial, .02f)
                ui.runOnUiThread { score = 90; events.add(ScoreGainEvent("reverse", 1, 80, 10)) }
                step(144)
                val moving = fill()
                assertTrue("Intermediate fill = $moving", moving in 0.2f..0.8f)
                ui.runOnUiThread { score = 15; events.add(ScoreGainEvent("reverse", 2, -75, 90)) }
                step(32)
                assertEquals(moving, fill(), .15f)
                step(432)
                assertEquals(.15f, fill(), .02f)
                assertEquals(2, events.size)
                step(1100)
                assertTrue(events.isEmpty())
            } finally { ui.mainClock.autoAdvance = true }
        }
    }

    @Test fun gainAndDebitFollowActualBalances() {
        val events = mutableStateListOf<ScoreGainEvent>()
        val frames = mutableMapOf<String, ScorePopupFrame>()
        var balance by mutableLongStateOf(100)
        ActivityScenario.launch(GamePrototypeActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                CityGameTheme {
                    GameContent(GameFixtures.state("ready").copy(score = balance), {}, {}, {}, {}, {},
                        scoreTarget = 200, scoreGains = events,
                        onScoreGainFinished = { events.remove(it) }, onScorePopupFrame = { frames[it.id] = it })
                }
            } }
            ui.waitForIdle()
            ui.mainClock.autoAdvance = false
            try {
                for (event in listOf(ScoreGainEvent("bar", 1, 80, 100), ScoreGainEvent("bar", 2, -50, 180))) {
                    ui.runOnUiThread { balance = event.after; events.add(event) }
                    step(48)
                    val first = frames.getValue(event.id)
                    val expected = first.anchor.left + first.anchor.width * minOf(event.before, event.after) / 200f
                    assertEquals(expected, first.translationX, 1f)
                    capture("bar-" + event.points + "-start")
                    step(100)
                    capture("bar-" + event.points + "-100")
                    step(400)
                    val middle = frames.getValue(event.id)
                    assertTrue(middle.translationY > first.translationY && middle.alpha < first.alpha)
                    capture("bar-" + event.points + "-500")
                    step(550)
                    assertTrue(events.isEmpty())
                    capture("bar-" + event.points + "-end")
                }
            } finally { ui.mainClock.autoAdvance = true }
        }
    }

    @Test fun reserveFramesStayLocalAndStopAtZero() {
        val time = java.util.concurrent.atomic.AtomicLong(1_000_000_000L)
        val reads = java.util.concurrent.atomic.AtomicInteger()
        val compositions = java.util.concurrent.atomic.AtomicInteger()
        val clock = { reads.incrementAndGet(); time.get() }
        val booster = ScoreBooster().reward(0).active(true, 0)
        ActivityScenario.launch(GamePrototypeActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent {
                CityGameTheme {
                    SideEffect { compositions.incrementAndGet() }
                    GameContent(GameFixtures.state("ready"), {}, {}, {}, {}, {},
                        imeOverride = false, booster = booster, boosterClock = clock)
                }
            } }
            ui.onNodeWithTag("score-booster").assertIsDisplayed()
            val initial = compositions.get()
            val start = reads.get()
            ui.waitUntil(5000) { reads.get() >= start + 5 }
            assertEquals(initial, compositions.get())
            // Advance beyond the entire reserve. No further draw frames should sample the clock.
            time.set(40_000_000_000L)
            ui.onNodeWithTag("score-booster").let { ring ->
                ui.waitUntil(5000) {
                    ring.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription]
                        .single().endsWith("×1")
                }
            }
            ui.waitForIdle()
            val stopped = reads.get()
            android.os.SystemClock.sleep(250)
            assertEquals(stopped, reads.get())
        }
    }

    @Test fun ringMatchesScoreTrackAndHistoryLetterAcrossThemes() {
        val ins = InstrumentationRegistry.getInstrumentation()
        val half = ScoreBooster().reward(0).penalize(0, 45)
        var reserve by mutableStateOf(half)
        var mode by mutableStateOf(AppThemeMode.Light)
        ActivityScenario.launch(GamePrototypeActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent {
                CityGameTheme(mode, {}) {
                    GameContent(GameFixtures.state("ready"), {}, {}, {}, {}, {},
                        imeOverride = false, booster = reserve, boosterClock = { 1_000_000_000L })
                }
            } }
            fun bounds(tag: String) = ui.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow
            fun verify(leftActive: Boolean, rightActive: Boolean, level: Int, hasArc: Boolean = leftActive || rightActive) {
                ui.waitForIdle()
                ui.onNodeWithTag("score-booster").assertContentDescriptionEquals("Множитель очков ×$level")
                val ring = bounds("score-booster")
                val bar = bounds("game-score")
                val history = bounds("game-history")
                val arc = if (mode == AppThemeMode.Notebook) 0xad4700 else 0xb3261e
                val ink = when (mode) {
                    AppThemeMode.Light -> 0
                    AppThemeMode.Dark -> 0xffffff
                    AppThemeMode.Notebook -> 0x173e68
                }
                // API 24 can still be presenting the previous window after Compose goes idle.
                android.os.SystemClock.sleep(500)
                val image = ins.uiAutomation.takeScreenshot()
                try {
                    fun rgb(x: Int, y: Int) = image.getPixel(x, y) and 0xffffff
                    fun contains(area: Rect, color: Int): Boolean {
                        for (y in area.top.toInt() until area.bottom.toInt())
                            for (x in area.left.toInt() until area.right.toInt())
                                if (rgb(x, y) == color) return true
                        return false
                    }
                    val track = rgb(bar.center.x.toInt(), bar.center.y.toInt())
                    assertTrue("Highlighted letter in $mode", contains(history, arc))
                    assertEquals("Visible arc in $mode", hasArc, contains(ring, arc))
                    assertTrue("Level text in $mode", contains(ring.deflate(ring.width / 4), ink))
                    // Sample inside the stroke, away from antialiasing and the arc endpoints.
                    val y = ring.center.y.toInt()
                    val radius = ring.width * .46f
                    assertEquals(if (leftActive) arc else track, rgb((ring.center.x - radius).toInt(), y))
                    assertEquals(if (rightActive) arc else track, rgb((ring.center.x + radius).toInt(), y))
                } finally { image.recycle() }
            }
            for (theme in AppThemeMode.entries) {
                ui.runOnIdle { mode = theme }
                verify(leftActive = false, rightActive = true, level = 1)
            }
            // Switch while running at a fixed instant, then pause with the same reserve.
            ui.runOnIdle { reserve = half.active(true, 1_000_000_000L) }
            ui.runOnIdle { mode = AppThemeMode.Light }
            verify(leftActive = false, rightActive = true, level = 1)
            ui.runOnIdle { reserve = reserve.active(false, 1_000_000_000L) }
            verify(leftActive = false, rightActive = true, level = 1)
            ui.runOnIdle { reserve = ScoreBooster() }
            verify(leftActive = false, rightActive = false, level = 1)
            ui.runOnIdle { repeat(60) { reserve = reserve.reward(0) } }
            verify(leftActive = true, rightActive = true, level = 9)
            ui.runOnIdle {
                mode = AppThemeMode.Dark
                reserve = half.penalize(0, 23)
            }
            verify(leftActive = false, rightActive = false, level = 1, hasArc = true)
            if (InstrumentationRegistry.getArguments().getString("boosterCapture") != null) capture("dark-short")
        }
    }

    @Test fun popupNeverErasesRingPixels() {
        val ins = InstrumentationRegistry.getInstrumentation()
        val prefix = InstrumentationRegistry.getArguments().getString("boosterCapture")
        val events = mutableStateListOf<ScoreGainEvent>()
        val reserve = ScoreBooster().reward(0)
        var popup: ScorePopupFrame? = null
        ActivityScenario.launch(GamePrototypeActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent {
                CityGameTheme(AppThemeMode.Light, {}) {
                    GameContent(GameFixtures.state("ready").copy(score = 1000), {}, {}, {}, {}, {},
                        modifier = Modifier.widthIn(max = 360.dp), imeOverride = false,
                        booster = reserve, boosterClock = { 1_000_000_000L },
                        onScorePopupFrame = { frame -> popup = frame },
                        scoreGains = events, onScoreGainFinished = { e -> events.removeAll { it.id == e.id } })
                }
            } }
            ui.waitForIdle()
            val ring = ui.onNodeWithTag("score-booster").assertIsDisplayed()
            val rect = ring.fetchSemanticsNode().layoutInfo.coordinates.boundsInWindow()
            val width = rect.width.toInt()
            val height = rect.height.toInt()
            fun pixels(label: String): IntArray {
                if (prefix != null) capture("$prefix-$label")
                // Compose's test clock freezes the popup, but API 24 captures the last
                // presented system frame. Wait for the window to settle even without export.
                if (prefix == null) android.os.SystemClock.sleep(500)
                ins.waitForIdleSync()
                val image = ins.uiAutomation.takeScreenshot()
                return IntArray(width * height).also {
                    image.getPixels(it, 0, width, rect.left.toInt(), rect.top.toInt(), width, height)
                    image.recycle()
                }
            }
            val before = pixels("idle")
            assertTrue(before.any { it == android.graphics.Color.BLACK })
            val score = ui.onNodeWithTag("game-score").fetchSemanticsNode().boundsInWindow
            val arc = android.graphics.Color.rgb(179, 38, 30)
            ui.mainClock.autoAdvance = false
            try {
                for (points in listOf(900L, -50L)) {
                    ui.runOnUiThread { events.add(ScoreGainEvent("prototype", 1, points)) }
                    step(96)
                    val during = pixels("during-$points")
                    // Map the scaled popup from viewport coordinates into the window.
                    // Its pivot is the left midpoint. The penalty and arc can share a color.
                    val frame = ui.runOnIdle { requireNotNull(popup) }
                    val left = score.left - frame.anchor.left + frame.translationX
                    val top = score.top - frame.anchor.top + frame.translationY +
                        frame.textSize.height * (1f - frame.scale) / 2
                    val covered = Rect(left, top, left + frame.textSize.width * frame.scale,
                        top + frame.textSize.height * frame.scale).inflate(1f)
                    var checkedArc = 0
                    for (i in before.indices) {
                        val x = rect.left + i % width + .5f
                        val y = rect.top + i / width + .5f
                        if (x >= covered.left && x < covered.right && y >= covered.top && y < covered.bottom) continue
                        if (before[i] == arc) checkedArc++
                        assertEquals(before[i], during[i])
                    }
                    assertTrue("No visible arc checked for $points", checkedArc > 0)
                    step(2000)
                    assertArrayEquals(before, pixels("after-$points"))
                }
            } finally { ui.mainClock.autoAdvance = true }
        }
    }

    @Test fun boosterLevelsThemesAndPopupAnchors() {
        val args = InstrumentationRegistry.getArguments()
        val prefix = args.getString("boosterCapture")
        val scale = args.getString("scoreGainFontScale")?.toFloat() ?: 1f
        val mode = mutableStateOf(AppThemeMode.Light)
        val language = mutableStateOf(GameLanguage.Russian)
        val score = mutableLongStateOf(1000)
        val reserve = mutableStateOf(ScoreBooster())
        val events = mutableStateListOf<ScoreGainEvent>()
        val frames = mutableMapOf<String, ScorePopupFrame>()
        ActivityScenario.launch(GamePrototypeActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale),
                    LocalGameLanguage provides language.value) {
                    CityGameTheme(mode.value, {}) {
                        GameContent(GameFixtures.state("ready").copy(score = score.longValue), {}, {}, {}, {}, {},
                            imeOverride = false, booster = reserve.value, boosterClock = { 1_000_000_000L },
                            scoreGains = events, onScoreGainFinished = { e -> events.removeAll { it.id == e.id } },
                            onScorePopupFrame = { f -> frames[f.id] = f })
                    }
                }
            } }
            ui.waitForIdle()
            val ring = ui.onNodeWithTag("score-booster")
            fun checkLevel(description: String, label: String) {
                if (!ring.isDisplayed()) ring.performScrollTo()
                ring.assertIsDisplayed().assertContentDescriptionEquals(description)
                if (prefix != null) capture("$prefix-$label")
            }
            checkLevel("Множитель очков ×1", "light")
            ui.runOnIdle {
                mode.value = AppThemeMode.Dark
                language.value = GameLanguage.English
                reserve.value = reserve.value.reward(0)
            }
            checkLevel("Score multiplier ×2", "dark")
            ui.runOnIdle {
                mode.value = AppThemeMode.Notebook
                language.value = GameLanguage.Ukrainian
                repeat(60) { reserve.value = reserve.value.reward(0) }
            }
            checkLevel("Множник очок ×9", "notebook")
            val original = ring.fetchSemanticsNode().boundsInRoot
            ui.mainClock.autoAdvance = false
            for (points in listOf(900L, -50L)) {
                val event = ScoreGainEvent("prototype", events.size, points)
                ui.runOnUiThread { events.add(event) }
                step(96)
                val frame = frames.getValue(event.id)
                assertEquals(frame.changeX, frame.translationX, 1f)
                assertEquals(original, ring.fetchSemanticsNode().boundsInRoot)
                if (prefix != null) capture("$prefix-$points")
                step(2000)
            }
            ui.mainClock.autoAdvance = true
            ui.runOnIdle { score.longValue = Long.MAX_VALUE }
            checkLevel("Множник очок ×9", "long")
        }
    }

    @Test fun gameOverlayMovesFadesKeepsGeometryFocusAndThemeWithoutRestart() {
        val events = mutableStateListOf<ScoreGainEvent>()
        val frames = mutableMapOf<String, ScorePopupFrame>()
        val mode = mutableStateOf(AppThemeMode.Light)
        val displayedScore = mutableLongStateOf(1000L)
        ActivityScenario.launch(GamePrototypeActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent {
              val density = LocalDensity.current
              val fontScale = InstrumentationRegistry.getArguments().getString("scoreGainFontScale")?.toFloatOrNull() ?: 1f
              CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                CityGameTheme(mode.value, { mode.value = mode.value.next() }) {
                    val reserve = remember { ScoreBooster().reward(0) }
                    GameContent(GameFixtures.state("ready").copy(score = displayedScore.longValue), {}, {}, {}, {}, {}, imeOverride = false,
                        booster = reserve, boosterClock = { 1_000_000_000L },
                        scoreGains = events, onScoreGainFinished = { event -> events.removeAll { it.id == event.id } },
                        onScorePopupFrame = { frame -> frames[frame.id] = frame })
                }
              }
            } }
            ui.waitForIdle(); ui.mainClock.autoAdvance = false
            val tags = listOf("game-history", "game-score", "game-feedback", "city-input", "city-submit")
            fun bounds() = tags.map { ui.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot }
            val before = bounds()
            ui.runOnUiThread { events.add(ScoreGainEvent("prototype", 1, 50)) }
            step(64)
            val start = frames.getValue("prototype:1")
            assertTrue(start.progress < .15f)
            assertEquals(Color(0xFFFFD54F), start.color)
            val scoreNode = ui.onNodeWithTag("game-score").fetchSemanticsNode()
            val gameScale = scoreNode.layoutInfo.density.density / InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
            assertEquals(17.92f * gameScale, start.fontSize.value, .001f)
            val density = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
            assertEquals(start.changeX, start.translationX, 1f)
            val travel = start.progress * 72f * density
            assertEquals(start.anchor.center.y, start.translationY - travel + start.textSize.height / 2f, 1f)
            assertEquals(start.anchor.left, start.changeX, 1f)
            capture("game-start-light")
            step(240)
            val middle = frames.getValue("prototype:1")
            assertTrue(middle.translationY > start.translationY)
            assertTrue(middle.alpha < start.alpha)
            assertEquals(1.05f, middle.scale, .001f)
            ui.runOnUiThread { mode.value = AppThemeMode.Dark; displayedScore.longValue = 10000L; events.add(ScoreGainEvent("prototype", 3, 50, 9950)) }
            step(64)
            assertTrue(frames.getValue("prototype:1").progress > middle.progress)
            assertEquals(Color(0xFFFFD54F), frames.getValue("prototype:1").color)
            assertTrue(frames.getValue("prototype:3").progress < frames.getValue("prototype:1").progress)
            assertTrue(frames.getValue("prototype:3").changeX > start.changeX)
            assertEquals(before, bounds())
            // Decorative text is absent from both accessibility trees.
            ui.onAllNodesWithText("+50", useUnmergedTree = true).assertCountEquals(0)
            ui.onNodeWithTag("score-booster").assertIsDisplayed().assertHasNoClickAction()
            capture("game-middle-dark")
            step(1100)
            assertTrue(events.isEmpty())
            assertEquals(before, bounds())
            capture("game-end-dark")
            if (InstrumentationRegistry.getArguments().getString("scoreGainNativeIme") == "true") {
                ui.mainClock.autoAdvance = true
                ui.onNodeWithTag("city-input").performClick()
                lateinit var root: android.view.View
                scenario.onActivity { root = it.window.decorView }
                ui.waitUntil(5000) { ViewCompat.getRootWindowInsets(root)?.isVisible(WindowInsetsCompat.Type.ime()) == true }
                android.os.SystemClock.sleep(350); ui.waitForIdle()
                ui.onNodeWithTag("city-input").assertIsFocused()
                val stableInput = ui.onNodeWithTag("city-input").fetchSemanticsNode().boundsInRoot
                val inset = ViewCompat.getRootWindowInsets(root)!!.getInsets(WindowInsetsCompat.Type.ime()).bottom
                ui.mainClock.autoAdvance = false
                ui.runOnUiThread { events.add(ScoreGainEvent("prototype", 5, 100)) }
                step(128)
                ui.onNodeWithTag("city-input").assertIsFocused()
                assertEquals(stableInput, ui.onNodeWithTag("city-input").fetchSemanticsNode().boundsInRoot)
                assertEquals(inset, ViewCompat.getRootWindowInsets(root)!!.getInsets(WindowInsetsCompat.Type.ime()).bottom)
                capture("game-ime-dark")
                step(1100); assertTrue(events.isEmpty())
            }
        }
        ui.mainClock.autoAdvance = true
    }

    @Test fun hiddenPartialAndDisabledEffectsAreConsumedWithoutReplay() {
        val events = mutableStateListOf<ScoreGainEvent>()
        val anchor = mutableStateOf(Rect.Zero)
        val frames = mutableMapOf<String, ScorePopupFrame>()
        ActivityScenario.launch(GamePrototypeActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent {
                CityGameTheme {
                    ScoreGainOverlay(events, anchor.value,
                        { event -> events.removeAll { it.id == event.id } }, Modifier.size(200.dp),
                        onFrame = { frames[it.id] = it })
                }
            } }
            ui.waitForIdle(); ui.mainClock.autoAdvance = false
            ui.runOnUiThread { events.add(ScoreGainEvent("test", 1, 10)) }
            step(64)
            assertTrue(events.isEmpty()); assertTrue(frames.isEmpty())
            ui.runOnUiThread { anchor.value = Rect(0f, 0f, 200f, 10f) }
            step(64); assertTrue(events.isEmpty())
            ui.runOnUiThread { events.add(ScoreGainEvent("test", 2, 20)) }
            step(96); assertTrue(frames.containsKey("test:2"))
            capture("partial-anchor-clipped")
            ui.runOnUiThread { anchor.value = Rect.Zero }
            step(64); assertTrue(events.isEmpty())
            ui.runOnUiThread { duration.scaleFactor = 0f; anchor.value = Rect(0f, 100f, 200f, 150f); events.add(ScoreGainEvent("test", 3, 30)) }
            step(64); assertTrue(events.isEmpty()); assertFalse(frames.containsKey("test:3"))
            ui.runOnUiThread { duration.scaleFactor = .5f; events.add(ScoreGainEvent("test", 4, 40)) }
            step(560); assertTrue(events.isEmpty())
            assertTrue(frames.containsKey("test:4"))
        }
        ui.mainClock.autoAdvance = true
    }

    @Test fun scrollingPortraitKeepsTheScoreAnchor() {
        val events = mutableStateListOf<ScoreGainEvent>()
        val viewport = mutableStateOf<Int?>(null)
        val ime = mutableStateOf(false)
        val frames = mutableMapOf<String, ScorePopupFrame>()
        var controller: StableImeController? = null
        ActivityScenario.launch(GamePrototypeActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                controller = activity.resizeModel!!.controller
                activity.setContent {
                    CityGameTheme {
                        GameContent(GameFixtures.state("ready"), {}, {}, {}, {}, {},
                            imeOverride = ime.value, resize = controller, resizeViewportPx = viewport.value,
                            scoreGains = events, onScoreGainFinished = { event -> events.removeAll { it.id == event.id } },
                            onScorePopupFrame = { frames[it.id] = it })
                    }
                }
            }
            ui.waitForIdle(); ui.mainClock.autoAdvance = false
            // Force scrolling with enough space to pin the bar.
            ui.runOnUiThread {
                val heights = requireNotNull(controller).placement!!.sectionHeights
                val minimum = (8 * InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density).toInt()
                viewport.value = heights.sum() + minimum * 5 - heights[1] / 2
                ime.value = true
            }
            step(400)
            assertTrue(requireNotNull(controller).placement!!.offsets[1] >= 0)
            ui.runOnUiThread { events.add(ScoreGainEvent("prototype", 1, 50)) }
            step(96); assertTrue(events.isNotEmpty()); assertTrue(frames.isNotEmpty())
            capture("portrait-pinned-score")
            ui.runOnUiThread { viewport.value = null; ime.value = false }
            step(1100); assertTrue(events.isEmpty())
        }
        ui.mainClock.autoAdvance = true
    }

    @Test fun scrollClippedScoreAnchorsPopupAndGeometryChangesDoNotRestartIt() {
        val events = mutableStateListOf<ScoreGainEvent>()
        val frames = mutableMapOf<String, ScorePopupFrame>()
        ActivityScenario.launch(GamePrototypeActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                val config = android.content.res.Configuration(LocalConfiguration.current).apply {
                    orientation = android.content.res.Configuration.ORIENTATION_LANDSCAPE
                }
                CompositionLocalProvider(LocalConfiguration provides config) {
                    CityGameTheme {
                        Box(Modifier.fillMaxWidth().height(185.dp)) {
                            GameContent(GameFixtures.state("ready"), {}, {}, {}, {}, {}, imeOverride = true,
                                scoreGains = events, onScoreGainFinished = { event -> events.removeAll { it.id == event.id } },
                                onScorePopupFrame = { frames[it.id] = it })
                        }
                    }
                }
            } }
            ui.waitForIdle(); ui.mainClock.autoAdvance = false
            val score = ui.onNodeWithTag("game-score")
            val before = score.fetchSemanticsNode().boundsInRoot
            val viewport = ui.onNodeWithTag("game-viewport").fetchSemanticsNode().boundsInRoot
            val scroll = ui.onNodeWithTag("landscape-game-body")
            scroll.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, before.top - viewport.top + before.height / 3) }
            step(500)
            val clipped = score.fetchSemanticsNode().boundsInRoot
            assertTrue("Expected partial header, before=$before viewport=$viewport clipped=$clipped", clipped.height > 0 && clipped.height < before.height)
            ui.runOnUiThread { events.add(ScoreGainEvent("prototype", 9, 50)) }
            step(64)
            val first = frames.getValue("prototype:9")
            capture("game-partial-scroll")
            scroll.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -10f) }
            step(64)
            assertTrue(frames.getValue("prototype:9").progress > first.progress)
            step(1000); assertTrue(events.isEmpty())
        }
        ui.mainClock.autoAdvance = true
    }
}
