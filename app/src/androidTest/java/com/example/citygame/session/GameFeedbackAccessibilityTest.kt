package com.example.citygame.session

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.citygame.domain.model.LetterRange
import com.example.citygame.ui.game.GameContent
import com.example.citygame.ui.game.GameContentState
import com.example.citygame.ui.game.PlayedCity
import org.junit.Rule
import org.junit.Test

/** Acceptance contract: feedback updates can be announced while the editor keeps focus. */
class GameFeedbackAccessibilityTest {
    @get:Rule val ui = createComposeRule()

    @Test fun feedbackUpdatesExposePoliteAnnouncements() {
        var state by mutableStateOf(GameContentState(
            "feedback-accessibility", listOf(PlayedCity("Москва", LetterRange(5, 6), "Россия")),
            0, requiredLetter = "а", message = "Сорри, нет такого города(",
        ))
        ui.setContent { GameContent(state, {}, {}, {}, {}, {}, {}) }
        val polite = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
        for ((message, hint, visibleText) in listOf(
            Triple("Сорри, нет такого города(", null, "Сорри, нет такого города("),
            Triple("Молодец!", null, "Молодец!"),
            Triple("", "Анапа", "Может это 'Анапа'?"),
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
