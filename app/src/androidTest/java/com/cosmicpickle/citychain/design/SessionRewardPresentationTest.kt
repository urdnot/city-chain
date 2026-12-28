package com.cosmicpickle.citychain.design

import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.data.statistics.SessionOutcome
import com.cosmicpickle.citychain.data.statistics.SessionResults
import com.cosmicpickle.citychain.data.statistics.SessionReward
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.ui.SessionRewardScreen
import com.cosmicpickle.citychain.ui.localization.GamePresentationProfiles
import com.cosmicpickle.citychain.ui.resultsNumberFormat
import com.cosmicpickle.citychain.ui.theme.CityGameTheme
import java.text.NumberFormat
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SessionRewardPresentationTest {
    @get:Rule val ui = createEmptyComposeRule()

    private fun launch(outcome: String, animate: Boolean, multipleLevels: Boolean = false, maximumLevel: Boolean = false,
        language: String = "en", achievements: IntArray = intArrayOf(), theme: String = "notebook") =
        ActivityScenario.launch<SessionRewardPrototypeActivity>(
        Intent(InstrumentationRegistry.getInstrumentation().targetContext, SessionRewardPrototypeActivity::class.java)
            .putExtra("language", language).putExtra("outcome", outcome).putExtra("animate", animate)
            .putExtra("achievements", achievements).putExtra("theme", theme)
            .putExtra("multipleLevels", multipleLevels).putExtra("maximumLevel", maximumLevel),
    )

    @Test fun resultsGroupThousandsWithoutChangingOtherLocaleFormats() {
        val english = resultsNumberFormat(GameLanguage.English)
        assertEquals("0", english.format(0))
        assertEquals("999", english.format(999))
        assertEquals("1\u00A0000", english.format(1_000))
        assertEquals("1\u00A0000\u00A0000", english.format(1_000_000))
        for (language in listOf(GameLanguage.Russian, GameLanguage.Ukrainian)) {
            val original = NumberFormat.getIntegerInstance(Locale.forLanguageTag(language.code))
            assertEquals(original.format(1_000_000), resultsNumberFormat(language).format(1_000_000))
        }
    }

    @Test fun largeScoreKeepsAllDigitsCenteredInTheGameFont(): Unit =
        launch("Completed", false).use { scenario ->
            val result = SessionResults("large-score", 1_000_068, SessionOutcome.Completed)
            scenario.onActivity { activity ->
                activity.setContent {
                    CityGameTheme { SessionRewardScreen(result, Difficulty.Easy, {}, animate = false) }
                }
            }
            val screen = ui.onNodeWithTag("results-screen").fetchSemanticsNode().boundsInRoot
            val score = ui.onNodeWithTag("results-score").assertIsDisplayed()
                .assertTextEquals("1\u00A0000\u00A0068")
            val bounds = score.fetchSemanticsNode().boundsInRoot
            assertEquals(screen.center.x, bounds.center.x, 1f)
            val layouts = mutableListOf<TextLayoutResult>()
            score.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertEquals(1, layout.lineCount)
            assertEquals(layout.layoutInput.text.length, layout.getLineEnd(0))
            val lineWidth = layout.getLineRight(0) - layout.getLineLeft(0)
            // On API 24 the paragraph may report overflow even when the visible line fits.
            assertTrue(!layout.didOverflowHeight && !layout.isLineEllipsized(0))
            assertTrue("Score width $lineWidth in ${layout.size}", lineWidth <= layout.size.width + 1)
            val style = layout.layoutInput.style
            assertEquals(GamePresentationProfiles.russian.fontFamily, style.fontFamily)
            assertEquals(FontWeight.Bold, style.fontWeight)
            assertEquals(if (screen.width > screen.height) 32.sp else 44.sp, style.fontSize)
            ui.onNodeWithTag("results-exit").assertIsDisplayed()
        }

    @Test fun bonusesPrecedeAchievementsAndMatchTheLevelWidth(): Unit =
        launch("Victory", false, achievements = intArrayOf(2, 4)).use {
            ui.onNodeWithTag("results-score").assertTextEquals("5\u00A0000")
                .assertContentDescriptionEquals("Game score 5\u00A0000")
            val level = ui.onNodeWithTag("results-level").getUnclippedBoundsInRoot()
            val bonuses = ui.onNodeWithTag("results-bonuses-title").assertTextEquals("Bonuses")
                .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).getUnclippedBoundsInRoot()
            val rows = ui.onAllNodesWithTag("results-reward-card").assertCountEquals(7)
            rows[0].assert(hasText("+1\u00A0000 XP"))
            val awards = listOf("Base experience", "Country expert ×2", "Same letter", "Long names",
                "Self-reliance", "Quick as lightning ×2", "Victory bonus").mapIndexed { index, label ->
                rows[index].assert(hasText(label)).getUnclippedBoundsInRoot()
            }
            val title = ui.onNodeWithTag("results-achievements-title").assertTextEquals("Achievements")
                .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).getUnclippedBoundsInRoot()
            val first = ui.onNodeWithTag("results-achievement-wins_10")
                .assertTextEquals("On the road to success", "Win 50 games in any mode.")
                .assert(hasStateDescription("Earned")).getUnclippedBoundsInRoot()
            val second = ui.onNodeWithTag("results-achievement-cities_1000")
                .assertTextEquals("A thousand cities", "Name 1\u00A0000 cities in total.")
                .getUnclippedBoundsInRoot()
            val total = ui.onNodeWithTag("results-xp").getUnclippedBoundsInRoot()
            val order = listOf(level, bonuses) + awards + listOf(title, first, second, total)
            assertTrue(order.zipWithNext().all { (above, below) -> above.bottom <= below.top })
            for (bounds in awards + listOf(first, second)) {
                assertEquals(level.left.value, bounds.left.value, 0.5f)
                assertEquals(level.right.value, bounds.right.value, 0.5f)
            }
            ui.onNodeWithTag("results-xp").performScrollTo().assertIsDisplayed()
                .assertContentDescriptionEquals("Experience earned 1\u00A0620 XP")
            ui.onNodeWithTag("results-achievements-title").performScrollTo().assertIsDisplayed()
        }

    @Test fun newStartingBenefitsAreAnnouncedOnceOnTheirOwnCards(): Unit =
        launch("Victory", false, achievements = intArrayOf(4, 10, 35)).use {
            ui.onAllNodesWithTag("results-reward-card").assertCountEquals(7)
            ui.onNodeWithTag("results-achievement-level_10").assertDoesNotExist()
            ui.onNodeWithTag("results-achievement-cities_1000").assert(hasStateDescription("Earned"))
            for ((id, label) in mapOf("no_borders" to "One extra skip at the start of every game in all modes.",
                "survival_wins_10" to "One extra life at the start of every Survival and Battle game.")) {
                ui.onNodeWithTag("results-achievement-$id").performScrollTo().assertIsDisplayed()
                    .assert(hasStateDescription("Earned. $label"))
                ui.onAllNodes(hasStateDescription("Earned. $label")).assertCountEquals(1)
            }
            ui.onNodeWithText("+1").assertDoesNotExist()
            ui.onNodeWithTag("results-exit").assertIsDisplayed()
        }

    @Test fun singleAwardUsesTheGameLanguage() {
        fun check(language: String, bonuses: String, title: String, name: String, description: String, state: String) {
            launch("Victory", false, language = language, achievements = intArrayOf(2)).use {
                ui.onNodeWithTag("results-bonuses-title").assertTextEquals(bonuses)
                ui.onNodeWithTag("results-achievements-title").assertTextEquals(title)
                ui.onNodeWithTag("results-achievement-wins_10").assertTextEquals(name, description)
                    .assert(hasStateDescription(state))
                ui.onNodeWithTag("results-achievement-cities_1000").assertDoesNotExist()
            }
        }
        check("ru", "Бонусы", "Достижения", "На пути к успеху", "Одержать 50 побед в любых режимах.", "Получено")
        check("uk", "Бонуси", "Досягнення", "На шляху до успіху", "Здобути 50 перемог у будь-яких режимах.", "Отримано")
    }

    @Test fun onlyKnownNewAwardsAreShownOnceEvenWithZeroExperience(): Unit = launch("Completed", false).use { scenario ->
        val outcome = SessionOutcome.Completed
        val reward = SessionReward(0, outcome, 0, emptyList(), null, 0)
        fun show(result: SessionResults) {
            scenario.onActivity { activity ->
                activity.setContent {
                    CityGameTheme { SessionRewardScreen(result, Difficulty.Easy, {}, animate = false) }
                }
            }
        }
        show(SessionResults("zero", 0, outcome, reward,
            newAchievementIds = listOf("first_step", "unknown", "first_step")))
        ui.onAllNodesWithTag("results-achievement-first_step").assertCountEquals(1)
        ui.onNodeWithTag("results-achievement-unknown").assertDoesNotExist()
        ui.onNodeWithTag("results-xp").assertContentDescriptionEquals("Полученный опыт 0 XP")
        show(SessionResults("unknown", 0, outcome, reward, newAchievementIds = listOf("unknown")))
        ui.onNodeWithTag("results-achievements-title").assertDoesNotExist()
        val base = ui.onNodeWithTag("results-reward-card").getUnclippedBoundsInRoot()
        val total = ui.onNodeWithTag("results-xp").getUnclippedBoundsInRoot()
        assertEquals(8f, (total.top - base.bottom).value, .5f)
        show(SessionResults("unsaved", 0, outcome))
        ui.onNodeWithTag("results-bonuses-title").assertDoesNotExist()
        ui.onNodeWithTag("results-achievements-title").assertDoesNotExist()
        ui.onNodeWithTag("results-xp").assertDoesNotExist()
        ui.onNodeWithText("Не удалось сохранить опыт.").assertIsDisplayed()
    }

    @Test fun awardAndCountryBonusHaveSeparateCards(): Unit =
        launch("Victory", false, language = "ru", achievements = intArrayOf(12)).use {
            ui.onNodeWithTag("results-achievement-country_expert")
                .assertTextEquals("Знаток страны", "Назвать 10 городов одной страны подряд.")
            ui.onNode(hasTestTag("results-reward-card") and hasText("Знаток страны ×2"))
                .performScrollTo().assert(hasText("+150 XP"))
        }

    @Test fun longLocalizedAwardListsKeepAllTextAndTheExitAccessible() {
        for ((language, theme) in listOf("en" to "light", "ru" to "notebook", "uk" to "dark")) {
            launch("Victory", false, language = language, achievements = (1..57).toList().toIntArray(), theme = theme).use {
                ui.onNodeWithTag("results-achievements-title").performScrollTo().assertIsDisplayed()
                val labels = ui.onAllNodes(hasAnyAncestor(hasTestTag("results-rewards")) and
                    SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
                    .fetchSemanticsNodes()
                val layouts = mutableListOf<TextLayoutResult>()
                ui.runOnIdle {
                    for (node in labels) node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
                }
                assertTrue(layouts.size >= 57 * 2)
                // Semantics can report a paragraph as wide as the parent even for a short label.
                for (layout in layouts) {
                    val text = layout.layoutInput.text.text
                    assertTrue("$language: $text", !layout.didOverflowHeight)
                    assertEquals(text.length, layout.getLineEnd(layout.lineCount - 1))
                    for (line in 0 until layout.lineCount) {
                        val width = layout.getLineRight(line) - layout.getLineLeft(line)
                        assertTrue("$language: $text", !layout.isLineEllipsized(line) && width <= layout.size.width + 1)
                    }
                }
                ui.onNodeWithTag("results-achievement-battle_shields_1000").performScrollTo().assertIsDisplayed()
                ui.onNodeWithTag("results-xp").performScrollTo().assertIsDisplayed()
                ui.onNodeWithTag("results-exit").assertIsDisplayed()
                ui.onNodeWithTag("results-achievements-title").performScrollTo().assertIsDisplayed()
            }
        }
    }

    @Test fun victoryShowsRankExitAndAllRowsByScrolling(): Unit = launch("Victory", false).use {
        ui.onNodeWithTag("results-achievements-title").assertDoesNotExist()
        ui.onNodeWithTag("results-score").assertIsDisplayed()
        val level = ui.onNodeWithTag("results-level").fetchSemanticsNode().boundsInRoot
        val card = ui.onAllNodesWithTag("results-reward-card")[0].fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertEquals(level.left, card.left, 1f)
        org.junit.Assert.assertEquals(level.right, card.right, 1f)
        ui.onNodeWithTag("results-xp", useUnmergedTree = true).performScrollTo()
            .assertContentDescriptionEquals("Experience earned 1\u00A0620 XP")
        ui.onNodeWithText("Level 10").assertIsDisplayed()
        ui.onNodeWithTag("progress-xp").assertTextEquals("700 / 1\u00A0300 XP")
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
        launch("Victory", true, achievements = intArrayOf(2, 4)).use { activity ->
            ui.mainClock.advanceTimeBy(150)
            ui.onNodeWithText("Victory bonus", useUnmergedTree = true).assertDoesNotExist()
            ui.onNodeWithTag("results-exit").assertIsDisplayed()
            ui.onNodeWithTag("progress-xp").assertTextEquals("380 / 1\u00A0300 XP")
            ui.onNodeWithTag("results-score").performTouchInput { click(Offset(3f, 3f)) }
            ui.mainClock.advanceTimeBy(100)
            ui.onNodeWithText("Victory bonus", useUnmergedTree = true).assertExists()
            ui.onNodeWithTag("results-xp").assertContentDescriptionEquals("Experience earned 1\u00A0620 XP")
            ui.onNodeWithTag("results-achievement-wins_10").assertExists()
            ui.onNodeWithTag("results-achievement-cities_1000").assertExists()
            ui.onNodeWithText("Level 9").assertIsDisplayed()
            activity.recreate()
            ui.mainClock.advanceTimeBy(100)
            ui.onNodeWithText("Level 10").assertIsDisplayed()
            ui.onNodeWithTag("results-score").assertTextEquals("5\u00A0000")
            ui.onNodeWithTag("progress-xp").assertTextEquals("700 / 1\u00A0300 XP")
        }
    }

    private fun awaitCard(tag: String) {
        repeat(40) {
            if (ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()) return
            ui.mainClock.advanceTimeByFrame()
        }
        ui.onNodeWithTag(tag).assertExists()
    }

    @Test fun bonusesThenAwardsShareOnePulseAndOneDelay() {
        ui.mainClock.autoAdvance = false
        try {
            for (ids in listOf(intArrayOf(2, 10), intArrayOf())) {
                launch("Completed", true, achievements = ids).use {
                    val heading = ui.onNodeWithTag("results-achievements-title")
                    val xp = ui.onNodeWithTag("progress-xp")
                    val tags = listOf("results-reward-card") + if (ids.isEmpty()) emptyList() else
                        listOf("results-achievement-wins_10", "results-achievement-no_borders")
                    var previousStart = 0L
                    for ((index, tag) in tags.withIndex()) {
                        awaitCard(tag)
                        val start = ui.mainClock.currentTime
                        // Allow the frame that publishes the next card at a 240 ms boundary.
                        if (index > 0) assertEquals(240f, (start - previousStart).toFloat(), 32f)
                        previousStart = start
                        val width = ui.onNodeWithTag("results-level").fetchSemanticsNode().boundsInRoot.width
                        fun checkWidth(item: String, factor: Float) {
                            val actual = ui.onNodeWithTag(item).fetchSemanticsNode().boundsInRoot.width
                            assertEquals(item, factor, actual / width, .025f)
                        }
                        if (index == 0) heading.assertDoesNotExist() else heading.assertExists()
                        checkWidth(tag, 1f)
                        fun badgeWidth() = ui.onNodeWithTag("starting-reward-Skip", useUnmergedTree = true)
                            .fetchSemanticsNode().layoutInfo.coordinates.let {
                                it.localToRoot(Offset(it.size.width.toFloat(), 0f)).x - it.localToRoot(Offset.Zero).x
                            }
                        val initialBadge = if (index == 2) badgeWidth() else null
                        ui.mainClock.advanceTimeBy(120)
                        checkWidth(tag, 1.2f)
                        if (initialBadge != null) assertEquals(1.2f, badgeWidth() / initialBadge, .03f)
                        if (index > 0) checkFinalCardWidth(tags[index - 1])
                        if (index < tags.lastIndex) ui.onNodeWithTag(tags[index + 1]).assertDoesNotExist()
                        xp.assertTextEquals("380 / 1\u00A0300 XP")
                    }
                    ui.mainClock.advanceTimeBy(160)
                    checkFinalCardWidth(tags.last())
                    if (ids.isEmpty()) heading.assertDoesNotExist()
                    ui.mainClock.advanceTimeBy(400)
                    ui.onNodeWithTag("results-xp").assertDoesNotExist()
                    xp.assertTextEquals("380 / 1\u00A0300 XP")
                    ui.mainClock.advanceTimeBy(160)
                    ui.onNodeWithTag("results-xp").assertExists()
                    xp.assert(!hasText("380 / 1\u00A0300 XP"))
                    ui.mainClock.advanceTimeBy(550)
                    xp.assertTextEquals("500 / 1\u00A0300 XP")
                }
            }
        } finally { ui.mainClock.autoAdvance = true }
    }

    private fun checkFinalCardWidth(tag: String) {
        // Auto-scroll can move the previous card outside the viewport. A centered pulse
        // changes its left edge even when the clipped bounds are empty.
        val level = ui.onNodeWithTag("results-level").fetchSemanticsNode()
        val card = ui.onNodeWithTag(tag).fetchSemanticsNode()
        assertEquals(tag, level.size.width, card.size.width)
        assertEquals(tag, level.positionInRoot.x, card.positionInRoot.x, 1f)
    }

    @Test fun autoScrollFollowsAwardsUntilThePlayerDrags() {
        ui.mainClock.autoAdvance = false
        try {
            launch("Victory", true, achievements = (1..10).toList().toIntArray()).use {
                ui.mainClock.advanceTimeBy(150)
                val fixed = listOf("results-score", "results-level", "results-exit")
                fun positions() = fixed.map { ui.onNodeWithTag(it).assertIsDisplayed().getUnclippedBoundsInRoot() }
                val start = positions()
                ui.onNodeWithTag("results-achievements-title").assertDoesNotExist()
                ui.mainClock.advanceTimeBy(1_470)
                awaitCard("results-achievement-first_step")
                ui.mainClock.advanceTimeBy(96)
                ui.onNodeWithTag("results-achievement-first_step").assertIsDisplayed()
                val list = ui.onNodeWithTag("results-rewards")
                fun scroll() = list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
                val before = scroll()
                assertTrue(before > 0f)
                list.performTouchInput {
                    down(center)
                    moveTo(center + Offset(0f, center.y * .7f), 150)
                    advanceEventTime(200)
                    up()
                }
                ui.mainClock.advanceTimeBy(200)
                val manual = scroll()
                assertTrue(manual < before)
                ui.mainClock.advanceTimeBy(650)
                assertEquals(manual, scroll(), 1f)
                ui.onNodeWithTag("results-achievement-cities_1000").assertExists()
                ui.onNodeWithTag("results-xp").assertDoesNotExist()
                assertEquals(start, positions())
            }
        } finally { ui.mainClock.autoAdvance = true }
    }

    @Test fun autoScrollKeepsTheStarAboveTheLastAwardVisible() {
        ui.mainClock.autoAdvance = false
        try {
            launch("Completed", true, language = "uk", achievements = intArrayOf(19), theme = "dark").use {
                ui.mainClock.advanceTimeBy(640)
                val viewport = ui.onNodeWithTag("results-rewards").getUnclippedBoundsInRoot()
                val card = ui.onNodeWithTag("results-achievement-local_expert")
                    .assertIsDisplayed().getUnclippedBoundsInRoot()
                assertTrue("Star above the viewport", (card.top - viewport.top).value >= 10f)
                ui.onNodeWithTag("results-exit").assertIsDisplayed()
            }
        } finally { ui.mainClock.autoAdvance = true }
    }

    @Test fun tapOnAchievementSkipsDealingAndRotationKeepsOneCopy() {
        ui.mainClock.autoAdvance = false
        try {
            launch("Victory", true, achievements = intArrayOf(2, 4, 10)).use { activity ->
                ui.mainClock.advanceTimeBy(1_630)
                awaitCard("results-achievement-wins_10")
                ui.mainClock.advanceTimeBy(96)
                ui.onNodeWithTag("results-achievement-cities_1000").assertDoesNotExist()
                ui.onNodeWithTag("results-achievement-wins_10").performTouchInput { click() }
                ui.mainClock.advanceTimeBy(100)
                ui.onNodeWithTag("results-achievement-cities_1000").assertExists()
                ui.onNodeWithText("Level 9").assertIsDisplayed()
                ui.onNodeWithTag("results-xp").assertExists()
                activity.recreate()
                ui.mainClock.advanceTimeBy(100)
                ui.onNodeWithText("Level 10").assertIsDisplayed()
                ui.onAllNodesWithTag("results-achievement-wins_10").assertCountEquals(1)
                ui.onAllNodesWithTag("results-achievement-cities_1000").assertCountEquals(1)
                ui.onAllNodesWithTag("starting-reward-Skip", useUnmergedTree = true).assertCountEquals(1)
                ui.onNodeWithTag("results-xp").assertExists()
            }
        } finally { ui.mainClock.autoAdvance = true }
    }

    @Test fun accessibleSkipWhileWaitingStartsTrackOnlyOnce() {
        ui.mainClock.autoAdvance = false
        try {
            launch("Completed", true, achievements = intArrayOf(2)).use {
                awaitCard("results-achievement-wins_10")
                ui.mainClock.advanceTimeBy(300)
                ui.onNodeWithTag("results-xp").assertDoesNotExist()
                val actions = ui.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
                    .fetchSemanticsNode().config[SemanticsActions.CustomActions]
                val skip = actions.single { it.label == "Show all cards and apply experience" }
                ui.runOnIdle { assertTrue(skip.action()) }
                ui.mainClock.advanceTimeBy(96)
                ui.onNodeWithTag("results-xp").assertExists()
                repeat(2) { ui.onNodeWithTag("results-score").performTouchInput { click() } }
                ui.mainClock.advanceTimeBy(480)
                ui.onNodeWithTag("progress-xp").assertTextEquals("500 / 1\u00A0300 XP")
            }
        } finally { ui.mainClock.autoAdvance = true }
    }

    @Test fun animatedVictoryReachesFinalRankAcrossTwoLevels(): Unit = launch("Victory", true, multipleLevels = true).use {
        ui.waitUntil(9_000) {
            ui.onAllNodesWithText("Level 11", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithText("Level 11").assertIsDisplayed()
        ui.onNodeWithTag("progress-xp").assertTextEquals("220 / 1\u00A0300 XP")
        ui.onNodeWithTag("results-xp").assertContentDescriptionEquals("Experience earned 1\u00A0620 XP")
        ui.onNodeWithText("Apprentice").assertIsDisplayed()
        ui.onNodeWithTag("results-exit").assertIsDisplayed()
    }

    @Test fun animationShowsTheFullThresholdBeforeResettingForTheNewLevel() {
        ui.mainClock.autoAdvance = false
        try {
            launch("Victory", true).use {
                ui.mainClock.advanceTimeBy(150)
                ui.onNodeWithTag("results-score").performTouchInput { click(Offset(3f, 3f)) }
                awaitXpFrame("1\u00A0300 / 1\u00A0300 XP")
                ui.onNodeWithText("Level 9").assertIsDisplayed()
                awaitXpFrame("0 / 1\u00A0300 XP")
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
