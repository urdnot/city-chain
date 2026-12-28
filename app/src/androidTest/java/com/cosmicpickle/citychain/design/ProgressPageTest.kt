package com.cosmicpickle.citychain.design

import android.content.Intent
import android.graphics.BitmapFactory
import android.os.ParcelFileDescriptor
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.data.statistics.*
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.ui.menu.MenuDesignTheme
import com.cosmicpickle.citychain.ui.scores.AchievementsContent
import com.cosmicpickle.citychain.ui.scores.ProgressPage
import com.cosmicpickle.citychain.ui.scores.StatisticsRead
import com.cosmicpickle.citychain.ui.theme.CityGameTheme
import com.cosmicpickle.citychain.ui.theme.citiesColors
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ProgressPageTest {
    @get:Rule val ui = createEmptyComposeRule()

    private fun launch(
        fixture: String = "empty",
        level: Int = 1,
        xp: Long = -1,
        theme: AppThemeMode = AppThemeMode.Notebook,
        language: String = "ru",
    ) = ActivityScenario.launch<HighScoresPrototypeActivity>(
            Intent(InstrumentationRegistry.getInstrumentation().targetContext, HighScoresPrototypeActivity::class.java)
                .putExtra("fixture", fixture).putExtra("level", level).putExtra("xp", xp)
                .putExtra("theme", theme.code).putExtra("language", language))

    private fun node(tag: String) = ui.onNodeWithTag(tag, useUnmergedTree = true)

    private fun textLayout(node: SemanticsNodeInteraction): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
    }

    private fun assertTextFits(node: SemanticsNodeInteraction) {
        val layout = textLayout(node)
        // A short counter can have a paragraph as wide as the column. Check the visible lines.
        assertTrue(!layout.didOverflowHeight)
        assertEquals(layout.layoutInput.text.length, layout.getLineEnd(layout.lineCount - 1))
        for (line in 0 until layout.lineCount) {
            assertTrue(!layout.isLineEllipsized(line))
            assertTrue(layout.getLineLeft(line) >= 0f && layout.getLineRight(line) <= layout.size.width + 1f)
        }
    }

    private fun inCard(id: String, matcher: SemanticsMatcher) = ui.onNode(
        hasAnyAncestor(hasTestTag("achievement-$id")) and matcher, useUnmergedTree = true)

    @Test fun onlyEarnedBenefitsReplaceTheCounterAndTrack(): Unit = launch().use { scenario ->
        val benefits = mapOf("level_10" to "TextHint", "level_50" to "Joker", "no_borders" to "Skip",
            "easy_change_of_course" to "ChangeLetter", "survival_wins_10" to "Life", "battle_wins_10" to "Life")
        val level = ExperienceRules.from(InstrumentationRegistry.getInstrumentation().targetContext.resources)
        val updates = MutableStateFlow(PlayerProgress(level.thresholds[8], achievements = mapOf(
            "no_borders" to AchievementProgress(49), "wins_10" to AchievementProgress(50, true))))
        scenario.onActivity { activity ->
            activity.setContent {
                val scope = rememberCoroutineScope()
                val read = remember(scope) { StatisticsRead(scope) { updates } }
                LaunchedEffect(read) { read.retry() }
                CityGameTheme { ProgressPage(read, rememberScrollState()) }
            }
        }
        val range = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
        val badge = hasTestTag("starting-reward-Life") or hasTestTag("starting-reward-TextHint") or
            hasTestTag("starting-reward-Skip") or hasTestTag("starting-reward-ChangeLetter") or hasTestTag("starting-reward-Joker")
        ui.onAllNodes(badge, useUnmergedTree = true).assertCountEquals(0)
        ui.onNodeWithTag("achievement-no_borders").assert(hasText("49/50")).assert(hasStateDescription("В процессе"))
        ui.onNodeWithTag("achievement-easy_change_of_course").assertTextEquals("Скрытое достижение")
        inCard("no_borders", range).assertExists()
        val ordinary = inCard("wins_10", range).fetchSemanticsNode().size.width
        assertEquals(ordinary, inCard("no_borders", range).fetchSemanticsNode().size.width)
        updates.value = PlayerProgress(level.thresholds[49], achievements = achievementCatalog
            .filter { it.id in benefits || it.id == "wins_10" }
            .associate { it.id to AchievementProgress(it.goal ?: 1L, true) }, earnedOrder = benefits.keys.toList())
        ui.waitUntil(5000) { ui.onAllNodes(badge, useUnmergedTree = true).fetchSemanticsNodes().size == 6 }
        for ((id, type) in benefits) {
            val label = ui.onNodeWithTag("achievement-$id").fetchSemanticsNode().config[SemanticsProperties.StateDescription]
            assertTrue(label.startsWith("Получено. ") && label.contains("в начале каждой партии"))
            inCard(id, range).assertDoesNotExist()
            val card = node("achievement-$id").getUnclippedBoundsInRoot()
            val reward = inCard(id, hasTestTag("starting-reward-$type")).getUnclippedBoundsInRoot()
            assertEquals(10f, (reward.top - card.top).value, 1f)
            assertEquals(10f, (card.right - reward.right).value, 1f)
        }
        ui.onNodeWithTag("achievement-wins_10").assert(hasText("50/50")).assert(hasStateDescription("Получено"))
        assertEquals(ordinary, inCard("wins_10", range).fetchSemanticsNode().size.width)
    }

    @Test fun achievementsUseCompactTextAndUniformIcons(): Unit = launch("mixed", 1).use {
        fun checkText(id: String, title: String, description: String, ink: Int, descriptionInk: Int) {
            val heading = textLayout(inCard(id, hasText(title))).layoutInput.style
            val body = textLayout(inCard(id, hasText(description))).layoutInput.style
            assertEquals(14.sp, heading.fontSize)
            assertEquals(18.sp, heading.lineHeight)
            assertEquals(12.sp, body.fontSize)
            assertEquals(16.sp, body.lineHeight)
            assertEquals(ink, heading.color.toArgb())
            assertEquals(descriptionInk, body.color.toArgb())
        }
        val ordinaryInk = citiesColors(AppThemeMode.Notebook).onSurface.toArgb()
        checkText("first_step", "Первый шаг", "Назвать первый город.", 0xFF173F66.toInt(), 0xFF50647B.toInt())
        checkText("no_borders", "Без границ", "Назвать города из 50 разных стран.", ordinaryInk, ordinaryInk)
        assertEquals(ordinaryInk, textLayout(inCard("no_borders", hasText("30/50"))).layoutInput.style.color.toArgb())
        val hidden = "battle_shields_1000"
        ui.onNodeWithTag("achievement-$hidden").assertTextEquals("Скрытое достижение")
        for (id in listOf("first_step", "no_borders", hidden)) {
            val size = inCard(id, hasTestTag("achievement-icon")).fetchSemanticsNode().size
            val expected = with(ui.density) { 57.2.dp.roundToPx() }
            assertEquals(expected, size.width)
            assertEquals(expected, size.height)
        }
        fun checkGap(above: String, below: String) {
            val top = node("achievement-$below").getUnclippedBoundsInRoot().top
            val bottom = node("achievement-$above").getUnclippedBoundsInRoot().bottom
            assertEquals(8f, (top - bottom).value, .5f)
        }
        checkGap("cities_1000", "no_borders")
        checkGap("survival_wins_10", "brevity")
        checkGap("brevity", "first_step")
        checkGap("first_step", "wins_10")
        checkGap("all_modes", "level_10")
    }

    private fun checkTrack(
        track: SemanticsNodeInteraction,
        fraction: Float,
        fill: Int,
        remainder: Int? = null,
        cardBackground: Int? = null,
    ) {
        val range = SemanticsProperties.ProgressBarRangeInfo
        track.performScrollTo().assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(range, ProgressBarRangeInfo(fraction, 0f..1f)))
        // API 24 lacks Compose pixel capture. screencap also preserves rotated window coordinates.
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        // Compose can already be idle while Android is still fading in the activity.
        automation.waitForIdle(300, 5_000)
        val bounds = track.fetchSemanticsNode().boundsInWindow
        val capture = automation.executeShellCommand("screencap -p")
        val image = ParcelFileDescriptor.AutoCloseInputStream(capture).use {
            requireNotNull(BitmapFactory.decodeStream(it))
        }
        try {
            fun colorAt(x: Float) = image.getPixel((bounds.left + x * bounds.width).toInt(), bounds.center.y.toInt())
            assertEquals(fill, colorAt(.05f))
            if (remainder != null) assertEquals(remainder, colorAt(.85f))
            if (cardBackground != null) {
                // Sample halfway into the 10 dp padding to the right of the achievement bar.
                val x = bounds.right + with(ui.density) { 5.dp.toPx() }
                assertEquals(cardBackground, image.getPixel(x.toInt(), bounds.center.y.toInt()))
            }
        } finally { image.recycle() }
    }

    @Test fun achievementTracksUseGreenAndKeepTheXpThemeColor() {
        val range = SemanticsProperties.ProgressBarRangeInfo
        fun bar(id: String) = inCard(id, SemanticsMatcher.keyIsDefined(range))
        for (theme in AppThemeMode.entries) launch("mixed", xp = 620, theme = theme).use {
            val dark = theme == AppThemeMode.Dark
            val fill = if (dark) 0xFF78C99A.toInt() else 0xFF2E7856.toInt()
            val track = if (dark) 0xFF48584D.toInt() else 0xFFD5E4D2.toInt()
            checkTrack(node("progress-track"), .62f, citiesColors(theme).onSurface.toArgb())
            val award = if (dark) 0xFF38332A.toInt() else 0xFFFFF9E5.toInt()
            // The notebook grid has no single background color.
            val ordinary = if (theme == AppThemeMode.Notebook) null else citiesColors(theme).background.toArgb()
            // Bring the whole row into view so the 4 dp bar is clear of the pager's bottom edge.
            node("achievement-brevity").performScrollTo()
            checkTrack(bar("brevity"), 1f, fill, fill, award)
            node("achievement-easy_wins_10").performScrollTo()
            checkTrack(bar("easy_wins_10"), .3f, fill, track, ordinary)
            bar("first_step").assertDoesNotExist()
            bar("all_modes").assertDoesNotExist()
        }
    }

    private fun checkOrder(vararg leading: String) {
        val tags = achievementCatalog.map { "achievement-${it.id}" }
        val rows = ui.onAllNodes(SemanticsMatcher("achievement row") {
            it.config.contains(SemanticsProperties.TestTag) && it.config[SemanticsProperties.TestTag] in tags
        }, useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals(57, rows.size)
        val first = leading.map { "achievement-$it" }
        assertEquals(first + (tags - first.toSet()), rows.sortedBy { it.positionInRoot.y }
            .map { it.config[SemanticsProperties.TestTag] })
    }

    @Test fun nearestGoalsComeBeforeRecentAwardsAndHiddenCards(): Unit = launch("mixed", 1).use {
        checkOrder("cities_1000", "no_borders", "easy_wins_10", "survival_wins_10", "brevity", "first_step")
    }

    @Test fun completingAnAchievementMovesItsFullTrackAndResetHidesAllCards(): Unit = launch().use { scenario ->
        val initial = PlayerProgress(achievements = mapOf(
            "wins_10" to AchievementProgress(15),
            "wins_100" to AchievementProgress(15),
            "no_borders" to AchievementProgress(15),
            "first_step" to AchievementProgress(1, true),
            "cities_1000" to AchievementProgress(1000, true),
        ), earnedOrder = listOf("first_step", "cities_1000"))
        val updates = MutableStateFlow(initial)
        scenario.onActivity { activity ->
            activity.setContent {
                val scope = rememberCoroutineScope()
                val read = remember(scope) { StatisticsRead(scope) { updates } }
                LaunchedEffect(read) { read.retry() }
                CityGameTheme(AppThemeMode.Light) { ProgressPage(read, rememberScrollState()) }
            }
        }
        fun checkWins(label: String, status: String, fraction: Float, background: Int) {
            ui.onNodeWithTag("achievement-wins_10").assert(hasText(label)).assert(hasStateDescription(status))
            val bar = inCard("wins_10", SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
            val fill = 0xFF2E7856.toInt()
            checkTrack(bar, fraction, fill, if (fraction == 1f) fill else 0xFFD5E4D2.toInt(), background)
        }
        checkOrder("wins_10", "no_borders", "first_step", "cities_1000")
        val reordered = initial.copy(earnedOrder = initial.earnedOrder.reversed())
        ui.runOnIdle { updates.value = reordered }
        checkOrder("wins_10", "no_borders", "cities_1000", "first_step")
        ui.onNodeWithTag("achievement-wins_100").assertTextEquals("Скрытое достижение")
        checkWins("15/50", "В процессе", .3f, citiesColors(AppThemeMode.Light).background.toArgb())
        ui.runOnIdle {
            updates.value = reordered.copy(
                achievements = reordered.achievements + mapOf(
                    "wins_10" to AchievementProgress(50, true), "wins_100" to AchievementProgress(50)),
                earnedOrder = listOf("wins_10") + reordered.earnedOrder,
            )
        }
        checkOrder("wins_100", "no_borders", "wins_10", "cities_1000", "first_step")
        ui.onNodeWithTag("achievement-wins_100").assert(hasText("50/100"))
        checkWins("50/50", "Получено", 1f, 0xFFFFF9E5.toInt())
        ui.onNodeWithTag("results-achievements-title").assertDoesNotExist()
        ui.runOnIdle { updates.value = PlayerProgress() }
        checkOrder()
        ui.onAllNodes(hasText("Скрытое достижение") and hasStateDescription("Скрыто")).assertCountEquals(57)
        ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
            useUnmergedTree = true).assertCountEquals(1)
        assertTrack(0f)
    }

    @Test fun longAchievementWrapsWithoutClippingAtBothFontScales(): Unit = launch().use { scenario ->
        val scale = mutableFloatStateOf(1f)
        scenario.onActivity { activity ->
            activity.setContent {
                val scope = rememberCoroutineScope()
                val read = remember(scope) { StatisticsRead(scope) { HighScoresFixtures.progressFixture(500).progress } }
                LaunchedEffect(read) { read.retry() }
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale.floatValue)) {
                    MenuDesignTheme { ProgressPage(read, rememberScrollState(), Modifier.widthIn(max = 320.dp)) }
                }
            }
        }
        fun checkRow(): Float {
            val row = node("achievement-brevity").performScrollTo().getUnclippedBoundsInRoot()
            val icon = inCard("brevity", hasTestTag("achievement-icon")).getUnclippedBoundsInRoot()
            val title = inCard("brevity", hasText("Краткость — сестра таланта"))
            val description = inCard("brevity", hasText("Назвать за игру 15 городов с названиями из 4 и менее букв."))
            val count = inCard("brevity", hasText("15/15"))
            val bar = inCard("brevity", SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
            assertTrue(textLayout(description).lineCount > 1)
            val texts = listOf(title, description, count)
            texts.forEach(::assertTextFits)
            val items = texts.map { it.getUnclippedBoundsInRoot() }
            assertTrue(items.all { it.left >= icon.right && it.right <= row.right &&
                it.top >= row.top && it.bottom <= row.bottom })
            assertTrue(items.zipWithNext().all { (above, below) -> above.bottom <= below.top })
            // Material expands the accessibility bounds around the centered 4 dp track.
            val track = bar.getUnclippedBoundsInRoot()
            val center = (track.top + track.bottom) / 2
            assertTrue(track.left >= icon.right && track.right <= row.right)
            assertTrue(center - 2.dp >= items.last().bottom && center + 2.dp <= row.bottom)
            return (row.bottom - row.top).value
        }
        fun height(id: String) = node("achievement-$id").getUnclippedBoundsInRoot().let { it.bottom - it.top }
        val density = textLayout(inCard("first_step", hasText("Первый шаг"))).layoutInput.density
        assertEquals(height("battle_shields_1000").value, height("first_step").value, 3f + 1f / density.density)
        val normal = checkRow()
        ui.runOnIdle { scale.floatValue = 2f }
        assertTrue(checkRow() > normal)
    }

    @Test fun localizedAchievementTextAndTracksRemainReachable() {
        val cases = listOf(
            Triple("en", AppThemeMode.Light, "Hidden achievement"),
            Triple("ru", AppThemeMode.Notebook, "Скрытое достижение"),
            Triple("uk", AppThemeMode.Dark, "Приховане досягнення"),
        )
        for ((language, theme, hidden) in cases) launch("mixed", theme = theme, language = language).use {
            val labels = ui.onAllNodes(hasAnyAncestor(hasTestTag("achievement-brevity")) and
                SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            labels.assertCountEquals(3)
            repeat(3) { index ->
                val layout = textLayout(labels[index].performScrollTo().assertIsDisplayed())
                val last = layout.lineCount - 1
                assertTrue("$language: ${layout.layoutInput.text}", !layout.didOverflowHeight &&
                    !layout.isLineEllipsized(last) && layout.getLineEnd(last) == layout.layoutInput.text.length)
                for (line in 0..last) {
                    assertTrue(layout.getLineRight(line) - layout.getLineLeft(line) <= layout.size.width + 1)
                }
            }
            inCard("brevity", SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
                .performScrollTo().assertIsDisplayed()
            ui.onNodeWithTag("achievement-battle_shields_1000").performScrollTo()
                .assertIsDisplayed().assertTextEquals(hidden)
        }
    }

    @Test fun progressFirstAndBothPagesRemainReachable(): Unit = launch().use { scenario ->
        node("progress-title").assertTextEquals("Прогресс")
        node("progress-rank").assertTextEquals("Новичок")
        node("progress-level").assertTextEquals("Уровень 1")
        node("progress-xp").assertTextEquals("0 / 1 000 XP")
        assertTrack(0f)
        node("achievement-page-0").assertIsSelected()
        node("achievement-battle_shields_1000").performScrollTo().assertIsDisplayed()
        node("achievement-page-1").performClick().assertIsSelected()
        node("statistics-page").assertExists()
        node("achievement-page-0").performClick().assertIsSelected()
        node("achievement-battle_shields_1000").assertIsDisplayed()
        scenario.recreate()
        node("achievement-page-0").assertIsSelected()
        node("achievement-battle_shields_1000").assertIsDisplayed()
        node("achievement-battle_shields_1000").performTouchInput { swipeLeft() }
        node("achievement-page-1").assertIsSelected()
        node("statistics-page").performTouchInput { swipeRight() }
        node("achievement-page-0").assertIsSelected()
    }

    @Test fun mixedAndMaximumFixtures(): Unit = launch("mixed", 100).use {
        node("progress-rank").assertTextEquals("Вознесённый")
        node("progress-level").assertTextEquals("Уровень 100")
        node("progress-xp").assertTextEquals("Максимум")
        assertTrack(1f)
        node("achievement-first_step").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Получено"))
        node("achievement-no_borders").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "В процессе"))
        node("achievement-battle_shields_1000").performScrollTo().assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Скрыто"))
    }

    @Test fun hiddenAndOpenAchievementsHaveDifferentAccessibleContent(): Unit = launch("mixed", 2).use {
        fun row(id: String) = ui.onNodeWithTag("achievement-$id")
        row("first_step").assert(hasText("Первый шаг"))
        row("brevity").assert(hasText("15/15"))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Получено"))
        row("easy_wins_10").assert(hasText("9/30"))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "В процессе"))
        row("level_10").assert(hasText("2/10"))
        for (id in listOf("country_expert", "level_50", "level_100")) {
            row(id).assertTextEquals("Скрытое достижение").assert(hasStateDescription("Скрыто"))
            inCard(id, hasTestTag("achievement-icon")).assertExists()
            inCard(id, SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).assertDoesNotExist()
        }
        row("battle_shields_1000").assertTextEquals("Скрытое достижение")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Скрыто"))
        ui.onNodeWithText("Крушитель миров", useUnmergedTree = true).assertDoesNotExist()
        ui.onNodeWithText("0/1000", useUnmergedTree = true).assertDoesNotExist()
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
        val layout = textLayout(count)
        assertEquals("3/${Long.MAX_VALUE}", layout.layoutInput.text.text.filter { it.isDigit() || it == '/' })
        assertTrue(!layout.didOverflowHeight)
        assertEquals(layout.layoutInput.text.length, layout.getLineEnd(layout.lineCount - 1))
        // A centered line can have a nonzero offset within the wider measured paragraph.
        for (line in 0 until layout.lineCount) {
            val width = layout.getLineRight(line) - layout.getLineLeft(line)
            assertTrue(!layout.isLineEllipsized(line) && width <= layout.size.width + 1f)
        }
        val card = node("progress-mode-0").getUnclippedBoundsInRoot()
        val bounds = count.getUnclippedBoundsInRoot()
        assertTrue(bounds.left >= card.left && bounds.right <= card.right)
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
        val achievement = node("achievement-cities_1000")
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
        assertTextFits(ui.onNodeWithText("Свободный", useUnmergedTree = true))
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
        ui.onNodeWithText("Нет сыгранных игр").performScrollTo().assertIsDisplayed()
    }

    @Test fun modeSwitchResizesTheOpenPanelWithoutCollapsingIt(): Unit = launch("mixed").use {
        val mode = node("progress-mode-0")
        val battle = node("progress-mode-2")
        val firstAchievement = node("achievement-cities_1000")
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
