package com.cosmicpickle.citychain.design

import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.ui.game.GameContent
import com.cosmicpickle.citychain.ui.game.GameContentState
import com.cosmicpickle.citychain.ui.game.CityInputCaption
import com.cosmicpickle.citychain.ui.localization.GameStrings
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.ui.localization.LocalGameLanguage
import com.cosmicpickle.citychain.ui.localization.LocalGamePresentation
import com.cosmicpickle.citychain.ui.localization.GamePresentationProfiles
import com.cosmicpickle.citychain.ui.menu.MenuDesignTheme
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.ui.theme.LocalAppTheme
import androidx.compose.ui.graphics.Color
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class CityInputCaptionTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun compactEnglishCaptionIsOneLineAndClearsEditor() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ActivityScenario.launch<GamePrototypeActivity>(Intent(context, GamePrototypeActivity::class.java)).use { scenario ->
            var singleLineHeight = 0f
            scenario.onActivity { activity ->
                activity.setContent {
                    val density = LocalDensity.current
                    CompositionLocalProvider(
                        LocalDensity provides Density(density.density, 1.5f),
                        LocalGameLanguage provides GameLanguage.English,
                        LocalGamePresentation provides GamePresentationProfiles.english,
                    ) {
                        MenuDesignTheme {
                            singleLineHeight = with(LocalDensity.current) { MaterialTheme.typography.labelMedium.lineHeight.toPx() }
                            Box(Modifier.width(360.dp)) {
                                GameContent(GameContentState("caption", emptyList(), 0, draft = "Wamba", requiredLetter = "o"),
                                    {}, {}, {}, {}, {}, imeOverride = false)
                            }
                        }
                    }
                }
            }
            ui.waitForIdle()
            val label = ui.onNodeWithTag("city-input-label", true).fetchSemanticsNode().boundsInRoot
            assertTrue("Caption must occupy one line: ${label.height} > $singleLineHeight", label.height <= singleLineHeight + 1)
            val input = ui.onNodeWithTag("city-input", true).fetchSemanticsNode().boundsInRoot
            assertTrue("Caption stays centred on top outline", kotlin.math.abs(label.center.y - input.top) <= 2)
            val left = label.left - input.left
            val right = input.right - label.right
            assertTrue("right=$right left=$left", right >= left)
            ui.onNodeWithContentDescription("City starting with 'o'").assertExists()
            ui.onNodeWithContentDescription("Clear city").assertExists()
            ui.onNodeWithTag("city-input", true).assertTextContains("Wamba")
        }
    }

    @Test fun allLanguagesAndFontScalesFitPreserveSuffixAndRestoreFullText() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        data class Case(val language: GameLanguage, val scale: Float, val narrow: Boolean)
        val selected = mutableStateOf(Case(GameLanguage.English, 1f, true))
        var layout: TextLayoutResult? = null
        var expected = ""
        var suffix = ""
        ActivityScenario.launch<GamePrototypeActivity>(Intent(context, GamePrototypeActivity::class.java)).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                val case = selected.value
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalAppTheme provides AppThemeMode.Notebook,
                    LocalDensity provides Density(density.density, case.scale),
                    LocalGamePresentation provides GamePresentationProfiles.production.require(case.language),
                    LocalGameLanguage provides case.language,
                ) {
                    MenuDesignTheme {
                        val strings = GameStrings(context, case.language)
                        val letter = if (case.language == GameLanguage.Ukrainian) "і" else "o"
                        val full = strings.text(R.string.city_on_letter, letter)
                        val quoted = strings.text(R.string.city_caption_letter, letter)
                        expected = full; suffix = quoted
                        val measurer = rememberTextMeasurer()
                        val style = MaterialTheme.typography.labelMedium
                        val fullWidth = measurer.measure(full, style, softWrap = false).size.width
                        val minimum = measurer.measure("... $quoted", style, softWrap = false).size.width
                        val textBudget = if (case.narrow) (fullWidth + minimum) / 2 else fullWidth + 8
                        val width = with(LocalDensity.current) { textBudget.toDp() + 32.dp }
                        Box(Modifier.fillMaxSize()) {
                            Box(Modifier.width(width).testTag("caption-frame")) {
                                CityInputCaption(full, quoted, letter, onTextLayout = { layout = it })
                            }
                        }
                    }
                }
            } }
            for (language in GamePresentationProfiles.production.languages) for (scale in listOf(1f, 1.5f, 2f)) {
                for (narrow in listOf(true, false)) {
                    ui.runOnIdle { selected.value = Case(language, scale, narrow) }
                    ui.waitForIdle()
                    val result = requireNotNull(layout)
                    val text = result.layoutInput.text.text
                    val span = result.layoutInput.text.spanStyles.single()
                    assertEquals(Color(0xFFAD4700), span.item.color)
                    assertEquals(text.length - 2, span.start)
                    assertEquals(text.length - 1, span.end)
                    assertEquals("$language/$scale", 1, result.lineCount)
                    assertFalse(result.hasVisualOverflow)
                    if (narrow) {
                        assertNotEquals(expected, text)
                        assertTrue("$language/$scale: $text", text.endsWith("... $suffix"))
                    } else assertEquals(expected, text)
                    val frame = ui.onNodeWithTag("caption-frame", true).fetchSemanticsNode().boundsInRoot
                    val label = ui.onNodeWithTag("city-input-label", true).fetchSemanticsNode().boundsInRoot
                    assertTrue("$language/$scale right clearance", frame.right - label.right >= label.left - frame.left)
                    assertTrue(ui.onNodeWithTag("city-input-label", true).fetchSemanticsNode().config
                        .getOrElse(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription) { emptyList() }.isEmpty())
                }
            }
        }
    }
}
