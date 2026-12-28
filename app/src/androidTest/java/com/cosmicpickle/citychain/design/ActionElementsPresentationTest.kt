package com.cosmicpickle.citychain.design

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.ParcelFileDescriptor
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.cosmicpickle.citychain.domain.model.ActionStock
import com.cosmicpickle.citychain.domain.model.GameAction
import com.cosmicpickle.citychain.ui.game.ActionPanel
import com.cosmicpickle.citychain.ui.game.ActionPanelGeometry
import com.cosmicpickle.citychain.ui.theme.CityGameTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ActionElementsPresentationTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun earnedOpeningActionsDoNotPulseUntilTheCountIncreases() {
        val intent = Intent(instrumentation.targetContext, SessionRewardPrototypeActivity::class.java)
        ActivityScenario.launch<SessionRewardPrototypeActivity>(intent).use { scenario ->
            val stock = mutableStateOf(ActionStock(textHint = 1))
            ui.mainClock.autoAdvance = false
            try {
                scenario.onActivity { host ->
                    host.setContent {
                        CityGameTheme {
                            val geometry = with(LocalDensity.current) {
                                ActionPanelGeometry(160.dp.roundToPx(), 96.dp.roundToPx(), true)
                            }
                            ActionPanel("session", stock.value, GameAction.entries.toSet(), geometry,
                                GameAction.entries.associateWith { 0f }, {}, fixedGrid = true)
                        }
                    }
                }
                fun iconWidth() = ui.onNodeWithTag("game-action-icon-TextHint", useUnmergedTree = true)
                    .fetchSemanticsNode().boundsInRoot.width
                ui.mainClock.advanceTimeByFrame()
                val original = iconWidth()
                assertTrue(original > 0f)
                ui.mainClock.advanceTimeBy(96)
                assertEquals(original, iconWidth(), 1f)
                stock.value = ActionStock(textHint = 2)
                ui.mainClock.advanceTimeBy(112)
                assertTrue(iconWidth() > 1.2f * original)
                ui.mainClock.advanceTimeBy(350)
                assertEquals(original, iconWidth(), 1f)
            } finally { ui.mainClock.autoAdvance = true }
        }
    }

    @Test fun panelKeepsItsGeometryWhenStockIncreases() = preview("action-elements") {
        val textHint = ui.onNodeWithTag("game-action-TextHint")
        val input = ui.onNodeWithTag("city-submit")
        ui.onNodeWithTag("chain-length").assertDoesNotExist()
        textHint.assertIsNotEnabled().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Доступно 0"))
        val bounds = textHint.fetchSemanticsNode().boundsInRoot
        input.performClick()
        textHint.assertIsEnabled().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Доступно 1"))
        assertEquals(bounds, textHint.fetchSemanticsNode().boundsInRoot)
    }

    @Test fun letterPopupCancelsAndKeepsItsChoices() = preview("action-elements") {
        val change = ui.onNodeWithTag("game-action-ChangeLetter")
        fun open() {
            if (!change.isDisplayed()) change.performScrollTo()
            change.performClick()
            ui.onNodeWithTag("action-letter-dialog").assertIsDisplayed()
        }
        open()
        ui.onNodeWithText("Выбери букву").assertDoesNotExist()
        repeat(3) { index ->
            val bounds = ui.onNodeWithTag("action-letter-$index").fetchSemanticsNode().boundsInRoot
            assertEquals(bounds.width, bounds.height, 1f)
        }
        val letters = List(3) { ui.onNodeWithTag("action-letter-$it").fetchSemanticsNode().config[SemanticsProperties.Text] }
        Espresso.pressBack()
        ui.onNodeWithTag("action-letter-dialog").assertDoesNotExist()
        open()
        assertEquals(letters, List(3) { ui.onNodeWithTag("action-letter-$it").fetchSemanticsNode().config[SemanticsProperties.Text] })
        ui.onNodeWithTag("action-letter-0").performClick()
        ui.onNodeWithTag("action-letter-dialog").assertDoesNotExist()
        ui.waitUntil(5000) { ui.onAllNodesWithTag("move-action-1", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("move-action-1", useUnmergedTree = true).assertContentDescriptionContains("заменена", substring = true)
    }

    @Test fun jokerShowsWildcardAndDisablesSkipAndLetterChange() = preview("action-elements-joker") {
        ui.onNodeWithTag("city-input").assertContentDescriptionContains("Город на любую букву")
        ui.onNodeWithTag("game-action-Skip").assertIsNotEnabled()
        ui.onNodeWithTag("game-action-ChangeLetter").assertIsNotEnabled()
        ui.onNodeWithTag("move-action-1", useUnmergedTree = true).assertContentDescriptionContains("Джокер", substring = true)
    }

    @Test fun letterPopupCanStayAboveRealKeyboardOnWide() = preview("action-elements") {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("wideActions") == "true")
        val editor = ui.onNodeWithTag("city-input")
        val change = ui.onNodeWithTag("game-action-ChangeLetter")
        editor.performClick()
        ui.waitUntil(10_000) { imeShown() }
        if (!change.isDisplayed()) change.performScrollTo()
        val caption = ui.onNodeWithTag("city-input-label", useUnmergedTree = true)
            .fetchSemanticsNode().layoutInfo.coordinates
        val captionTop = caption.localToScreen(Offset.Zero).y
        val viewportWidth = ui.onNodeWithTag("game-viewport").fetchSemanticsNode().size.width
        change.performClick()
        val dialog = ui.onNodeWithTag("action-letter-dialog").assertIsDisplayed().fetchSemanticsNode()
        val dialogCoordinates = dialog.layoutInfo.coordinates
        val dialogBottom = dialogCoordinates.localToScreen(Offset(0f, dialog.size.height.toFloat())).y
        assertEquals(viewportWidth * (2f / 3f), dialog.size.width.toFloat(), 3f)
        val marginPx = 8f * instrumentation.targetContext.resources.displayMetrics.density
        assertEquals(captionTop - marginPx, dialogBottom, 3f)
        org.junit.Assert.assertTrue(imeShown())
        Espresso.pressBack()
        ui.onNodeWithTag("action-letter-dialog").assertDoesNotExist()
        org.junit.Assert.assertTrue(imeShown())
    }

    @Test fun compactLetterPopupRestoresKeyboardWhenSpaceIsInsufficient() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("compactActions") == "true")
        val intent = Intent(instrumentation.targetContext, GamePrototypeActivity::class.java)
            .putExtra("fixture", "action-elements").putExtra("scoreBar", true)
            .putExtra("previewOrientation", ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)
        ActivityScenario.launch<GamePrototypeActivity>(intent).use { scenario ->
            ui.onNodeWithTag("landscape-game-body").assertExists()
            ui.onNodeWithTag("city-input").performClick().performTextInput("Аба")
            ui.waitUntil(10_000) { imeShown() }
            scenario.onActivity { it.snapshot = it.snapshot.copy(letterOptions = listOf('к', 'с', 'в')) }
            ui.waitUntil(10_000) { !imeShown() }
            ui.onNodeWithTag("action-letter-dialog").assertIsDisplayed()
            ui.onNodeWithTag("action-letter-0").performClick()
            ui.waitUntil(10_000) { imeShown() }
            ui.onNodeWithTag("action-letter-dialog").assertDoesNotExist()
            ui.onNodeWithTag("city-input").assert(hasText("Аба"))
        }
    }

    private fun imeShown(): Boolean = ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand("dumpsys input_method")
    ).bufferedReader().use { "mInputShown=true" in it.readText() }

    private fun preview(fixture: String, test: () -> Unit) {
        val intent = Intent(instrumentation.targetContext, GamePrototypeActivity::class.java)
            .putExtra("fixture", fixture).putExtra("scoreBar", true)
            .putExtra("previewOrientation", ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
        ActivityScenario.launch<GamePrototypeActivity>(intent).use {
            ui.onNodeWithTag("city-input").assertExists()
            test()
        }
    }
}
