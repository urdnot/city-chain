package com.cosmicpickle.citychain.design

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.Density
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.ui.game.*
import com.cosmicpickle.citychain.ui.localization.*
import com.cosmicpickle.citychain.ui.menu.MainMenuContent
import com.cosmicpickle.citychain.ui.theme.LocalAppTheme
import com.cosmicpickle.citychain.ui.theme.CityGameTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Fresh controlled matrix. Production activities and engine are tested separately. */
class PreReleaseMatrixTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val ins get() = InstrumentationRegistry.getInstrumentation()
    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
        ins.uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText().trim() }
    private fun node(tag: String) = ui.onNodeWithTag(tag, true)
    private fun capture(name: String) {
        ui.mainClock.advanceTimeBy(100); ui.waitForIdle(); ins.waitForIdleSync()
        // Native rotation/window surfaces settle independently of Compose idleness.
        android.os.SystemClock.sleep(1200)
        val dir = File(ins.targetContext.getExternalFilesDir(null), "pre-release-matrix").apply { mkdirs() }
        ins.uiAutomation.takeScreenshot().let { bitmap ->
            File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }

    @Test fun languagesThemesOrientationsWithRealIme() = matrix(false)
    @Test fun boundaryLargeTextWithRealIme() = matrix(true)

    private fun matrix(boundary: Boolean) {
        val old = shell("settings get secure show_ime_with_hard_keyboard")
        try {
            shell("settings put secure show_ime_with_hard_keyboard 1")
            val languages = listOf(GameLanguage.Russian, GameLanguage.Ukrainian, GameLanguage.English)
            for (lang in languages) for (mode in if (boundary) listOf(AppThemeMode.Notebook) else AppThemeMode.entries) {
              for (scale in if (boundary && lang == GameLanguage.English) listOf(1.5f, 2f)
                  else listOf(if (boundary) 1.5f else 1f)) {
                for (orientation in listOf(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)) {
                    ActivityScenario.launch(GamePrototypeActivity::class.java).use { scenario ->
                        scenario.onActivity { it.requestedOrientation = orientation }
                        android.os.SystemClock.sleep(800)
                        var game by mutableStateOf(false)
                        var waiting by mutableStateOf(false)
                        var draft by mutableStateOf("")
                        val prefix = "${if(boundary) "boundary" else "standard"}-${lang.code}-${mode.code}-$orientation-font$scale"
                        scenario.onActivity { activity -> activity.setContent {
                            val density = LocalDensity.current
                            CompositionLocalProvider(LocalGameLanguage provides lang,
                                LocalGamePresentation provides GamePresentationProfiles.production.require(lang),
                                LocalAppTheme provides mode, LocalDensity provides Density(density.density, scale)) {
                              CityGameTheme(mode) {
                                if (!game) MainMenuContent("Hard", true, false, true, true,
                                    {}, {}, { game = true }, {}, {}, languageDisplay = lang.code)
                                else GameContent(GameFixtures.state(if(boundary) "country-long" else "ready").copy(
                                    sessionId = prefix, draft = draft, requiredLetter = if(lang==GameLanguage.English) "o" else "а",
                                    canEdit = !waiting, canSubmit = !waiting, awaitingAiReply = waiting),
                                    { draft = it }, {}, {}, {}, {})
                              }
                            }
                        } }
                        node("menu-start").performScrollTo().assertIsDisplayed()
                        node("menu-about").performScrollTo().assertIsDisplayed()
                        capture("$prefix-menu")
                        node("menu-start").performScrollTo().performClick()
                        ui.waitForIdle(); capture("$prefix-closed")
                        node("city-input").performScrollTo().performClick()
                        fun ime(): Boolean { var value=false; scenario.onActivity {
                            value=ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime())==true
                        }; return value }
                        ui.waitUntil(5000) { ime() }
                        node("city-input").performTextReplacement("Test")
                        capture("$prefix-open")
                        ui.runOnIdle { waiting=true }
                        node("city-submit").assertIsNotEnabled()
                        node("city-input").assertIsFocused()
                        assertTrue("IME retained while waiting", ime())
                        capture("$prefix-waiting")
                        ui.runOnIdle { waiting=false }
                        node("city-input").performTextReplacement("Next")
                        ui.runOnIdle { assertEquals("Next",draft) }
                        shell("input keyevent BACK")
                        ui.waitUntil(5000) { !ime() }
                        capture("$prefix-return")
                    }
                }
              }
            }
        } finally {
            shell(if(old=="null") "settings delete secure show_ime_with_hard_keyboard" else "settings put secure show_ime_with_hard_keyboard $old")
        }
    }
}
