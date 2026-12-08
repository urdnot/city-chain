package com.cosmicpickle.citychain.design

import android.content.pm.ActivityInfo
import android.graphics.Color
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

    @Test fun gridAndSingleMarginKeepTheirDpSizeInBothOrientations() {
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
                val frame = ins.uiAutomation.takeScreenshot()
                val ox = bounds.left.roundToInt(); val oy = bounds.top.roundToInt()
                val mid = step / 2
                fun red(x: Int, y: Int) = Color.red(frame.getPixel(ox + x, oy + y))
                // Mid-cell paper is lighter than both axes' grid strokes at the same dp pitch.
                for (i in 2..5) {
                    assertTrue("vertical grid at $i*$step", red(i*step, 2*step+mid) + 5 < red(i*step+mid, 2*step+mid))
                    assertTrue("horizontal grid at $i*$step", red(2*step+mid, i*step) + 5 < red(2*step+mid, i*step+mid))
                }
                val marginPixels = (0 until bounds.width.roundToInt()).filter { x ->
                    val c = frame.getPixel(ox+x, oy+2*step+mid)
                    Color.red(c) > Color.green(c)+15
                }
                assertTrue("one narrow red margin", marginPixels.size in 1..4)
                assertTrue(marginPixels.all { kotlin.math.abs(it-step) <= 2 })
                frame.recycle()
            }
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
