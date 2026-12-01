package com.example.citygame.design

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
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
                    GameContent(GameFixtures.state("ready").copy(score = displayedScore.longValue), {}, {}, {}, {}, {}, {}, imeOverride = false,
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
            assertEquals(35.84f * gameScale, start.fontSize.value, .001f)
            val density = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
            assertEquals(start.numberRight + 8f * density, start.translationX, 1f)
            val travel = androidx.compose.animation.core.LinearOutSlowInEasing.transform(start.progress) * 72f * density
            assertEquals(start.anchor.center.y, start.translationY + travel + start.textSize.height / 2f, 1f)
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            ui.onNodeWithTag("game-score").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val textRight = scoreNode.boundsInRoot.left + layouts.single().getLineRight(0)
            val viewportLeft = ui.onNodeWithTag("game-viewport").fetchSemanticsNode().boundsInRoot.left
            assertEquals(textRight - viewportLeft, start.numberRight, 1f)
            capture("game-start-light")
            step(240)
            val middle = frames.getValue("prototype:1")
            assertTrue(middle.translationY < start.translationY)
            assertTrue(middle.alpha < start.alpha)
            assertEquals(1.05f, middle.scale, .001f)
            ui.runOnUiThread { mode.value = AppThemeMode.Dark; displayedScore.longValue = 10000L; events.add(ScoreGainEvent("prototype", 3, 50)) }
            step(64)
            assertTrue(frames.getValue("prototype:1").progress > middle.progress)
            assertEquals(Color(0xFFFFD54F), frames.getValue("prototype:1").color)
            assertTrue(frames.getValue("prototype:3").progress < frames.getValue("prototype:1").progress)
            assertTrue(frames.getValue("prototype:3").numberRight > start.numberRight)
            assertEquals(before, bounds())
            // Decorative text is absent from both accessibility trees.
            ui.onAllNodesWithText("+50", useUnmergedTree = true).assertCountEquals(0)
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
                        onFrame = { frames[it.id] = it }, numberRight = 80f)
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

    @Test fun scoreHiddenByPortraitPlacementDoesNotUseStaleAnchor() {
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
                        GameContent(GameFixtures.state("ready"), {}, {}, {}, {}, {}, {},
                            imeOverride = ime.value, resize = controller, resizeViewportPx = viewport.value,
                            scoreGains = events, onScoreGainFinished = { event -> events.removeAll { it.id == event.id } },
                            onScorePopupFrame = { frames[it.id] = it })
                    }
                }
            }
            ui.waitForIdle(); ui.mainClock.autoAdvance = false
            // A measured score exists first; the new IME placement omits it entirely.
            ui.runOnUiThread {
                val heights = requireNotNull(controller).placement!!.sectionHeights
                val minimum = (8 * InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density).toInt()
                viewport.value = heights.sum() + minimum * 5 - heights[1] / 2
                ime.value = true
            }
            step(400)
            assertFalse(requireNotNull(controller).placement!!.scoreVisible)
            ui.runOnUiThread { events.add(ScoreGainEvent("prototype", 1, 50)) }
            step(96); assertTrue(events.isEmpty()); assertTrue(frames.isEmpty())
            capture("portrait-hidden-score")
            ui.runOnUiThread { viewport.value = null; ime.value = false }
            step(400); assertTrue(events.isEmpty()); assertTrue(frames.isEmpty())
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
                        Box(Modifier.fillMaxWidth().height(300.dp)) {
                            GameContent(GameFixtures.state("ready"), {}, {}, {}, {}, {}, {}, imeOverride = true,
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
            scroll.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, before.top - viewport.top + before.height / 2) }
            step(64)
            val clipped = score.fetchSemanticsNode().boundsInRoot
            assertTrue("Score must remain partially visible", clipped.height > 0 && clipped.height < before.height)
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
