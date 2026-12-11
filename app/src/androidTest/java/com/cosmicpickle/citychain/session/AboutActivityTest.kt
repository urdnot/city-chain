package com.cosmicpickle.citychain.session

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.data.settings.*
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.design.MainMenuPrototypeActivity
import com.cosmicpickle.citychain.ui.menu.MainMenuContent
import com.cosmicpickle.citychain.ui.theme.CityGameTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class AboutActivityTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val ins get() = InstrumentationRegistry.getInstrumentation()
    private fun node(tag: String) = ui.onNodeWithTag(tag)
    private class Settings(language: GameLanguage) : LastGameSettingsRepository {
        override val settings = MutableStateFlow(LastGameSettings(Difficulty.Medium, language))
        override suspend fun read() = settings.value
        override suspend fun setDifficulty(difficulty: Difficulty) { settings.value = settings.value.copy(difficulty = difficulty) }
        override suspend fun setLanguage(language: GameLanguage) { settings.value = settings.value.copy(language = language) }
    }
    private class Factory(language: GameLanguage) : ViewModelProvider.Factory {
        val settings = Settings(language)
        val workers = mutableListOf<TrackedWorker>()
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val worker = TrackedWorker().also { workers.add(it) }
            @Suppress("UNCHECKED_CAST")
            return GameViewModel(appearance = MemoryAppearanceSettings(AppThemeMode.Light)) { scope -> GameCoordinator(scope, settings, TestScores,
                GameRuntimeFactory { _, _ -> error("About must not open a game runtime") }, worker) } as T
        }
    }
    private fun capture(name: String, fontScale: Float = 1f) {
        ui.waitForIdle(); SystemClock.sleep(500); ins.waitForIdleSync()
        val dir = File(ins.targetContext.getExternalFilesDir(null), "about-screen-content").apply { mkdirs() }
        val bitmap = ins.uiAutomation.takeScreenshot()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        File(dir, "$name.json").writeText(JSONObject().put("iteration", 1).put("api", Build.VERSION.SDK_INT)
            .put("widthPx", bitmap.width).put("heightPx", bitmap.height)
            .put("densityDpi", ins.targetContext.resources.displayMetrics.densityDpi)
            .put("fontScale", fontScale).put("state", name).toString(2))
        bitmap.recycle()
    }
    private fun rotate(s: ActivityScenario<MenuTestHost>, landscape: Boolean) {
        val orientation = if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
        s.onActivity { it.requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        ui.waitUntil(10000) { var ready = false; s.onActivity { ready = it.resources.configuration.orientation == orientation }; ready }
        ui.waitForIdle(); SystemClock.sleep(400)
    }

    @Test fun localizedNavigationPreservesSettingsAndAboutAcrossRotation() {
        for ((language, label) in listOf(GameLanguage.Russian to "Об игре", GameLanguage.English to "About", GameLanguage.Ukrainian to "Про гру")) {
            val factory = Factory(language); MenuTestHost.factory = factory
            try {
                ActivityScenario.launch(MenuTestHost::class.java).use { scenario ->
                    lateinit var model: GameViewModel; scenario.onActivity { model = it.model }
                    ui.waitUntil(10000) { model.state.value.canStart }; ui.waitForIdle()
                    rotate(scenario, false)
                    val selected = model.state.value.displayedSettings
                    val back = ui.onNodeWithContentDescription(com.cosmicpickle.citychain.ui.localization.GameStrings(ins.targetContext, language).text(com.cosmicpickle.citychain.R.string.back_menu))
                    node("menu-about").assertTextEquals(label).performClick()
                    ui.waitUntil(10000) { model.state.value.route == SessionRoute.About }
                    node("app-bar-title").assertTextEquals(label)
                    ui.waitUntil(10000) { ui.onAllNodesWithTag("about-paragraph-0").fetchSemanticsNodes().isNotEmpty() }
                    val expected = ins.targetContext.assets.open("about/about-${language.code}.md").bufferedReader().use { it.readText() }
                    val document = com.cosmicpickle.citychain.ui.about.parseAboutMarkdown(expected)
                    node("about-paragraph-0").assertTextEquals(document.paragraphs.first().text)
                    node("about-paragraph-4").performScrollTo().assertIsDisplayed().assertTextEquals(document.paragraphs.last().text)
                    back.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
                    node("theme-toggle").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
                    if (language == GameLanguage.Russian) {
                        capture("about-portrait-light")
                        node("theme-toggle").performClick()
                        ui.waitUntil(5000) { model.theme.value == AppThemeMode.Dark }
                        capture("about-portrait-dark")
                        rotate(scenario, true)
                        assertEquals(SessionRoute.About, model.state.value.route)
                        node("app-bar-title").assertTextEquals(label)
                        capture("about-landscape-dark")
                        node("theme-toggle").performClick()
                        ui.waitUntil(5000) { model.theme.value == AppThemeMode.Notebook }
                        node("theme-toggle").performClick()
                        ui.waitUntil(5000) { model.theme.value == AppThemeMode.Light }
                        capture("about-landscape-light")
                    }
                    back.performClick()
                    ui.waitUntil(10000) { model.state.value.route == SessionRoute.Menu }
                    assertEquals(selected, model.state.value.displayedSettings)
                    if (language == GameLanguage.Russian) {
                        capture("menu-landscape-light")
                        node("theme-toggle").performClick()
                        capture("menu-landscape-dark")
                        rotate(scenario, false)
                        capture("menu-portrait-dark")
                        node("theme-toggle").performClick()
                        capture("menu-portrait-light")
                    }
                    node("menu-about").performClick()
                    ui.waitUntil(10000) { model.state.value.route == SessionRoute.About }
                    Espresso.pressBack()
                    ui.waitUntil(10000) { model.state.value.route == SessionRoute.Menu }
                    assertEquals(selected, model.state.value.displayedSettings)
                    assertNull(model.state.value.session)
                }
            } finally { MenuTestHost.factory = null; factory.workers.forEach { it.awaitClosed() } }
        }
    }

    @Test fun largeFontKeepsNewActionReachable() {
        ActivityScenario.launch(MainMenuPrototypeActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 1.5f)) {
                    CityGameTheme { MainMenuContent("Легкая", false, true, true, true, {}, {}, {}, {}, {}) }
                }
            } }
            node("menu-about").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            node("menu-start").performScrollTo().assertIsDisplayed()
            capture("menu-font150", 1.5f)
        }
    }
}
