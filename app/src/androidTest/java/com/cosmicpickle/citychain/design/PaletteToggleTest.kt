package com.cosmicpickle.citychain.design

import android.graphics.Bitmap
import android.graphics.Color
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.ui.menu.MainMenuContent
import com.cosmicpickle.citychain.ui.theme.CityGameTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.math.roundToInt

class PaletteToggleTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun paletteGeometryTintAndSingleActionFollowTheme() {
        ActivityScenario.launch(MainMenuPrototypeActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                var mode by remember { mutableStateOf(AppThemeMode.Light) }
                CityGameTheme(mode, { mode = mode.next() }) {
                    MainMenuContent("Легкая", false, true, true, true, {}, {}, {}, {}, {})
                }
            } }
            ui.waitForIdle()
            val button = ui.onNodeWithTag("theme-toggle")
            val icon = ui.onNodeWithTag("theme-palette-icon", useUnmergedTree = true)
            button.assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp).assertHasClickAction()
            icon.assertWidthIsEqualTo(24.dp).assertHeightIsEqualTo(24.dp).assertIsDisplayed()
            ui.onAllNodesWithText("T", useUnmergedTree = true).assertCountEquals(0)
            ui.onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag("theme-toggle")), useUnmergedTree = true)
                .assertCountEquals(0)
            val tags = listOf("theme-toggle", "app-bar-title", "menu-start", "menu-difficulty", "menu-language", "menu-scores")
            fun bounds() = tags.map { ui.onNodeWithTag(it).fetchSemanticsNode().boundsInWindow }
            val initial = bounds()
            val ins = InstrumentationRegistry.getInstrumentation()
            val out = File(requireNotNull(ins.targetContext.getExternalFilesDir(null)), "palette-preview").apply { mkdirs() }
            for (dark in listOf(false, true)) {
                if (dark) button.performClick()
                ui.waitForIdle()
                // End the ordinary touch ripple; background synchrony has its own frame test.
                Thread.sleep(600)
                val frame = ins.uiAutomation.takeScreenshot()
                val rect = icon.fetchSemanticsNode().boundsInWindow
                val ink = if (dark) Color.WHITE else Color.BLACK
                val paper = if (dark) Color.BLACK else Color.WHITE
                fun pixel(x: Float, y: Float) = frame.getPixel(
                    (rect.left + x * rect.width / 24).roundToInt(),
                    (rect.top + y * rect.height / 24).roundToInt())
                // Four original circle centres plus a point on the outline and an empty patch.
                for ((x, y) in listOf(7.5f to 11.5f, 9f to 7.5f, 13.5f to 6.75f, 17f to 10f, 12f to 3f)) {
                    assertEquals("Palette ink at $x,$y dark=$dark", ink, pixel(x, y))
                }
                assertEquals(paper, pixel(12f, 12f))
                assertEquals(initial, bounds())
                button.assertContentDescriptionEquals(if (dark) "Включить тему «Тетрадь в клетку»" else "Включить тёмную тему")
                    .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, if (dark) "Тёмная тема" else "Светлая тема"))
                File(out, if (dark) "menu-dark.png" else "menu-light.png").outputStream().use {
                    frame.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                frame.recycle()
            }
        }
    }
}
