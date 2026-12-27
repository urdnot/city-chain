package com.cosmicpickle.citychain.design

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.ui.menu.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class LandscapeMenuPresentationTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val ins get() = InstrumentationRegistry.getInstrumentation()
    private fun node(tag: String) = ui.onNodeWithTag(tag, useUnmergedTree = true)
    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(command))
        .bufferedReader().use { it.readText() }
    private fun host(fixture: String = "ready", landscape: Boolean = false, block: (ActivityScenario<MainMenuPrototypeActivity>) -> Unit) {
        ActivityScenario.launch<MainMenuPrototypeActivity>(Intent(ins.targetContext, MainMenuPrototypeActivity::class.java)
            .putExtra("fixture", fixture)
            .putExtra("previewOrientation", if (landscape) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)).use { s ->
            rotate(s, landscape); block(s)
        }
    }
    @Test fun continueSubtitleFitsButtonAndRetainsFullAccessibleText() {
        for (landscape in listOf(false, true)) host(landscape = landscape) { scenario ->
            for (city in listOf("Осло", "Петропавловск-Камчатский".repeat(4))) {
                val subtitle = "RU - $city"
                scenario.onActivity { activity ->
                    activity.setContent {
                        val density = LocalDensity.current.density
                        CompositionLocalProvider(LocalDensity provides Density(density, 1.5f)) {
                            MenuDesignTheme {
                                MainMenuContent("Легкая", false, true, true, true, {}, {}, {}, {}, {},
                                    onResumeGame = {}, continueSubtitle = subtitle)
                            }
                        }
                    }
                }
                val button = ui.onNodeWithTag("menu-continue").performScrollTo()
                button.assert(hasText(subtitle)).assertHasClickAction()
                ui.onAllNodes(hasText(subtitle)).assertCountEquals(1)
                val child = ui.onNodeWithText(subtitle, useUnmergedTree = true)
                val result = mutableListOf<TextLayoutResult>()
                child.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(result) }
                val text = result.single()
                assertEquals(1, text.lineCount)
                assertEquals(city.length > 10, text.isLineEllipsized(0))
                assertEquals(button.fetchSemanticsNode().boundsInRoot.width * 0.8f,
                    text.size.width.toFloat(), 1f)
            }
        }
    }

    private fun rotate(s: ActivityScenario<MainMenuPrototypeActivity>, landscape: Boolean) {
        s.onActivity { it.requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        ui.waitUntil(10000) {
            var ready = false
            s.onActivity { ready = it.resources.configuration.orientation == if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT }
            ready
        }
        ins.waitForIdleSync(); SystemClock.sleep(500); ui.waitForIdle()
    }
    private fun layout(tag: String): TextLayoutResult {
        val values = mutableListOf<TextLayoutResult>()
        node(tag).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(values) }
        return values.single()
    }
    private fun capture(name: String, fontScale: Float = 1f) {
        ui.waitForIdle(); ins.waitForIdleSync(); SystemClock.sleep(500)
        val profile = InstrumentationRegistry.getArguments().getString("profile") ?: "current"
        val dir = File(ins.targetContext.getExternalFilesDir(null), "menu-landscape-evidence/$profile").apply { mkdirs() }
        val bitmap = ins.uiAutomation.takeScreenshot()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val density = ins.targetContext.resources.displayMetrics.density
        val data = JSONObject().put("api", Build.VERSION.SDK_INT).put("profile", profile).put("fixture", name)
            .put("widthPx", bitmap.width).put("heightPx", bitmap.height).put("densityDpi", density * 160)
            .put("widthDp", bitmap.width / density).put("heightDp", bitmap.height / density).put("fontScale", fontScale)
            .put("orientation", if (bitmap.width > bitmap.height) "landscape" else "portrait").put("debugPrototype", true)
        File(dir, "$name.json").writeText(data.toString(2))
        shell("mkdir -p /data/local/tmp/menu-landscape-evidence/$profile")
        for (ext in listOf("png", "json")) shell("cp ${dir.absolutePath}/$name.$ext /data/local/tmp/menu-landscape-evidence/$profile/$name.$ext")
    }
    @Test fun equalHalvesReduceHeightAndPortraitReturnsWithSameChoice() = host { s ->
        val start = node("menu-start").fetchSemanticsNode().boundsInRoot
        val scores = node("menu-scores").fetchSemanticsNode().boundsInRoot
        val a = node("menu-difficulty").fetchSemanticsNode().boundsInRoot
        val b = node("menu-language").fetchSemanticsNode().boundsInRoot
        assertEquals(start.width, a.width, 1f); assertEquals(a.width, b.width, 1f); assertTrue(a.bottom < b.top)
        val portraitHeight = node("menu-about").fetchSemanticsNode().boundsInRoot.bottom - start.top
        capture("portrait-ready")
        repeat(2) { ui.onNodeWithContentDescription("Следующая сложность").performClick() }
        rotate(s, true)
        val left = node("menu-difficulty").fetchSemanticsNode().boundsInRoot
        val right = node("menu-language").fetchSemanticsNode().boundsInRoot
        val landscapeStart = node("menu-start").fetchSemanticsNode().boundsInRoot
        val landscapeScores = node("menu-scores").fetchSemanticsNode().boundsInRoot
        val density = ins.targetContext.resources.displayMetrics.density
        assertEquals(left.top, right.top, 1f); assertEquals(left.width, right.width, 1f)
        assertEquals(landscapeStart.left, left.left, 1f); assertEquals(landscapeStart.right, right.right, 1f)
        assertEquals(14 * density, right.left - left.right, 1f)
        val landscapeAbout = node("menu-about").fetchSemanticsNode().boundsInRoot
        assertEquals(landscapeScores.width, landscapeAbout.width, 1f)
        assertEquals(landscapeScores.height, landscapeAbout.height, 1f)
        assertEquals(landscapeScores.top, landscapeAbout.top, 1f)
        assertEquals(landscapeStart.left, landscapeScores.left, 1f)
        assertEquals(landscapeStart.right, landscapeAbout.right, 1f)
        assertEquals(14 * density, landscapeAbout.left - landscapeScores.right, 1f)
        // Portrait loses one selector row (62+14) and one action row (56+14).
        assertEquals(146 * density, portraitHeight - (landscapeScores.bottom - landscapeStart.top), 2f)
        assertEquals("Сражение", layout("menu-value-Сложность").layoutInput.text.text)
        node("menu-value-Язык").assertTextEquals("Русский")
        for (description in listOf("Предыдущая сложность", "Следующая сложность", "Предыдущий язык", "Следующий язык")) {
            ui.onNodeWithContentDescription(description).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        }
        ui.onNodeWithContentDescription("Следующая сложность").assertIsNotEnabled()
        ui.onNodeWithContentDescription("Предыдущий язык").assertIsNotEnabled()
        capture("landscape-ready")
        rotate(s, false)
        ui.onNodeWithText("Сражение").assertExists()
        assertTrue(node("menu-difficulty").fetchSemanticsNode().boundsInRoot.bottom < node("menu-language").fetchSemanticsNode().boundsInRoot.top)
        ui.onNodeWithText("Новая игра").performClick(); s.onActivity { assertEquals("Start:2", it.lastEvent) }
    }
    @Test fun longOptionsUseThreeDotsWithFullSemanticsAndScaleRecalculation() = host("long-values", landscape = true) { s ->
        val fullDifficulty = "Очень длинное название уровня сложности"
        val fullLanguage = "Очень длинное название языка"
        for ((tag, full) in listOf("menu-value-Сложность" to fullDifficulty, "menu-value-Язык" to fullLanguage)) {
            node(tag).assertTextEquals(full)
            val result = layout(tag)
            assertTrue(result.layoutInput.text.text.endsWith("...")); assertFalse(result.layoutInput.text.text.contains('…'))
            assertEquals(1, result.lineCount); assertFalse(result.didOverflowWidth)
            assertEquals(1, node(tag).fetchSemanticsNode().config[SemanticsProperties.Text].size)
        }
        val original = layout("menu-value-Сложность").layoutInput.text.text
        val originalLayout = layout("menu-value-Сложность")
        var nextWidth = 0
        capture("landscape-long-values")
        s.onActivity { activity -> activity.setContent {
            val d = LocalDensity.current
            nextWidth = rememberTextMeasurer().measure(fullDifficulty.take(original.length - 3 + 1) + "...",
                originalLayout.layoutInput.style, softWrap = false).size.width
            CompositionLocalProvider(LocalDensity provides Density(d.density, 2f)) {
                MenuDesignTheme { MainMenuContent(fullDifficulty, true, true, true, true, {}, {}, {}, {}, {},
                    languageDisplay = fullLanguage) }
            }
        } }
        ui.waitForIdle()
        assertTrue(nextWidth > originalLayout.size.width)
        node("menu-difficulty").performScrollTo()
        val large = layout("menu-value-Сложность")
        assertTrue(large.layoutInput.text.text.endsWith("...")); assertTrue(large.layoutInput.text.text.length < original.length)
        assertFalse(large.didOverflowWidth); node("menu-value-Сложность").assertTextEquals(fullDifficulty)
        capture("landscape-long-values-font2", 2f)
    }
    @Test fun largeFontErrorKeepsEveryActionReachable() = host(landscape = true) { s ->
        var retries = 0
        s.onActivity { a -> a.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, 2f)) {
                MenuDesignTheme { MainMenuContent("Сражение", true, false, true, true, {}, {}, {}, {}, { retries++ },
                    notices = listOf(MenuNotice("Не удалось сохранить настройки", MenuRetry.WriteSettings, "Повторить сохранение настроек")),
                    ) }
            }
        } }
        ui.waitForIdle()
        for (tag in listOf("menu-start", "menu-difficulty", "menu-language", "menu-scores", "menu-about")) node(tag).performScrollTo().assertIsDisplayed()
        node("menu-start").performScrollTo().assertHeightIsAtLeast(48.dp)
        capture("landscape-error-font2-top", 2f)
        ui.onNodeWithText("Повторить сохранение настроек").performScrollTo().assertIsDisplayed().performClick()
        ui.runOnIdle { assertEquals(1, retries) }
        capture("landscape-error-font2-bottom", 2f)
    }
}
