package com.cosmicpickle.citychain.design

import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.data.statistics.*
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.ui.menu.MenuDesignTheme
import com.cosmicpickle.citychain.ui.scores.AchievementsContent
import com.cosmicpickle.citychain.ui.scores.ProgressPage
import com.cosmicpickle.citychain.ui.scores.StatisticsRead
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ProgressPageTest {
    @get:Rule val ui = createEmptyComposeRule()

    private fun launch(fixture: String = "empty", level: Int = 1, xp: Long = -1) =
        ActivityScenario.launch<HighScoresPrototypeActivity>(
            Intent(InstrumentationRegistry.getInstrumentation().targetContext, HighScoresPrototypeActivity::class.java)
                .putExtra("fixture", fixture).putExtra("level", level).putExtra("xp", xp))

    private fun node(tag: String) = ui.onNodeWithTag(tag, useUnmergedTree = true)

    @Test fun progressFirstAndBothPagesRemainReachable(): Unit = launch().use { scenario ->
        node("progress-title").assertTextEquals("Прогресс")
        node("progress-rank").assertTextEquals("Новичок")
        node("progress-level").assertTextEquals("Уровень 1")
        node("progress-xp").assertTextEquals("0 / 1 000 XP")
        assertTrack(0f)
        node("achievement-page-0").assertIsSelected()
        node("achievement-test_10").performScrollTo().assertIsDisplayed()
        node("achievement-page-1").performClick().assertIsSelected()
        node("statistics-page").assertExists()
        node("achievement-page-0").performClick().assertIsSelected()
        node("achievement-test_10").assertIsDisplayed()
        scenario.recreate()
        node("achievement-page-0").assertIsSelected()
        node("achievement-test_10").assertIsDisplayed()
        node("achievement-test_10").performTouchInput { swipeLeft() }
        node("achievement-page-1").assertIsSelected()
        node("statistics-page").performTouchInput { swipeRight() }
        node("achievement-page-0").assertIsSelected()
    }

    @Test fun mixedAndMaximumFixtures(): Unit = launch("mixed", 100).use {
        node("progress-rank").assertTextEquals("Вознесённый")
        node("progress-level").assertTextEquals("Уровень 100")
        node("progress-xp").assertTextEquals("Максимум")
        assertTrack(1f)
        node("achievement-test_01").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Получено"))
        node("achievement-test_02").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "В процессе"))
        node("achievement-test_10").performScrollTo().assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Скрыто"))
    }

    @Test fun intermediateXpUsesOneProgressIndicator(): Unit = launch("mixed", xp = 620).use {
        node("progress-xp").assertTextEquals("620 / 1 000 XP")
        assertTrack(.62f)
    }

    private fun assertTrack(fraction: Float) {
        ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
            useUnmergedTree = true).filterToOne(hasTestTag("progress-track"))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo,
                ProgressBarRangeInfo(fraction, 0f..1f)))
    }

    @Test fun largeCountsRemainReadable(): Unit = launch("large-progress", 90).use {
        val count = ui.onNode(hasTestTag("progress-mode-count") and hasAnyAncestor(hasTestTag("progress-mode-0")),
            useUnmergedTree = true)
        count.performScrollTo()
        val layouts = mutableListOf<TextLayoutResult>()
        count.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        org.junit.Assert.assertFalse(layouts.single().hasVisualOverflow)
        org.junit.Assert.assertEquals("3/${Long.MAX_VALUE}",
            layouts.single().layoutInput.text.text.filter { it.isDigit() || it == '/' })
        node("progress-mode-1").assertIsDisplayed()
        node("progress-mode-2").assertIsDisplayed()
    }

    @Test fun modeCardsExpandSwitchAndCollapseStatisticsWithinProgressPage(): Unit = launch("mixed").use {
        fun child(mode: Int, tag: String) = ui.onNode(hasTestTag(tag) and
            hasAnyAncestor(hasTestTag("progress-mode-$mode")), useUnmergedTree = true)
        child(0, "progress-mode-count").assertTextEquals("3/5")
        child(0, "progress-mode-rate").assertTextEquals("(60%)")
        val easy = node("progress-mode-0")
        val survival = node("progress-mode-1")
        val battle = node("progress-mode-2")
        val panel = node("mode-statistics-panel")
        val achievement = node("achievement-test_01")
        val collapsedTop = achievement.fetchSemanticsNode().positionInRoot.y
        panel.assertDoesNotExist()
        easy.performClick().assertIsSelected()
        org.junit.Assert.assertTrue(achievement.fetchSemanticsNode().positionInRoot.y > collapsedTop)
        val common = listOf("Начато партий", "Победы", "Всего очков", "Время в игре", "Города игрока")
        common.forEach { label -> ui.onNodeWithText(label, useUnmergedTree = true).assertExists() }
        ui.onNodeWithText("Победы без потери жизней").assertDoesNotExist()
        survival.performClick().assertIsSelected()
        easy.assertIsNotSelected()
        panel.assertExists()
        ui.onNodeWithText("Победы без потери жизней", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        battle.performScrollTo().performClick().assertIsSelected()
        survival.assertIsNotSelected()
        ui.onNodeWithText("Победы без потери жизней", useUnmergedTree = true).assertDoesNotExist()
        for (heading in listOf("Общая статистика", "Атаки и щиты", "Личные рекорды")) {
            ui.onNodeWithText(heading, useUnmergedTree = true).assertDoesNotExist()
        }
        for (label in listOf("Нанесённый урон", "Точность атак", "Снято щитов на конечную букву",
            "Снято щитов на длину названия", "Снято щитов на страну", "Среднее время снятия щита")) {
            ui.onNodeWithText(label, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        }
        ui.onNodeWithText("1 мин 23 с", useUnmergedTree = true).assertIsDisplayed()
        achievement.performScrollTo().assertIsDisplayed()
        panel.assertExists()
        battle.performScrollTo().performClick().assertIsNotSelected()
        panel.assertDoesNotExist()
        node("achievement-page-1").performClick().assertIsSelected()
    }

    @Test fun modeCardsAlignTheirContentsWhenTextWrapsAndAPercentageIsMissing(): Unit = launch().use { scenario ->
        val fontScale = mutableFloatStateOf(1f)
        scenario.onActivity { activity ->
            activity.setContent {
                val density = Density(LocalDensity.current.density, fontScale = fontScale.floatValue)
                val scope = rememberCoroutineScope()
                val read = remember(scope) {
                    StatisticsRead(scope) {
                        flowOf(PlayerProgress(modeStatistics = mapOf(
                            Difficulty.Medium to ModeStatistics(starts = 5, wins = 3),
                            Difficulty.Hard to ModeStatistics(starts = Long.MAX_VALUE, wins = 2),
                        )))
                    }
                }
                LaunchedEffect(read) { read.retry() }
                CompositionLocalProvider(LocalDensity provides density) {
                    MenuDesignTheme { ProgressPage(read, rememberScrollState(), Modifier.widthIn(max = 380.dp)) }
                }
            }
        }

        fun child(mode: Int, tag: String) = ui.onNode(
            hasTestTag(tag) and hasAnyAncestor(hasTestTag("progress-mode-$mode")), useUnmergedTree = true)

        fun textLayout(node: SemanticsNodeInteraction): TextLayoutResult {
            val layouts = mutableListOf<TextLayoutResult>()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            return layouts.single()
        }

        fun baseline(node: SemanticsNodeInteraction): Float {
            val layout = textLayout(node)
            return node.getUnclippedBoundsInRoot().top.value +
                with(layout.layoutInput.density) { layout.firstBaseline.toDp().value }
        }

        val medal = child(0, "progress-mode-medal")
        val standardMedal = medal.getUnclippedBoundsInRoot()
        assertEquals(17f, (standardMedal.right - standardMedal.left).value, .5f)
        ui.runOnIdle { fontScale.floatValue = 2f }

        val easy = node("progress-mode-0").performScrollTo().assertIsEnabled()
        val easyBounds = easy.getUnclippedBoundsInRoot()
        val largeMedal = medal.getUnclippedBoundsInRoot()
        assertEquals(25.5f, (largeMedal.right - largeMedal.left).value, .5f)
        assertEquals(1, textLayout(ui.onNodeWithText("Легкая", useUnmergedTree = true)).lineCount)
        assertTrue(textLayout(ui.onNodeWithText("Выживание", useUnmergedTree = true)).lineCount > 1)
        val longCount = textLayout(child(2, "progress-mode-count"))
        assertTrue(longCount.lineCount > 1)
        assertTrue(!longCount.hasVisualOverflow)
        val iconTop = child(0, "progress-mode-icon").getUnclippedBoundsInRoot().top
        val countBaseline = baseline(child(0, "progress-mode-count"))
        (1..2).forEach { mode ->
            val bounds = node("progress-mode-$mode").getUnclippedBoundsInRoot()
            assertEquals(easyBounds.top, bounds.top)
            assertEquals(easyBounds.bottom, bounds.bottom)
            assertEquals(iconTop, child(mode, "progress-mode-icon").getUnclippedBoundsInRoot().top)
            assertEquals(countBaseline, baseline(child(mode, "progress-mode-count")), .5f)
        }
        child(0, "progress-mode-rate").assertTextEquals("")
        child(1, "progress-mode-rate").assertTextEquals("(60%)")
        assertEquals(baseline(child(1, "progress-mode-rate")), baseline(child(2, "progress-mode-rate")), .5f)

        easy.performTouchInput { click(Offset(center.x, bottom - 4.dp.toPx())) }
        easy.assertIsSelected()
        ui.onNodeWithText("Нет сыгранных игр").assertExists()
    }

    @Test fun modeWithoutStartsHasNoPercentageAndShowsEmptyMessage(): Unit = launch().use {
        val card = hasAnyAncestor(hasTestTag("progress-mode-0"))
        ui.onNode(hasTestTag("progress-mode-count") and card, useUnmergedTree = true).assertTextEquals("0/0")
        ui.onNode(hasTestTag("progress-mode-rate") and card, useUnmergedTree = true).assertTextEquals("")
        node("progress-mode-0").performClick()
        ui.onNodeWithText("Нет сыгранных игр").assertIsDisplayed()
    }

    @Test fun modeSwitchResizesTheOpenPanelWithoutCollapsingIt(): Unit = launch("mixed").use {
        val mode = node("progress-mode-0")
        val battle = node("progress-mode-2")
        val firstAchievement = node("achievement-test_01")
        fun achievementTop() = firstAchievement.fetchSemanticsNode().positionInRoot.y
        val closed = achievementTop()
        ui.mainClock.autoAdvance = false
        try {
            mode.performClick()
            ui.mainClock.advanceTimeBy(120)
            val opening = achievementTop()
            ui.mainClock.advanceTimeBy(200)
            val easyHeight = achievementTop()
            org.junit.Assert.assertTrue(opening in (closed + 1)..(easyHeight - 1))

            battle.performClick()
            ui.mainClock.advanceTimeBy(120)
            val switching = achievementTop()
            ui.mainClock.advanceTimeBy(200)
            val expanded = achievementTop()
            org.junit.Assert.assertTrue(switching in (easyHeight + 1)..(expanded - 1))

            battle.performClick()
            ui.mainClock.advanceTimeBy(100)
            val closing = achievementTop()
            ui.mainClock.advanceTimeBy(200)
            org.junit.Assert.assertTrue(closing in (closed + 1)..(expanded - 1))
            org.junit.Assert.assertEquals(closed, achievementTop(), 1f)
        } finally {
            ui.mainClock.autoAdvance = true
        }
    }

    @Test fun progressErrorsCanRetryWithoutReloadingStatistics(): Unit = launch().use { scenario ->
        var attempts = 0
        val finishFirstRead = CompletableDeferred<Unit>()
        val repo = object : ChainStatistics {
            override fun history() = flowOf(listOf(17))
            override val countries = flowOf(emptyMap<String, Long>())
            override val milestones = flowOf(Milestones())
            override val progress get() = flow {
                if (++attempts == 1) {
                    finishFirstRead.await()
                    throw java.io.IOException()
                }
                emit(PlayerProgress(1000))
            }
            override suspend fun append(sessionId: String, length: Int, countries: Map<String, Int>, records: Milestones) =
                error("No write expected")
        }
        scenario.onActivity { it.setContent {
            MenuDesignTheme { AchievementsContent({}, statistics = repo) }
        } }
        node("progress-xp").assertTextEquals("—")
        node("progress-track").assertIsDisplayed()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ProgressBarRangeInfo))
        finishFirstRead.complete(Unit)
        node("progress-retry").performScrollTo().assertIsDisplayed()
        node("progress-mode-0").assertIsNotEnabled()
        ui.onAllNodesWithText("0/0", useUnmergedTree = true).assertCountEquals(0)
        node("achievement-page-1").performClick()
        node("chain-chart").assertContentDescriptionContains("17", substring = true)
        node("achievement-page-0").performClick()
        node("progress-retry").performScrollTo().performClick()
        node("progress-level").performScrollTo().assertTextEquals("Уровень 2")
        node("achievement-page-1").performClick()
        node("chain-chart").assertContentDescriptionContains("17", substring = true)
    }
}
