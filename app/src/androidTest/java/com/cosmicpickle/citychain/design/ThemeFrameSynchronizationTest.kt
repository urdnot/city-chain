package com.cosmicpickle.citychain.design

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.ui.game.GameContent
import com.cosmicpickle.citychain.ui.menu.MainMenuContent
import com.cosmicpickle.citychain.ui.scores.HighScoresContent
import com.cosmicpickle.citychain.ui.theme.CityGameTheme
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** Observe the transition itself: advancing to idle would hide Material's container animation. */
class ThemeFrameSynchronizationTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun menuBackgroundsSwitchInTheSameFrame() = verify("menu")
    @Test fun scoresBackgroundsSwitchInTheSameFrame() = verify("scores")
    @Test fun gameBackgroundsSwitchInTheSameFrame() = verify("game")

    private fun verify(screen: String) {
        val mode = mutableStateOf(AppThemeMode.Light)
        var previousMode = AppThemeMode.Light
        val ins = InstrumentationRegistry.getInstrumentation()
        val out = File(requireNotNull(ins.targetContext.getExternalFilesDir(null)), "theme-frames").apply { mkdirs() }
        val samples = JSONArray()
        val failures = mutableListOf<String>()
        ActivityScenario.launch(MainMenuPrototypeActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                CityGameTheme(mode.value) {
                    when (screen) {
                        "menu" -> MainMenuContent("Легкая", false, true, true, true, {}, {}, {}, {}, {})
                        "scores" -> HighScoresContent(HighScoresFixtures.state("ready"), {}, {})
                        else -> GameContent(GameFixtures.state("ready"), {}, {}, {}, {}, {})
                    }
                }
            } }
            ui.waitForIdle()
            ui.mainClock.autoAdvance = false
            val tags = listOf("app-bar-title", "theme-toggle")
            fun bounds() = tags.associateWith { ui.onNodeWithTag(it).fetchSemanticsNode().boundsInWindow }
            var originalBounds = bounds()

            fun presentedFrame() {
                ui.waitForIdle() // autoAdvance is false: no animation frames are consumed here.
                val drawn = CountDownLatch(1)
                scenario.onActivity { activity ->
                    activity.window.decorView.postOnAnimation {
                        activity.window.decorView.postOnAnimation { drawn.countDown() }
                    }
                }
                check(drawn.await(5, TimeUnit.SECONDS)) { "Android frame was not presented" }
                ins.waitForIdleSync()
            }
            fun select(next: AppThemeMode) {
                previousMode = mode.value
                ui.runOnUiThread { mode.value = next }
                ui.mainClock.advanceTimeByFrame()
            }
            fun settle(next: AppThemeMode) {
                select(next); ui.mainClock.advanceTimeBy(1000); presentedFrame()
            }
            fun awaitInitialWindow() {
                // Activity/window transitions use real Android time, independent of mainClock.
                // Stabilise only the initial light screen; never wait out the theme transition.
                val deadline = android.os.SystemClock.uptimeMillis() + 5000
                var consecutive = 0
                while (consecutive < 3) {
                    presentedFrame()
                    val title = ui.onNodeWithTag("app-bar-title").fetchSemanticsNode().boundsInWindow
                    val bitmap = ins.uiAutomation.takeScreenshot()
                    val white = bitmap.getPixel(2, title.center.y.toInt()) == android.graphics.Color.WHITE &&
                        bitmap.getPixel(2, (title.bottom + title.height * 1.7f).toInt()) == android.graphics.Color.WHITE
                    bitmap.recycle()
                    consecutive = if (white) consecutive + 1 else 0
                    check(android.os.SystemClock.uptimeMillis() < deadline) { "Initial Activity window did not settle" }
                }
            }
            fun sample(series: String, time: Int) {
                presentedFrame()
                assertEquals("Geometry must not follow theme", originalBounds, bounds())
                val bitmap = ins.uiAutomation.takeScreenshot()
                // Empty patches: left of title/back icon, below bar but above the first content row.
                val title = ui.onNodeWithTag("app-bar-title").fetchSemanticsNode().boundsInWindow
                val x = 2
                val yBar = title.center.y.toInt()
                val yBody = (title.bottom + title.height * 1.7f).toInt()
                val bar = bitmap.getPixel(x, yBar)
                val body = bitmap.getPixel(x, yBody)
                fun colorOf(theme: AppThemeMode) = when (theme) {
                    AppThemeMode.Dark -> 0x000000
                    AppThemeMode.Light -> 0xffffff
                    AppThemeMode.Notebook -> 0xf8fbff
                }
                fun matches(color: Int, theme: AppThemeMode) = listOf(16, 8, 0).all {
                    abs(((color shr it) and 255) - ((colorOf(theme) shr it) and 255)) <= 3
                }
                // At t=0 SurfaceFlinger may still present the complete previous frame.
                // Both layers must agree; from t=16 onward both must be the target color.
                val ok = matches(bar, mode.value) && matches(body, mode.value) ||
                    time == 0 && matches(bar, previousMode) && matches(body, previousMode)
                val row = JSONObject().put("series", series).put("timeMs", time)
                    .put("composeTimeMs", ui.mainClock.currentTime).put("mode", mode.value.code)
                    .put("barRgb", bar and 0xffffff).put("bodyRgb", body and 0xffffff)
                    .put("barPoint", JSONArray(listOf(x, yBar))).put("bodyPoint", JSONArray(listOf(x, yBody)))
                    .put("matches", ok)
                samples.put(row)
                if (!ok) failures.add(row.toString())
                File(out, "$screen-$series-$time.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            }
            fun sweep(series: String) {
                var previous = 0
                for (time in listOf(0, 16, 32, 64, 128, 256)) {
                    if (time > previous) ui.mainClock.advanceTimeBy((time - previous).toLong())
                    sample(series, time); previous = time
                }
            }
            try {
                settle(AppThemeMode.Light); awaitInitialWindow(); originalBounds = bounds()
                select(AppThemeMode.Dark); sweep("light-dark")
                settle(AppThemeMode.Dark); select(AppThemeMode.Light); sweep("dark-light")
                settle(AppThemeMode.Dark); select(AppThemeMode.Notebook); sweep("dark-notebook")
                settle(AppThemeMode.Notebook); select(AppThemeMode.Light); sweep("notebook-light")
                settle(AppThemeMode.Light); select(AppThemeMode.Dark); sample("reverse-out", 0)
                select(AppThemeMode.Light); sweep("reverse-back")
            } finally {
                File(out, "$screen.json").writeText(JSONObject().put("screen", screen)
                    .put("samples", samples).put("failures", failures.size).toString(2))
                ui.mainClock.autoAdvance = true
            }
        }
        assertTrue("Unsynchronised frames: ${failures.joinToString()}", failures.isEmpty())
    }
}
