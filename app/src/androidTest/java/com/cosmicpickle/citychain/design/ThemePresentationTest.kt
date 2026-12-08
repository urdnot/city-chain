package com.cosmicpickle.citychain.design

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.ui.game.*
import com.cosmicpickle.citychain.ui.localization.*
import com.cosmicpickle.citychain.ui.theme.CityGameTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class ThemePresentationTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun threeLanguagesLargeFontAndHistoryScrollKeepGeometry() {
        for (language in listOf(GameLanguage.Russian, GameLanguage.English, GameLanguage.Ukrainian)) {
            ActivityScenario.launch(GamePrototypeActivity::class.java).use { scenario ->
                var frame: HistoryFrame? = null
                scenario.onActivity { activity -> activity.setContent {
                    var mode by remember { mutableStateOf(AppThemeMode.Light) }
                    val density = LocalDensity.current
                    CompositionLocalProvider(LocalGameLanguage provides language,
                        LocalGamePresentation provides GamePresentationProfiles.production.require(language),
                        LocalDensity provides Density(density.density, 1.5f)) {
                        CityGameTheme(mode, { mode = mode.next() }) {
                            GameContent(GameFixtures.state("history-scroll"), {}, {}, {}, {}, {},
                                onHistoryFrame = { frame = it })
                        }
                    }
                } }
                ui.waitForIdle()
                ui.onNodeWithTag("game-history").performTouchInput { swipeDown() }
                ui.waitForIdle()
                val before = frame
                val tags = listOf("game-history", "app-bar-title", "theme-toggle", "game-feedback")
                fun bounds() = tags.associateWith { ui.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot }
                val positions = bounds()
                val title = positions.getValue("app-bar-title")
                val toggle = positions.getValue("theme-toggle")
                assertTrue(title.right <= toggle.left)
                val action = ui.onNodeWithTag("theme-toggle").fetchSemanticsNode().config[SemanticsProperties.ContentDescription]
                assertTrue(action.single().length > 1)
                repeat(2) {
                    ui.onNodeWithTag("theme-toggle").performClick(); ui.waitForIdle()
                    assertEquals(positions, bounds())
                    assertEquals(before, frame)
                }
                val ins = InstrumentationRegistry.getInstrumentation()
                val dir = requireNotNull(ins.targetContext.getExternalFilesDir("theme-preview"))
                dir.mkdirs()
                val bitmap = ins.uiAutomation.takeScreenshot()
                File(dir, "game-${language.code}-font150-notebook.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            }
        }
    }
}
