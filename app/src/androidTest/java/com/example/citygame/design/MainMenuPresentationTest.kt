package com.example.citygame.design

import android.content.Intent
import android.graphics.Paint
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.citygame.R
import com.example.citygame.ui.menu.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class MainMenuPresentationTest {
    @get:Rule val ui = createEmptyComposeRule()

    private fun withHost(fixture: String = "ready", difficulty: Int = 0, block: (ActivityScenario<MainMenuPrototypeActivity>) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(context, MainMenuPrototypeActivity::class.java)
            .putExtra("fixture", fixture).putExtra("difficulty", difficulty)
        ActivityScenario.launch<MainMenuPrototypeActivity>(intent).use { scenario ->
            ui.onNodeWithText("Города").assertExists()
            block(scenario)
        }
    }

    @Test fun referenceOrderAndEqualWidthsAndReachableReady() = withHost { _ ->
        val bounds = listOf("menu-start", "menu-difficulty", "menu-language", "menu-scores", "menu-about").map {
            ui.onNodeWithTag(it).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        }
        bounds.forEach { assertEquals(bounds.first().left, it.left, .5f); assertEquals(bounds.first().right, it.right, .5f) }
        bounds.zipWithNext().forEach { (a,b) -> assertTrue(a.bottom < b.top) }
        val viewport = ui.onNodeWithTag("menu-scroll").fetchSemanticsNode().boundsInRoot
        assertEquals(viewport.center.y, (bounds.first().top + bounds.last().bottom) / 2, 1f)
        val density = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
        assertEquals(14 * density, bounds.last().top - bounds[bounds.lastIndex - 1].bottom, 1f)
        ui.onNodeWithText("Старт").assertIsEnabled()
        ui.onNodeWithText("Рекорды").assertIsEnabled()
        ui.onNodeWithTag("menu-scroll").assert(SemanticsMatcher("No scrolling needed for baseline") {
            it.config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange].maxValue() == 0f
        })
    }

    @Test fun arrowsAreBoundedAndCallbacksAreLocal() = withHost { scenario ->
        ui.onNodeWithContentDescription("Предыдущая сложность").assertIsNotEnabled()
        repeat(3) { ui.onNodeWithContentDescription("Следующая сложность").performClick() }
        ui.onNodeWithText("Эксперт").assertExists()
        ui.onNodeWithContentDescription("Следующая сложность").assertIsNotEnabled()
        ui.onNodeWithContentDescription("Предыдущий язык").assertIsNotEnabled()
        ui.onNodeWithContentDescription("Следующий язык").assertIsNotEnabled()
        ui.onNodeWithText("Старт").performClick()
        scenario.onActivity { assertEquals("Start:3", it.lastEvent) }
        ui.onNodeWithText("Рекорды").performClick()
        scenario.onActivity { assertEquals("Scores", it.lastEvent) }
        ui.onNodeWithText("Об игре").performClick()
        scenario.onActivity { assertEquals("About", it.lastEvent) }
        scenario.recreate()
        ui.onNodeWithText("Эксперт").assertExists()
        ui.onNodeWithContentDescription("Закрыть приложение").performClick()
    }

    @Test fun minimumTouchTargetsAndHeading() = withHost { _ ->
        listOf("Предыдущая сложность", "Следующая сложность", "Предыдущий язык", "Следующий язык", "Закрыть приложение").forEach {
            ui.onNodeWithContentDescription(it).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        }
        ui.onNodeWithTag("menu-start").assertHeightIsAtLeast(48.dp)
        ui.onNodeWithTag("menu-scores").assertHeightIsAtLeast(48.dp)
        ui.onNodeWithTag("menu-about").assertHeightIsAtLeast(48.dp)
        ui.onNodeWithText("Города").assert(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Heading))
    }

    @Test fun savingAndErrorsDoNotReplaceControls() {
        listOf("saving", "write-error", "read-error", "loading", "starting", "start-error", "start-cancelled").forEach { fixture ->
            withHost(fixture) { _ ->
                ui.onNodeWithTag("menu-start").assertIsDisplayed()
                ui.onNodeWithTag("menu-difficulty").assertIsDisplayed()
                ui.onNodeWithTag("menu-language").assertIsDisplayed()
                ui.onNodeWithTag("menu-scores").assertIsDisplayed()
                if (fixture in listOf("loading", "read-error", "starting")) ui.onNodeWithText("Старт").assertIsNotEnabled()
                else ui.onNodeWithText("Старт").assertIsEnabled()
                ui.onNodeWithText("Сохранение настроек…").assertDoesNotExist()
            }
        }
    }

    @Test fun retryReturnsToReadyWithoutRealStorage() = withHost("read-error") { scenario ->
        ui.onNodeWithText("Повторить чтение настроек").performClick()
        ui.onNodeWithText("Легкая").assertExists()
        ui.onNodeWithText("Старт").assertIsEnabled()
        scenario.onActivity { assertEquals("Retry:ReadSettings", it.lastEvent) }
    }

    @Test fun largeFontPreservesReachability() = withHost { scenario ->
        listOf(1.3f, 2f).forEach { fontScale ->
            scenario.onActivity { activity ->
                activity.setContent {
                    val density = LocalDensity.current.density
                    CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                        MenuDesignTheme {
                            MainMenuContent("Эксперт", true, false, true, true, {}, {}, {}, {}, {}, {})
                        }
                    }
                }
            }
            ui.onNodeWithTag("menu-start").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            ui.onNodeWithTag("menu-scores").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            ui.onNodeWithTag("menu-about").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            ui.onNodeWithContentDescription("Следующий язык").performScrollTo().assertWidthIsAtLeast(48.dp)
            val a = ui.onNodeWithTag("menu-difficulty").fetchSemanticsNode().boundsInRoot
            val b = ui.onNodeWithTag("menu-language").fetchSemanticsNode().boundsInRoot
            assertTrue(a.bottom < b.top)
        }
    }

    @Test fun bundledFontHasCyrillicOffline() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val paint = Paint().apply { typeface = ResourcesCompat.getFont(context, R.font.russo_one_regular) }
        "ГородаСтартЛегкаяРусскийРекордыёЁ".toSet().forEach { assertTrue("Missing glyph $it", paint.hasGlyph(it.toString())) }
        assertTrue(context.resources.openRawResource(R.raw.russo_one_license).bufferedReader().readText().contains("SIL OPEN FONT LICENSE"))
    }
}
