package com.example.citygame.session

import android.util.Log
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
import com.example.citygame.domain.model.GameLanguage
import com.example.citygame.ui.localization.LocalGameLanguage
import com.example.citygame.domain.model.LetterRange
import com.example.citygame.ui.game.GameContent
import com.example.citygame.ui.game.GameContentState
import com.example.citygame.ui.game.PlayedCity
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
            GameLanguage.Russian to "Может, ты имел в виду «$city»?",
            GameLanguage.English to "Did you mean “$city”?",
            GameLanguage.Ukrainian to "Може, ти мав на увазі «$city»?",
        ).forEachIndexed { index, (lang, expected) ->
            ui.runOnIdle { language = lang }
            val target = node("game-hint").performScrollTo().assertIsDisplayed()
            target.assertTextEquals(expected).assert(polite or hasAnyAncestor(polite)).assertHasClickAction()
            assertFalse(layout("game-hint").hasVisualOverflow)
            target.performClick()
            ui.runOnIdle { assertEquals(index + 1, taps) }
        }
    }

    @Test fun largeFontAllowsFeedbackToGrowBeyondTwoLines() {
        var message by mutableStateOf("Да")
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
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
            Triple("", "Анапа", "Может, ты имел в виду «Анапа»?"),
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
