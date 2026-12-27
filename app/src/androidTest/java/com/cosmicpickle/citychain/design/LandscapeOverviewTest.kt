package com.cosmicpickle.citychain.design

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.domain.model.GameAction
import com.cosmicpickle.citychain.domain.model.LetterRange
import com.cosmicpickle.citychain.domain.model.PlayedAction
import com.cosmicpickle.citychain.ui.game.PlayedCity
import com.cosmicpickle.citychain.ui.game.PlayedHistoryAction
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class LandscapeOverviewTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val profile get() = InstrumentationRegistry.getArguments().getString("landscapeProfile")
    private fun node(tag: String) = ui.onNodeWithTag(tag, useUnmergedTree = true)

    private fun host(fixture: String, language: String = "ru", orientation: Int = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
        shields: Int = 3,
        run: (ActivityScenario<GamePrototypeActivity>) -> Unit) {
        ActivityScenario.launch<GamePrototypeActivity>(Intent(instrumentation.targetContext, GamePrototypeActivity::class.java)
            .putExtra("fixture", fixture).putExtra("language", language).putExtra("theme", "notebook")
            .putExtra("previewOrientation", orientation).putExtra("shields", shields)).use { scenario ->
            val expected = if (orientation == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)
                Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
            ui.waitUntil(10000) {
                var actual = Configuration.ORIENTATION_UNDEFINED
                scenario.onActivity { actual = it.resources.configuration.orientation }
                actual == expected
            }
            ui.waitForIdle()
            run(scenario)
        }
    }

    private fun ime(scenario: ActivityScenario<GamePrototypeActivity>): Boolean {
        var visible = false
        scenario.onActivity { activity ->
            visible = ViewCompat.getRootWindowInsets(activity.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == true
        }
        return visible
    }

    private fun capture(name: String, directoryName: String = "landscape-overview") {
        if (profile == null) return
        ui.waitForIdle()
        SystemClock.sleep(500)
        val directory = File(instrumentation.targetContext.getExternalFilesDir(null), directoryName).apply { mkdirs() }
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("screencap -p")).use { png ->
            File(directory, "$profile-$name.png").outputStream().use { assertTrue(png.copyTo(it) > 0) }
        }
    }

    @Test fun correctedToolbarShowsLastActionAndAppliesAnImeSuggestion() {
        val largeText = InstrumentationRegistry.getArguments().getString("correctionLargeText") == "true"
        fun screenshot(name: String) = capture(if (largeText) "font2-$name" else name, "landscape-correction")
        host("landscape-correction-long") { scenario ->
            if (largeText) scenario.onActivity { assertEquals(2f, it.resources.configuration.fontScale, .01f) }
            node("app-bar-title").assertIsDisplayed()
            screenshot("closed")
            lateinit var cities: List<PlayedCity>
            val change = PlayedHistoryAction(PlayedAction(GameAction.ChangeLetter, 1, 'и', 'к'))
            val secondChange = PlayedHistoryAction(PlayedAction(GameAction.ChangeLetter, 2, 'к', 'м'))
            val joker = PlayedHistoryAction(PlayedAction(GameAction.Joker, 3, 'м'))
            scenario.onActivity { activity ->
                cities = activity.snapshot.history.filterIsInstance<PlayedCity>()
                activity.snapshot = activity.snapshot.copy(history = cities + listOf(change, secondChange),
                    requiredLetter = "м", message = "Город принят")
            }
            val editor = node("city-input")
            editor.performScrollTo().performClick()
            ui.waitUntil(10000) { ime(scenario) }
            ui.waitUntil(10000) { node("landscape-summary").isDisplayed() }
            node("landscape-summary-city").assertDoesNotExist()
            node("landscape-summary-action").assertContentDescriptionEquals("Буква К заменена на М")
            node("game-message").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion))
            val inputLabel = editor.fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
            assertTrue(inputLabel.contains("м"))
            val input = editor.fetchSemanticsNode()
            if (!largeText) assertEquals(input.size.height.toFloat(), input.boundsInRoot.height, 1f)
            screenshot("change-letter")
            if (!largeText) {
                node("game-action-Skip").performScrollTo().assertIsDisplayed()
                node("game-action-Joker").performScrollTo().assertIsDisplayed()
                assertTrue(ime(scenario))
                node("landscape-summary-action").assertContentDescriptionEquals("Буква К заменена на М")
                editor.performScrollTo().assertIsFocused()
            }
            scenario.onActivity { activity ->
                activity.snapshot = activity.snapshot.copy(history = cities + listOf(change, secondChange, joker),
                    requiredLetter = "*", message = "")
            }
            val blank = node("game-message").fetchSemanticsNode().boundsInRoot
            node("landscape-summary-action").assertContentDescriptionEquals("Джокер заменил М на любую букву")
            screenshot("joker")
            val short = "Мурманск"
            val long = "Петропавловск-Камчатский ".repeat(20).trim()
            for ((name, hint) in listOf("short" to short, "long" to long)) {
                var previousEvents = 0
                scenario.onActivity { activity ->
                    previousEvents = activity.eventCount
                    activity.snapshot = activity.snapshot.copy(hint = hint)
                }
                val target = node("game-hint").assertHasClickAction().assertHeightIsEqualTo(30.dp)
                    .assertWidthIsAtLeast(48.dp)
                target.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
                val message = target.fetchSemanticsNode().boundsInRoot
                assertEquals(blank, message)
                val action = node("landscape-summary-action").fetchSemanticsNode().boundsInRoot
                val score = node("game-score").fetchSemanticsNode().boundsInRoot
                assertEquals(score.center.y - action.center.y, message.center.y - score.center.y, 1f)
                ui.onAllNodesWithText("Может, «$hint»?", useUnmergedTree = true).assertCountEquals(1)
                screenshot("hint-$name")
                val toolbar = node("landscape-summary")
                val top = toolbar.fetchSemanticsNode().boundsInRoot.top
                toolbar.performTouchInput { click(androidx.compose.ui.geometry.Offset(center.x, score.center.y - top)) }
                scenario.onActivity { assertEquals(previousEvents, it.eventCount) }
                target.performClick()
                editor.assertTextContains(hint).assertIsFocused()
                assertEquals(TextRange(hint.length), editor.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
                assertTrue(ime(scenario))
                scenario.onActivity {
                    assertEquals("Hint", it.lastEvent)
                    assertEquals(previousEvents + 1, it.eventCount)
                    assertEquals(cities + listOf(change, secondChange, joker), it.snapshot.history)
                }
            }
            scenario.onActivity { activity ->
                val city = PlayedCity("Мурманск", LetterRange(7, 8))
                activity.snapshot = activity.snapshot.copy(history = activity.snapshot.history + city, requiredLetter = "к",
                    message = "Город принят")
            }
            node("landscape-summary-action").assertDoesNotExist()
            if (node("landscape-summary").isDisplayed()) node("landscape-summary-city").assertTextEquals("Мурманск")
            Espresso.pressBack()
            ui.waitUntil(10000) { !ime(scenario) }
            node("app-bar-title").assertIsDisplayed()
            node("game-message").assertTextEquals("Город принят")
        }
    }

    @Test fun survivalToolbarKeepsCorrectionAndInputAvailableWithIme() {
        host("survival") { scenario ->
            node("app-bar-title").assertIsDisplayed()
            node("city-input").performScrollTo().performClick()
            ui.waitUntil(10000) { ime(scenario) }
            ui.waitUntil(10000) { node("landscape-summary").isDisplayed() }
            node("city-input").assertIsDisplayed()
            node("city-submit").assertIsDisplayed()
            val score = node("game-score").fetchSemanticsNode().boundsInRoot
            val ring = node("score-booster").fetchSemanticsNode().boundsInRoot
            val city = node("landscape-summary-entry").fetchSemanticsNode().boundsInRoot
            val message = node("game-message").fetchSemanticsNode().boundsInRoot
            assertEquals(score.center.y, ring.center.y, 1f)
            assertEquals(city.center.x, message.center.x, 1f)
            ui.onAllNodesWithTag("score-booster").assertCountEquals(1)
            val correction = "Петропавловск-Камчатский ".repeat(4).trim()
            scenario.onActivity { it.snapshot = it.snapshot.copy(hint = correction) }
            val hint = node("game-hint").assertHasClickAction().assertHeightIsEqualTo(24.dp)
            assertEquals(message, hint.fetchSemanticsNode().boundsInRoot)
            ui.onAllNodesWithText("Может, «$correction»?", useUnmergedTree = true).assertCountEquals(1)
            node("game-feedback").performScrollTo().assertIsDisplayed()
            assertTrue(ime(scenario))
            hint.performClick()
            node("city-input").assertTextContains(correction).assertIsFocused().assertIsDisplayed()
            assertTrue(ime(scenario))
            Espresso.pressBack()
            ui.waitUntil(10000) { !ime(scenario) }
            node("landscape-summary").assertDoesNotExist()
            node("app-bar-title").assertIsDisplayed()
            ui.onAllNodesWithTag("score-booster").assertCountEquals(1)
        }
    }

    @Test fun battleToolbarKeepsHealthShieldsAndInputAvailableWithIme() {
        fun currentScore() = ui.onNode(
            hasText("Очки 4\u00a0370") and hasAnyAncestor(hasTestTag("battle-score")),
            useUnmergedTree = true,
        )
        host("battle", shields = 4) { scenario ->
            node("battle-attack").assertIsDisplayed()
            currentScore().assertIsDisplayed()
            capture("battle-landscape-4-shields", "battle-thresholds")
            node("city-input").performScrollTo().performClick()
            ui.waitUntil(10000) { ime(scenario) }
            ui.waitUntil(10000) { node("landscape-summary").isDisplayed() }
            node("city-input").assertIsDisplayed()
            node("city-submit").assertIsDisplayed()
            val health = node("game-score").fetchSemanticsNode().boundsInRoot
            val slot = health.width * 1000f / 5000f
            val roomySlot = slot >= with(ui.density) { 40.dp.toPx() }
            val badges = (0..3).map { index ->
                val badge = node("battle-shield-$index").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                assertTrue(badge.width <= slot + 1f)
                if (roomySlot) assertTrue(badge.width < slot * .75f)
                badge
            }
            for ((index, badge) in badges.withIndex()) {
                assertEquals(health.right - slot * (4 - index), badge.left, 2f)
            }
            currentScore().assertIsDisplayed()
            capture("battle-landscape-ime-4-shields", "battle-thresholds")
            val shield = node("battle-shield-0").fetchSemanticsNode().boundsInRoot
            assertEquals(health.top, shield.top, 1f)
            assertTrue(shield.bottom > health.bottom)
            val ring = node("score-booster").fetchSemanticsNode().boundsInRoot
            val lives = node("survival-lives").fetchSemanticsNode().boundsInRoot
            val message = node("game-message").fetchSemanticsNode().boundsInRoot
            val city = node("landscape-summary-entry").fetchSemanticsNode().boundsInRoot
            assertEquals(health.center.y, ring.center.y, 1f)
            assertTrue(ring.left > health.right)
            assertEquals(health.left, lives.left, 1f)
            assertTrue(lives.top > health.bottom)
            assertTrue(shield.bottom <= lives.top + 1f)
            assertEquals(lives.center.y, message.center.y, 1f)
            assertEquals(health.right, message.right, 1f)
            assertTrue(message.left > lives.right)
            val shortText = ui.onNode(hasText("Молодец!") and hasAnyAncestor(hasTestTag("game-message")),
                useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertEquals(city.center.x, shortText.center.x, 2f)
            ui.onAllNodesWithTag("game-score").assertCountEquals(1)
            ui.onAllNodesWithTag("score-booster").assertCountEquals(1)
            val correction = "Петропавловск-Камчатский"
            scenario.onActivity { it.snapshot = it.snapshot.copy(hint = correction) }
            val textLayouts = mutableListOf<TextLayoutResult>()
            ui.onNode(hasText(correction, substring = true), useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(textLayouts) }
            assertFalse(textLayouts.single().hasVisualOverflow)
            assertFalse(textLayouts.single().isLineEllipsized(0))
            capture("battle-landscape-ime-message", "battle-thresholds")
            node("game-hint").assertHasClickAction().performClick()
            node("city-input").assertTextContains(correction).assertIsFocused().assertIsDisplayed()
            assertTrue(ime(scenario))
            scenario.onActivity { activity ->
                val old = requireNotNull(activity.snapshot.battle)
                activity.snapshot = activity.snapshot.copy(battle = com.cosmicpickle.citychain.domain.model.BattleState(
                    old.maximumHealth, old.health, old.shields, 3, 0, null, "аниое".toList(), shieldValue = old.shieldValue))
            }
            node("battle-attack").assertContentDescriptionContains("а, н, и, о, е", substring = true)
            capture("battle-landscape-ime-5-endings", "battle-thresholds")
            Espresso.pressBack(); ui.waitUntil(10000) { !ime(scenario) }
            node("landscape-summary").assertDoesNotExist()
            node("battle-attack").assertIsDisplayed()
            ui.onAllNodesWithTag("game-score").assertCountEquals(1)
        }
    }

    private fun checkGrid() {
        node("game-actions-grid").assertExists()
        node("game-actions-carousel").assertDoesNotExist()
        val minimum = with(ui.density) { 48.dp.roundToPx() }
        val stock = listOf(2, 0, 3, 1)
        GameAction.entries.forEachIndexed { index, action ->
            val resource = node("game-action-${action.name}").fetchSemanticsNode()
            assertTrue(resource.size.width >= minimum)
            assertTrue(resource.size.height >= minimum)
            assertTrue(resource.config[SemanticsProperties.StateDescription].contains(stock[index].toString()))
        }
        node("game-action-TextHint").assertIsNotEnabled()
    }

    @Test fun closedLandscapeGeometryAndLocalizedReference() {
        for (language in listOf("ru", "en", "uk")) {
            host("landscape-layout", language) { scenario ->
                val history = node("game-history").fetchSemanticsNode().boundsInRoot
                val score = node("game-score").fetchSemanticsNode().boundsInRoot
                val feedback = node("game-feedback").fetchSemanticsNode().boundsInRoot
                val input = node("game-input-row").fetchSemanticsNode().boundsInRoot
                assertEquals((history.width + score.width) * .4f, history.width, 1f)
                assertEquals(history.left, input.left, 1f)
                assertEquals(score.right, input.right, 1f)
                assertTrue(feedback.bottom < input.top)
                node("landscape-summary").assertDoesNotExist()
                checkGrid()
                val layouts = mutableListOf<TextLayoutResult>()
                var lastIndex = 0
                scenario.onActivity { lastIndex = it.snapshot.history.lastIndex }
                node("move-name-$lastIndex").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                if (profile == "wide") {
                    assertEquals(1, layouts.single().lineCount)
                    assertTrue(layouts.single().layoutInput.density.density > ui.density.density)
                    capture("closed-$language")
                } else if (language == "ru") capture("closed")
            }
        }
    }

    @Test fun realKeyboardShowsInputAndKeepsSummaryIndependentOfManualScroll() {
        if (profile == null) return
        val compact = profile == "compact"
        host(if (compact) "landscape-layout-long" else "landscape-layout") { scenario ->
            val controller = run {
                var cache: PreviewImeCache? = null
                scenario.onActivity { cache = it.resizeModel!!.cache }
                requireNotNull(cache)
            }
            val before = controller.imeCache.value
            val writes = controller.writes.size
            node("city-input").performClick()
            ui.waitUntil(10000) { ime(scenario) }
            node("city-input").assertIsDisplayed().assertIsFocused()
            val field = node("city-input").fetchSemanticsNode()
            assertEquals(field.size.height.toFloat(), field.boundsInRoot.height, 1f)
            if (compact) {
                ui.waitUntil(10000) { ui.onAllNodesWithTag("landscape-summary").fetchSemanticsNodes().isNotEmpty() }
                node("app-bar-title").assertDoesNotExist()
                node("landscape-summary-city").assertTextEquals("Сан-Хосе-де-лос-Арройос-Петропавловск-Камчатский")
                node("landscape-summary-status").assertIsDisplayed()
            } else {
                node("app-bar-title").assertIsDisplayed()
                node("landscape-summary").assertDoesNotExist()
            }
            ui.onAllNodesWithTag("game-score", useUnmergedTree = true).assertCountEquals(1)
            capture("ime-input")
            if (compact) node("game-action-Skip").performScrollTo()
            else node("landscape-game-body").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -10000f) }
            val skip = node("game-action-Skip").assertIsDisplayed().fetchSemanticsNode()
            assertEquals(skip.size.height.toFloat(), skip.boundsInRoot.height, 1f)
            capture("ime-actions")
            node("game-action-Joker").performScrollTo().assertIsDisplayed()
            val joker = node("game-action-Joker").fetchSemanticsNode()
            assertEquals(joker.size.height.toFloat(), joker.boundsInRoot.height, 1f)
            if (compact) capture("ime-actions-bottom")
            node("city-input").assertIsFocused()
            assertTrue(ime(scenario))
            if (compact) node("landscape-summary").assertIsDisplayed()
            else node("landscape-summary").assertDoesNotExist()
            assertEquals(before, controller.imeCache.value)
            assertEquals(writes, controller.writes.size)
            Espresso.pressBack()
            ui.waitUntil(10000) { !ime(scenario) }
            node("app-bar-title").assertIsDisplayed()
            node("landscape-summary").assertDoesNotExist()
        }
    }

    @Test fun portraitUsesTheSameFixedGrid() =
        host("landscape-layout", orientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT) { checkGrid() }
}
