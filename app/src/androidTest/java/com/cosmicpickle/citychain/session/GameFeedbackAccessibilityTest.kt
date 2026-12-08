package com.cosmicpickle.citychain.session

import android.util.Log
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import com.cosmicpickle.citychain.domain.scoring.ScoreBooster
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.junit.Assert.*

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.ui.localization.LocalGameLanguage
import com.cosmicpickle.citychain.domain.model.LetterRange
import com.cosmicpickle.citychain.ui.game.GameContent
import com.cosmicpickle.citychain.ui.game.GameContentState
import com.cosmicpickle.citychain.ui.game.PlayedCity
import org.junit.Rule
import org.junit.Test

/** Acceptance contract: feedback updates can be announced while the editor keeps focus. */
class GameFeedbackAccessibilityTest {
    @get:Rule val ui = createComposeRule()

    private fun node(tag: String) = ui.onNodeWithTag(tag, useUnmergedTree = true)

    private fun layout(tag: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        node(tag).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }

    private fun visibleSections() = listOf("game-history", "game-score", "game-feedback", "game-input-row")
        .filter { node(it).isDisplayed() }
        .associateWith { node(it).fetchSemanticsNode().boundsInRoot }

    @Test fun feedbackWrapKeepsSectionsStillWithAndWithoutKeyboard() {
        var state by mutableStateOf(GameContentState("wrap", listOf(PlayedCity("Москва", LetterRange(5, 6))), 0))
        var applied = false
        lateinit var view: android.view.View
        ui.setContent {
            view = LocalView.current
            GameContent(state, {}, {}, { applied = true }, {}, {})
        }
        for (open in listOf(false, true)) {
            ui.runOnIdle { state = state.copy(message = "", hint = null) }
            if (open) node("city-input").performClick()
            ui.waitUntil(10000) {
                ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == open
            }
            ui.waitForIdle()
            val before = visibleSections()
            assertTrue(before.containsKey("game-feedback"))
            fun compare(label: String) {
                val after = visibleSections()
                assertEquals(before.keys, after.keys)
                for ((tag, bounds) in before) {
                    assertEquals("$tag top ($label)", bounds.top, after.getValue(tag).top, 1f)
                    assertEquals("$tag bottom ($label)", bounds.bottom, after.getValue(tag).bottom, 1f)
                }
                Log.i("FeedbackGeometry", "ime=$open $label $after")
            }
            for (hint in listOf(false, true)) {
                val tag = if (hint) "game-hint" else "game-message"
                var words = 1
                do {
                    val text = List(words++) { "Анапа" }.joinToString(" ")
                    ui.runOnIdle { state = state.copy(message = text, hint = text.takeIf { hint }) }
                    val lines = layout(tag).lineCount
                    // The localized correction can wrap even with a short city name.
                    if (!hint && words == 2) assertEquals(1, lines)
                    assertTrue("Expected a natural two-line wrap", lines <= 2 && words <= 60)
                    if (lines == 2) {
                        compare("$tag two lines")
                        break
                    }
                    compare("$tag one line")
                } while (true)
            }
            ui.runOnIdle { state = state.copy(message = "Да", hint = null) }
            assertEquals(1, layout("game-message").lineCount)
            compare("short again")
            if (open) {
                ui.runOnIdle { state = state.copy(hint = "Анапа") }
                val target = node("game-hint")
                target.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
                target.performTouchInput { click(Offset(center.x, 1f)) }
                ui.runOnIdle { assertTrue(applied) }
                node("city-input").assertIsFocused()
            }
        }
    }

    @Test fun longCorrectionIsReadableAndActionableInEachLanguage() {
        val city = "Сан-Фернандо-дель-Валье-де-Катамарка"
        var language by mutableStateOf(GameLanguage.Russian)
        var taps = 0
        ui.setContent {
            CompositionLocalProvider(LocalGameLanguage provides language) {
                GameContent(GameContentState("long", emptyList(), 0, hint = city), {}, {}, { taps++ }, {}, {})
            }
        }
        val polite = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
        listOf(
            GameLanguage.Russian to "Может, «$city»?",
            GameLanguage.English to "Maybe “$city”?",
            GameLanguage.Ukrainian to "Може, «$city»?",
        ).forEachIndexed { index, (lang, expected) ->
            ui.runOnIdle { language = lang }
            val label = mapOf(
                GameLanguage.Russian to "Длина цепочки, 0",
                GameLanguage.English to "Chain length, 0",
                GameLanguage.Ukrainian to "Довжина ланцюжка, 0",
            ).getValue(lang)
            node("chain-length").assertContentDescriptionEquals(label).assertHasNoClickAction()
            val target = node("game-hint").performScrollTo().assertIsDisplayed()
            target.assertTextEquals(expected).assert(polite or hasAnyAncestor(polite)).assertHasClickAction()
            assertFalse(layout("game-hint").hasVisualOverflow)
            target.performClick()
            ui.runOnIdle { assertEquals(index + 1, taps) }
        }
    }

