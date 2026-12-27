package com.cosmicpickle.citychain.design

import android.content.Intent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test

class SessionRewardPresentationTest {
    @get:Rule val ui = createEmptyComposeRule()

    private fun launch(outcome: String, animate: Boolean, multipleLevels: Boolean = false, maximumLevel: Boolean = false) =
        ActivityScenario.launch<SessionRewardPrototypeActivity>(
        Intent(InstrumentationRegistry.getInstrumentation().targetContext, SessionRewardPrototypeActivity::class.java)
            .putExtra("language", "en").putExtra("outcome", outcome).putExtra("animate", animate)
            .putExtra("multipleLevels", multipleLevels).putExtra("maximumLevel", maximumLevel),
    )

    @Test fun victoryShowsRankExitAndAllRowsByScrolling(): Unit = launch("Victory", false).use {
        ui.onNodeWithTag("results-score").assertIsDisplayed()
        val level = ui.onNodeWithTag("results-level").fetchSemanticsNode().boundsInRoot
        val card = ui.onAllNodesWithTag("results-reward-card")[0].fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertEquals(level.left, card.left, 1f)
        org.junit.Assert.assertEquals(level.right, card.right, 1f)
        ui.onNodeWithTag("results-xp", useUnmergedTree = true).performScrollTo()
            .assertContentDescriptionEquals("Experience earned 1,620 XP")
        ui.onNodeWithText("Level 10").assertIsDisplayed()
        ui.onNodeWithTag("progress-xp").assertTextEquals("700 / 1,300 XP")
        ui.onNodeWithText("Victory").assertDoesNotExist()
        ui.onNodeWithText("Victory bonus", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Quick as lightning ×2", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("results-exit").assertIsDisplayed()
    }

    @Test fun neutralOutcomeGoesStraightToFinalWhenAnimationsAreDisabled(): Unit = launch("Completed", false).use {
        ui.onNodeWithText("Session complete").assertIsDisplayed()
        ui.onNodeWithTag("results-xp").assertContentDescriptionEquals("Experience earned 120 XP")
        ui.onNodeWithText("Victory bonus", useUnmergedTree = true).assertDoesNotExist()
        ui.onNodeWithTag("results-exit").assertIsDisplayed()
    }

    @Test fun tapRevealsAllCardsAndStartsTrackWithoutJumpingToFinalLevel() {
        ui.mainClock.autoAdvance = false
        launch("Victory", true).use { activity ->
            ui.mainClock.advanceTimeBy(150)
            ui.onNodeWithText("Victory bonus", useUnmergedTree = true).assertDoesNotExist()
            ui.onNodeWithTag("results-exit").assertIsDisplayed()
            ui.onNodeWithTag("progress-xp").assertTextEquals("380 / 1,300 XP")
            ui.onNodeWithTag("results-score").performTouchInput { click(Offset(3f, 3f)) }
            ui.mainClock.advanceTimeBy(100)
            ui.onNodeWithText("Victory bonus", useUnmergedTree = true).assertExists()
            ui.onNodeWithText("Level 9").assertIsDisplayed()
            activity.recreate()
            ui.mainClock.advanceTimeBy(100)
            ui.onNodeWithText("Level 10").assertIsDisplayed()
        }
    }

    @Test fun animatedVictoryReachesFinalRankAcrossTwoLevels(): Unit = launch("Victory", true, multipleLevels = true).use {
        ui.waitUntil(9_000) {
            ui.onAllNodesWithText("Level 11", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithText("Level 11").assertIsDisplayed()
        ui.onNodeWithTag("progress-xp").assertTextEquals("220 / 1,300 XP")
        ui.onNodeWithTag("results-xp").assertContentDescriptionEquals("Experience earned 1,620 XP")
        ui.onNodeWithText("Apprentice").assertIsDisplayed()
        ui.onNodeWithTag("results-exit").assertIsDisplayed()
    }

    @Test fun animationShowsTheFullThresholdBeforeResettingForTheNewLevel() {
        ui.mainClock.autoAdvance = false
        try {
            launch("Victory", true).use {
                ui.mainClock.advanceTimeBy(150)
                ui.onNodeWithTag("results-score").performTouchInput { click(Offset(3f, 3f)) }
                awaitXpFrame("1,300 / 1,300 XP")
                ui.onNodeWithText("Level 9").assertIsDisplayed()
                awaitXpFrame("0 / 1,300 XP")
                ui.onNodeWithText("Level 10").assertIsDisplayed()
            }
        } finally {
            ui.mainClock.autoAdvance = true
        }
    }

    @Test fun maximumLevelShowsTheMaximumLabelAfterAwardAnimation(): Unit =
        launch("Completed", true, maximumLevel = true).use {
            ui.waitUntil(9_000) {
                ui.onAllNodesWithText("Level 100").fetchSemanticsNodes().isNotEmpty()
            }
            ui.onNodeWithText("Level 100").assertIsDisplayed()
            ui.onNodeWithTag("progress-xp").assertTextEquals("Maximum")
        }

    private fun awaitXpFrame(text: String) {
        val counter = hasTestTag("progress-xp") and hasText(text)
        repeat(75) {
            if (ui.onAllNodes(counter).fetchSemanticsNodes().isNotEmpty()) return
            ui.mainClock.advanceTimeByFrame()
        }
        ui.onNode(counter).assertExists()
    }

    @Test fun exitClosesThePreviewDuringCardReveal() {
        ui.mainClock.autoAdvance = false
        launch("Victory", true).use { activity ->
            ui.mainClock.advanceTimeBy(150)
            ui.onNodeWithTag("results-exit").assertIsDisplayed().performClick()
            ui.mainClock.autoAdvance = true
            ui.waitUntil(10_000) { activity.state == androidx.lifecycle.Lifecycle.State.DESTROYED }
        }
    }
}
