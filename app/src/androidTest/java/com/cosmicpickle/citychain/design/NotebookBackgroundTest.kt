package com.cosmicpickle.citychain.design

import android.content.pm.ActivityInfo
import android.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.cosmicpickle.citychain.ui.game.GameContent
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.ui.localization.*
import com.cosmicpickle.citychain.ui.menu.MainMenuContent
import com.cosmicpickle.citychain.ui.theme.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import kotlin.math.roundToInt

class NotebookBackgroundTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun blueGridReplacesRedMarginInBothOrientations() {
        val ins = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(MainMenuPrototypeActivity::class.java).use { scenario ->
            var step = 0
            for (orientation in listOf(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)) {
                scenario.onActivity { it.requestedOrientation = orientation }
                Thread.sleep(700)
                scenario.onActivity { activity -> activity.setContent {
                    CityGameTheme(AppThemeMode.Notebook) {
                        step = with(LocalDensity.current) { LocalCitiesAppearance.current.notebook!!.gridStep.roundToPx() }
                        Box(Modifier.fillMaxSize().citiesScreenBackground().testTag("paper"))
                    }
                } }
                ui.waitForIdle(); Thread.sleep(350)
                val bounds = ui.onNodeWithTag("paper").fetchSemanticsNode().boundsInWindow
                assertEquals(orientation == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, bounds.width > bounds.height)
                val frame = android.os.ParcelFileDescriptor.AutoCloseInputStream(
                    ins.uiAutomation.executeShellCommand("screencap -p")
                ).use { requireNotNull(android.graphics.BitmapFactory.decodeStream(it)) }
                val ox = bounds.left.roundToInt(); val oy = bounds.top.roundToInt()
                val mid = step / 2
                fun red(x: Int, y: Int) = Color.red(frame.getPixel(ox + x, oy + y))
                // Mid-cell paper is lighter than both axes' grid strokes at the same dp pitch.
                for (i in 1..5) {
                    assertTrue("vertical grid at $i*$step", red(i*step, 2*step+mid) + 5 < red(i*step+mid, 2*step+mid))
                    assertTrue("horizontal grid at $i*$step", red(2*step+mid, i*step) + 5 < red(2*step+mid, i*step+mid))
                }
                val firstLine = frame.getPixel(ox + step, oy + 2 * step + mid)
                assertTrue("Former margin should be blue", Color.blue(firstLine) > Color.red(firstLine))
                val hasRedMargin = (0 until bounds.width.roundToInt()).any { x ->
                    val c = frame.getPixel(ox+x, oy+2*step+mid)
                    Color.red(c) > Color.green(c)+15
                }
                assertFalse("Unexpected red margin in orientation $orientation", hasRedMargin)
                frame.recycle()
            }
        }
    }

    @Test fun cityFieldCoversGridThroughPauseAndResume() {
        val ins = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(GamePrototypeActivity::class.java).use { scenario ->
            var paused by mutableStateOf(false)
            var awaitingReply by mutableStateOf(false)
            var draft by mutableStateOf("")
            var theme by mutableStateOf(AppThemeMode.Notebook)
            scenario.onActivity { activity -> activity.setContent {
                CityGameTheme(theme) {
                    GameContent(GameFixtures.state("ready").copy(draft = draft, canEdit = !paused && !awaitingReply,
                        canSubmit = !paused && !awaitingReply, awaitingAiReply = awaitingReply),
                        {}, {}, {}, {}, {}, paused = paused, imeOverride = false)
                }
            } }
            ui.waitForIdle()
            val field = ui.onNodeWithTag("city-input").fetchSemanticsNode().boundsInWindow
            val caption = ui.onNodeWithTag("city-input-label", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
            fun sample() {
                ui.mainClock.advanceTimeByFrame()
                ui.waitForIdle()
                val presented = java.util.concurrent.CountDownLatch(1)
                scenario.onActivity { activity ->
                    val view = activity.window.decorView
                    view.postOnAnimation { view.postOnAnimation { presented.countDown() } }
                }
                check(presented.await(5, java.util.concurrent.TimeUnit.SECONDS))
                ins.waitForIdleSync()
                val bitmap = ins.uiAutomation.takeScreenshot()
                try {
                    val fill = citiesColors(theme).surface.toArgb()
                    val y = (field.bottom - field.height * .18f).toInt()
                    for (x in field.center.x.toInt() until (field.left + field.width * .7f).toInt())
                        assertEquals("Field interior, $theme paused=$paused", fill, bitmap.getPixel(x, y))
                    val captionY = caption.top.toInt() + 1
                    assertEquals("Caption backing", fill, bitmap.getPixel(caption.center.x.toInt(), captionY))
                    if (theme == AppThemeMode.Notebook) {
                        val margin = (1 until field.left.toInt() - 2).map { bitmap.getPixel(it, y) }
                        assertTrue("Grid visible next to field", margin.distinct().size > 1)
                    }
                } finally { bitmap.recycle() }
            }
            ui.mainClock.autoAdvance = false
            try {
                for (value in listOf("", "Москва")) {
                    scenario.onActivity { draft = value }
                    sample()
                    for (next in listOf(true, false)) {
                        scenario.onActivity { paused = next }
                        repeat(12) { sample() }
                    }
                }
                for (next in listOf(true, false)) {
                    scenario.onActivity { awaitingReply = next }
                    repeat(12) { sample() }
                }
                scenario.onActivity { paused = true }
                sample()
                for (mode in listOf(AppThemeMode.Light, AppThemeMode.Dark, AppThemeMode.Notebook)) {
                    scenario.onActivity { theme = mode }
                    ui.mainClock.advanceTimeByFrame()
                    ui.waitForIdle()
                    ui.mainClock.advanceTimeBy(500)
                    sample()
                }
            } finally { ui.mainClock.autoAdvance = true }
        }
    }

    @Test fun paletteNamesAndNextActionAreLocalized() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ActivityScenario.launch(MainMenuPrototypeActivity::class.java).use { scenario ->
            var language by mutableStateOf(GameLanguage.Russian)
            scenario.onActivity { activity -> activity.setContent {
                CompositionLocalProvider(LocalGameLanguage provides language,
                    LocalGamePresentation provides GamePresentationProfiles.production.require(language)) {
                    CityGameTheme(AppThemeMode.Notebook) {
                        MainMenuContent("", false, false, false, false, {}, {}, {}, {}, {})
                    }
                }
            } }
            for (lang in listOf(GameLanguage.Russian, GameLanguage.Ukrainian, GameLanguage.English)) {
                ui.runOnIdle { language = lang }
                val strings = GameStrings(context, lang)
                ui.onNodeWithTag("theme-toggle").assertContentDescriptionEquals(strings.text(R.string.enable_light_theme))
                    .assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription,
                        strings.text(R.string.notebook_theme)))
            }
        }
    }
}