    @Test fun narrowPortraitReservesAnActionableHintEvenAtDoubleFontScale() {
        var width by mutableStateOf(320.dp)
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                GameContent(GameContentState("narrow", emptyList(), 0, hint = "Москва"),
                    {}, {}, {}, {}, {}, modifier = Modifier.width(width), booster = ScoreBooster())
            }
        }
        node("game-hint").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            .assertHasClickAction().assertTextEquals("Может, «Москва»?")
        assertFalse(layout("game-hint").hasVisualOverflow)
        val hint = node("game-hint").fetchSemanticsNode().boundsInRoot
        val body = node("game-body").fetchSemanticsNode().boundsInRoot
        assertEquals(body.center.x, hint.center.x, 1f)
        assertTrue(hint.right < node("score-booster").fetchSemanticsNode().boundsInRoot.left)
        // Remeasure without replacing the live region or publishing intermediate text.
        val id = node("game-hint").fetchSemanticsNode().id
        ui.runOnIdle { width = 350.dp }
        node("game-hint").assertTextEquals("Может, «Москва»?")
        assertEquals(id, node("game-hint").fetchSemanticsNode().id)
    }

    @Test fun portraitLargeFontFitsOnlyTheLongMessage() {
        var message by mutableStateOf("Да")
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                GameContent(GameContentState("fit", emptyList(), 0, message = message), {}, {}, {}, {}, {})
            }
        }
        val initial = node("game-feedback").fetchSemanticsNode().size
        val normal = layout("game-message").layoutInput.style.fontSize
        for (value in listOf("Да\nДа\nДа", "Ш".repeat(80), "Да")) {
            ui.runOnIdle { message = value }
            val result = layout("game-message")
            assertEquals(initial, node("game-feedback").fetchSemanticsNode().size)
            assertFalse(result.hasVisualOverflow)
            assertTrue(result.lineCount <= 3)
            assertEquals(value.length, result.getLineEnd(result.lineCount - 1))
            if (value.length == 80) assertTrue(result.layoutInput.style.fontSize.value < normal.value)
            else assertEquals(normal, result.layoutInput.style.fontSize)
        }
    }

    @Test fun landscapeLargeFontAllowsFeedbackToGrowBeyondTwoLines() {
        var message by mutableStateOf("Да")
        ui.setContent {
            val landscape = android.content.res.Configuration(androidx.compose.ui.platform.LocalConfiguration.current)
                .apply { orientation = android.content.res.Configuration.ORIENTATION_LANDSCAPE }
            CompositionLocalProvider(
                androidx.compose.ui.platform.LocalConfiguration provides landscape,
                LocalDensity provides Density(LocalDensity.current.density, 2f),
            ) {
                GameContent(GameContentState("large-font", emptyList(), 0, message = message), {}, {}, {}, {}, {})
            }
        }
        val initial = node("game-feedback").fetchSemanticsNode().size.height
        ui.runOnIdle { message = "Первый город\nВторой город\nТретий город" }
        val result = layout("game-message")
        assertTrue(result.lineCount >= 3)
        assertFalse(result.hasVisualOverflow)
        assertEquals(message.length, result.getLineEnd(result.lineCount - 1))
        assertTrue(node("game-feedback").fetchSemanticsNode().size.height > initial)
        assertTrue(node("game-feedback").fetchSemanticsNode().size.height >= result.size.height)
    }

    @Test fun feedbackUpdatesExposePoliteAnnouncements() {
        var state by mutableStateOf(GameContentState(
            "feedback-accessibility", listOf(PlayedCity("Москва", LetterRange(5, 6), "Россия")),
            0, requiredLetter = "а", message = "Не удалось найти такой город",
        ))
        ui.setContent { GameContent(state, {}, {}, {}, {}, {}) }
        val polite = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
        for ((message, hint, visibleText) in listOf(
            Triple("Не удалось найти такой город", null, "Не удалось найти такой город"),
            Triple("Молодец!", null, "Молодец!"),
            Triple("", "Анапа", "Может, «Анапа»?"),
        )) {
            ui.runOnIdle { state = state.copy(message = message, hint = hint) }
            ui.onNodeWithText(visibleText, useUnmergedTree = true)
                .assert(polite or hasAnyAncestor(polite))
        }
        ui.runOnIdle { state = state.copy(message = "", hint = null, statusMessage = "Игра завершена") }
        ui.onNodeWithText("Игра завершена", useUnmergedTree = true)
            .assert(polite or hasAnyAncestor(polite))
    }
}
