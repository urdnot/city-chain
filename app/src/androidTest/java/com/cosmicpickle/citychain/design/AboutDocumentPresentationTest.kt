package com.cosmicpickle.citychain.design

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.ui.about.*
import com.cosmicpickle.citychain.ui.localization.LocalGameLanguage
import com.cosmicpickle.citychain.ui.theme.CityGameTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class AboutDocumentPresentationTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val ins get() = InstrumentationRegistry.getInstrumentation()
    private fun node(tag: String) = ui.onNodeWithTag(tag, useUnmergedTree = true)
    private fun ready() = ui.waitUntil(10000) { ui.onAllNodesWithTag("about-paragraph-0").fetchSemanticsNodes().isNotEmpty() }
    private fun capture(name: String) {
        ui.waitForIdle(); SystemClock.sleep(500); ins.waitForIdleSync()
        val dir = File(ins.targetContext.getExternalFilesDir(null), "about-screen-content").apply { mkdirs() }
        val bitmap = ins.uiAutomation.takeScreenshot()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        File(dir, "$name.json").writeText(org.json.JSONObject().put("iteration", 1).put("api", android.os.Build.VERSION.SDK_INT)
            .put("widthPx", bitmap.width).put("heightPx", bitmap.height).put("fontScale", 1.5)
            .put("densityDpi", ins.targetContext.resources.displayMetrics.densityDpi).put("fixture", name).toString(2))
        bitmap.recycle()
    }

    @Test fun markdownLinkThemeAndLargeTextScrollUseStablePanelAndSingleRead() {
        val reads = AtomicInteger()
        val loader = AboutDocumentLoader { path -> reads.incrementAndGet(); ins.targetContext.assets.open(path).bufferedReader().use { it.readText() } }
        val mode = mutableStateOf(AppThemeMode.Light)
        val opened = mutableListOf<String>()
        var failHandler = false
        val handler = object : UriHandler {
            override fun openUri(uri: String) { opened.add(uri); if (failHandler) throw IllegalArgumentException("No browser") }
        }
        ActivityScenario.launch(MainMenuPrototypeActivity::class.java).use { scenario ->
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            ui.waitUntil(10000) { var landscape = false; scenario.onActivity { landscape = it.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }; landscape }
            scenario.onActivity { it.setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalGameLanguage provides GameLanguage.Russian, LocalUriHandler provides handler,
                    LocalDensity provides Density(density.density, 1.5f)) {
                    CityGameTheme(mode.value, { mode.value = mode.value.next() }) { AboutDocumentScreen({}, loader) }
                }
            } }
            ready(); ui.waitForIdle()
            val panel = node("app-bar-title").fetchSemanticsNode().boundsInRoot
            val layouts = mutableListOf<TextLayoutResult>()
            node("about-paragraph-0").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val first = layouts.single()
            assertEquals(13f, first.layoutInput.style.fontSize.value, .001f)
            assertEquals(20f, first.layoutInput.style.lineHeight.value, .001f)
            assertTrue(first.layoutInput.text.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
            node("about-paragraph-0").performTouchInput { click(center) }
            assertTrue(opened.isEmpty())
            val sourceUrl = "https://www.geonames.org/"
            val licenseUrl = "https://creativecommons.org/licenses/by/4.0/"
            val policyUrl = "https://urdnot.github.io/citychain-private-policy/"
            fun clickLink(paragraph: Int, url: String) {
                node("about-paragraph-$paragraph").performScrollTo().performFirstLinkClick {
                    (it.item as? LinkAnnotation.Url)?.url == url
                }
            }
            clickLink(1, sourceUrl)
            clickLink(1, licenseUrl)
            clickLink(4, policyUrl)
            ui.runOnIdle { assertEquals(listOf(sourceUrl, licenseUrl, policyUrl), opened) }
            node("about-paragraph-4").assertIsDisplayed()
            assertEquals(panel, node("app-bar-title").fetchSemanticsNode().boundsInRoot)
            assertEquals(1, reads.get())
            capture("about-landscape-font150-end-light")
            node("theme-toggle").performClick(); ui.waitForIdle()
            assertEquals(1, reads.get())
            node("about-paragraph-4").assertIsDisplayed()
            assertEquals(panel, node("app-bar-title").fetchSemanticsNode().boundsInRoot)
            capture("about-landscape-font150-end-dark")
            ui.runOnIdle { failHandler = true }
            clickLink(1, licenseUrl)
            clickLink(4, policyUrl)
            node("about-paragraph-4").assertIsDisplayed()
            ui.runOnIdle { assertEquals(listOf(sourceUrl, licenseUrl, policyUrl, licenseUrl, policyUrl), opened) }
            assertEquals(1, reads.get())
        }
    }

    @Test fun retryAndLanguageChangeNeverDisplayStaleTranslation() {
        val reads = AtomicInteger()
        val blockEnglish = CountDownLatch(1)
        val language = mutableStateOf(GameLanguage.Russian)
        val loader = AboutDocumentLoader { path ->
            if (reads.incrementAndGet() == 1) throw IOException("Read error")
            if (path.endsWith("en.md")) check(blockEnglish.await(10, TimeUnit.SECONDS))
            ins.targetContext.assets.open(path).bufferedReader().use { it.readText() }
        }
        try {
            ActivityScenario.launch(MainMenuPrototypeActivity::class.java).use { scenario ->
                scenario.onActivity { it.setContent {
                    CompositionLocalProvider(LocalGameLanguage provides language.value) {
                        CityGameTheme { AboutDocumentScreen({}, loader) }
                    }
                } }
                ui.waitUntil(10000) { ui.onAllNodesWithText("Повторить действие").fetchSemanticsNodes().isNotEmpty() }
                ui.onNodeWithText("Повторить действие").performClick()
                ready(); node("about-paragraph-0").assertTextContains("игра в города", substring = true)
                ui.runOnIdle { language.value = GameLanguage.English }
                ui.waitForIdle()
                node("about-paragraph-0").assertDoesNotExist()
                blockEnglish.countDown()
                ready(); node("about-paragraph-0").assertTextContains("city-name word game", substring = true)
                assertEquals(3, reads.get())
            }
        } finally { blockEnglish.countDown() }
    }
}
