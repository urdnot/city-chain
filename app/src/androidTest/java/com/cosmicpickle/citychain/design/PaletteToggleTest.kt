package com.cosmicpickle.citychain.design

import android.graphics.Bitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.graphics.toArgb
import com.cosmicpickle.citychain.ui.theme.citiesColors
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

    @Test fun continueSubtitleContrastFollowsTheme() {
        val subtitle = "RU - " + "Петропавловск-Камчатский".repeat(4)
        ActivityScenario.launch(MainMenuPrototypeActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                var mode by remember { mutableStateOf(AppThemeMode.Light) }
                CityGameTheme(mode, { mode = mode.next() }) {
                    MainMenuContent("Свободный", false, true, true, true, {}, {}, {}, {}, {},
                        onResumeGame = {}, continueSubtitle = subtitle)
                }
            } }
            fun layout(text: String): TextLayoutResult {
                val results = mutableListOf<TextLayoutResult>()
                ui.onNodeWithText(text, useUnmergedTree = true)
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
                return results.single()
            }
            for (mode in listOf(AppThemeMode.Light, AppThemeMode.Dark, AppThemeMode.Notebook)) {
                val palette = citiesColors(mode)
                val titleColor = layout("Продолжить").layoutInput.style.color
                val caption = layout(subtitle)
                val color = caption.layoutInput.style.color
                assertEquals(palette.onPrimary, titleColor)
                assertEquals(titleColor.copy(alpha = 0.78f), color)
                assertTrue(caption.isLineEllipsized(0))
                val background = palette.primary.luminance()
                fun contrast(ink: Float) = (maxOf(ink, background) + 0.05f) / (minOf(ink, background) + 0.05f)
                val ratio = contrast(color.compositeOver(palette.primary).luminance())
                assertTrue("$mode subtitle contrast $ratio", ratio >= 4.5f && ratio < contrast(titleColor.luminance()))
                if (mode != AppThemeMode.Notebook) ui.onNodeWithTag("theme-toggle").performClick()
            }
        }
    }

    @Test fun paletteGeometryTintAndSingleActionFollowTheme() {
        ActivityScenario.launch(MainMenuPrototypeActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                var mode by remember { mutableStateOf(AppThemeMode.Light) }
                CityGameTheme(mode, { mode = mode.next() }) {
                    MainMenuContent("Свободный", false, true, true, true, {}, {}, {}, {}, {})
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
                val colors = citiesColors(if (dark) AppThemeMode.Dark else AppThemeMode.Light)
                val ink = colors.onSurface.toArgb()
                val paper = colors.surface.toArgb()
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
