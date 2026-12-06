package com.example.citygame.design

import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.citygame.data.scores.HighScore
import com.example.citygame.data.settings.AppThemeMode
import com.example.citygame.domain.model.GameLanguage
import com.example.citygame.ui.localization.LocalGameLanguage
import com.example.citygame.ui.theme.LocalAppTheme
import java.io.File
import com.example.citygame.ui.menu.MenuDesignTheme
import com.example.citygame.ui.scores.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class HighScoresPresentationTest {
    @get:Rule val ui = createEmptyComposeRule()

    private fun withHost(fixture: String = "ready", block: (ActivityScenario<HighScoresPrototypeActivity>) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ActivityScenario.launch<HighScoresPrototypeActivity>(Intent(context, HighScoresPrototypeActivity::class.java)
            .putExtra("fixture", fixture)).use { scenario ->
            ui.onNodeWithText("Достижения").assertExists()
            block(scenario)
        }
    }

    private fun node(tag: String) = ui.onNodeWithTag(tag, useUnmergedTree = true)

    private fun capturePage(fileName: String) {
        ui.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val dir = File(instrumentation.targetContext.getExternalFilesDir(null), "score-pages")
        dir.mkdirs()
        // Let the pressed indication finish before capturing the rendered frame.
        android.os.SystemClock.sleep(450)
        val capture = instrumentation.uiAutomation.executeShellCommand("screencap -p")
        android.os.ParcelFileDescriptor.AutoCloseInputStream(capture).use { source ->
            File(dir, fileName).outputStream().use { target -> check(source.copyTo(target) > 0) }
        }
    }

    private fun layout(tag: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        node(tag).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }

    @Test fun wideNameKeepsBothBoardsInline() = withHost { scenario ->
        val mixed = HighScoresFixtures.mixed
        val short = mixed.copy(rows = mixed.rows.mapIndexed { i, row -> if (i == 3) HighScore("Max", row.score) else row })
        val data = androidx.compose.runtime.mutableStateOf(short)
        scenario.onActivity { activity -> activity.setContent {
            CompositionLocalProvider(LocalAppTheme provides AppThemeMode.Notebook) {
                MenuDesignTheme { HighScoresContent(data.value, {}, {}, personal = data.value) }
            }
        } }
        for ((page, prefix) in listOf("", "personal-").withIndex()) {
            node("scores-page-$page").performClick()
            ui.runOnIdle { data.value = short }
            val list = node("${prefix}scores-list")
            list.performScrollToIndex(0)
            fun bounds(id: String) = node("${prefix}score-$id").fetchSemanticsNode().boundsInRoot
            val height = bounds("0").height
            val capture = InstrumentationRegistry.getArguments().getString("captureMixed")
            if (capture != null) capturePage("$capture-$page-short.png")
            ui.runOnIdle { data.value = mixed }
            if (capture != null) capturePage("$capture-$page-wide.png")
            assertEquals("Short row height", height, bounds("0").height, 1f)
            val right = bounds("value-0").right
            val left = bounds("name-0").left
            for (i in listOf(0, 3, 9)) {
                list.performScrollToIndex(i)
                val name = bounds("name-$i")
                val score = bounds("value-$i")
                assertEquals(name.center.y, score.center.y, 1f)
                assertEquals(right, score.right, 1f)
                assertEquals(left, name.left, 1f)
                assertTrue(name.right <= score.left)
                assertFalse(layout("${prefix}score-value-$i").hasVisualOverflow)
                if (i == 3) {
                    node("${prefix}score-name-3").assertTextEquals(mixed.rows[3].playerName)
                    val text = layout("${prefix}score-name-3")
                    assertEquals(1, text.lineCount)
                    val needsEllipsis = text.multiParagraph.intrinsics.maxIntrinsicWidth > text.size.width
                    assertEquals(needsEllipsis, text.isLineEllipsized(0))
                }
            }
        }
    }

    @Test fun onlyExceptionalScoreMovesBelowName() = withHost { scenario ->
        val width = androidx.compose.runtime.mutableStateOf(280.dp)
        scenario.onActivity { activity -> activity.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                MenuDesignTheme {
                    HighScoresContent(HighScoresFixtures.state("extreme"), {}, {}, Modifier.width(width.value))
                }
            }
        } }
        fun bounds(id: String) = node("score-$id").fetchSemanticsNode().boundsInRoot
        assertTrue(bounds("name-0").bottom <= bounds("value-0").top)
        assertFalse(layout("score-value-0").hasVisualOverflow)
        assertEquals(bounds("name-1").center.y, bounds("value-1").center.y, 1f)
        ui.runOnIdle { width.value = 640.dp }
        assertEquals(bounds("name-0").center.y, bounds("value-0").center.y, 1f)
    }

    @Test fun swipeBothWaysAndSelectAccessibleDots() = withHost { _ ->
        val first = node("scores-page-0")
        val second = node("scores-page-1")
        val third = node("scores-page-2")
        first.assertIsSelected().assertContentDescriptionEquals("Общие, страница 1 из 3")
        second.assertIsNotSelected().assertContentDescriptionEquals("Личные, страница 2 из 3")
        third.assertIsNotSelected().assertContentDescriptionEquals("Статистика, страница 3 из 3")
        for (dot in listOf(first, second, third)) {
            dot.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).assertHasClickAction()
        }
        val bounds = first.fetchSemanticsNode().boundsInRoot
        assertTrue(bounds.right <= second.fetchSemanticsNode().boundsInRoot.left)
        assertTrue(second.fetchSemanticsNode().boundsInRoot.right <= third.fetchSemanticsNode().boundsInRoot.left)
        node("scores-pager").performTouchInput { swipeLeft() }
        second.assertIsSelected()
        ui.onNodeWithText("Личные").assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        node("scores-list").assertIsNotDisplayed()
        node("personal-score-0").assertDoesNotExist()
        node("scores-pager").performTouchInput { swipeLeft() }
        third.assertIsSelected()
        second.assertIsNotSelected()
        ui.onNodeWithText("Статистика").assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        node("scores-pager").performTouchInput { swipeLeft() }
        third.assertIsSelected()
        node("scores-pager").performTouchInput { swipeRight() }
        second.assertIsSelected()
        node("scores-pager").performTouchInput { swipeRight() }
        first.assertIsSelected()
        ui.onNodeWithText("Общие").assertIsDisplayed()
        assertEquals(bounds, first.fetchSemanticsNode().boundsInRoot)
        // A hardware Tab leaves touch mode so the selectable control can take focus.
        val input = InstrumentationRegistry.getInstrumentation()
        input.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_TAB)
        second.performSemanticsAction(SemanticsActions.RequestFocus).assertIsFocused()
        input.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_ENTER)
        second.assertIsSelected()
        first.performTouchInput { click() }
        first.assertIsSelected()
    }

    @Test fun localizedPagesAndThemes() = withHost { scenario ->
        val cases = listOf(
            Triple(GameLanguage.English, AppThemeMode.Light, listOf("Overall", "Personal", "Statistics")),
            Triple(GameLanguage.Russian, AppThemeMode.Dark, listOf("Общие", "Личные", "Статистика")),
            Triple(GameLanguage.Ukrainian, AppThemeMode.Notebook, listOf("Загальні", "Особисті", "Статистика")),
        )
        for ((language, theme, titles) in cases) {
            scenario.onActivity { activity -> activity.setContent {
                CompositionLocalProvider(LocalGameLanguage provides language, LocalAppTheme provides theme) {
                    MenuDesignTheme { HighScoresContent(HighScoresFixtures.state("ready"), {}, {}, personal = HighScoresFixtures.personal) }
                }
            } }
            val screen = when (language.code) {
                "en" -> "Achievements"
                "uk" -> "Досягнення"
                else -> "Достижения"
            }
            titles.forEachIndexed { index, title ->
                val dot = node("scores-page-$index")
                dot.performClick()
                dot.assertIsSelected()
                node("app-bar-title").assertTextEquals(screen)
                val position = when (language.code) {
                    "en" -> "page ${index + 1} of 3"
                    "uk" -> "сторінка ${index + 1} із 3"
                    else -> "страница ${index + 1} из 3"
                }
                dot.assertContentDescriptionEquals("$title, $position")
                val heading = ui.onNodeWithText(title).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                val pager = node("scores-pager").fetchSemanticsNode().boundsInRoot
                assertEquals(pager.center.x, heading.center.x, 1f)
                if (index == 0) {
                    node("scores-list").performScrollToIndex(9)
                    val last = node("score-9").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                    assertTrue(last.bottom <= dot.fetchSemanticsNode().boundsInRoot.top)
                    node("scores-list").performScrollToIndex(0)
                } else if (index == 1) {
                    node("scores-list").assertIsNotDisplayed()
                    val list = node("personal-scores-list")
                    list.performScrollToIndex(2)
                    ui.onNodeWithTag("personal-score-2").assert(hasText("Олена")).assert(hasText("1750"))
                    list.performScrollToIndex(3)
                    ui.onNodeWithTag("personal-score-3").assert(hasText("Олена")).assert(hasText("1750"))
                    list.performScrollToIndex(9)
                    val last = node("personal-score-9").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                    assertTrue(last.bottom <= dot.fetchSemanticsNode().boundsInRoot.top)
                    list.performScrollToIndex(0)
                } else {
                    node("scores-list").assertIsNotDisplayed()
                    node("personal-scores-list").assertIsNotDisplayed()
                }
                if (InstrumentationRegistry.getArguments().getString("captureScores") == "true") {
                    capturePage("${language.code}-$index.png")
                }
            }
        }
    }

    @Test fun statisticsStaysEmptyAcrossBothReadStates() = withHost { scenario ->
        val data = androidx.compose.runtime.mutableStateOf<HighScoresUiState>(HighScoresUiState.Loading)
        scenario.onActivity { activity -> activity.setContent {
            MenuDesignTheme { HighScoresContent(data.value, {}, {}, personal = data.value) }
        } }
        node("scores-page-2").performClick()
        for (value in listOf(HighScoresUiState.Loading, HighScoresUiState.Error, HighScoresFixtures.mixed)) {
            ui.runOnIdle { data.value = value }
            node("scores-page-2").assertIsSelected()
            ui.onNodeWithText("Статистика").assertIsDisplayed()
            node("scores-list").assertIsNotDisplayed()
            node("personal-scores-list").assertIsNotDisplayed()
            for (text in listOf("Загрузка рекордов…", "Не удалось прочитать рекорды", "Повторить чтение рекордов")) {
                ui.onNodeWithText(text).assertIsNotDisplayed()
            }
        }
    }

    @Test fun personalRetryAndSingleLongNameStayOnSecondPage() = withHost { scenario ->
        var retries = 0
        val personal = androidx.compose.runtime.mutableStateOf<HighScoresUiState>(HighScoresUiState.Loading)
        scenario.onActivity { activity -> activity.setContent {
            MenuDesignTheme {
                HighScoresContent(HighScoresFixtures.state("ready"), {}, { error("Wrong retry") },
                    personal = personal.value, onRetryPersonal = { retries++ })
            }
        } }
        node("scores-page-1").performClick()
        ui.onNodeWithText("Загрузка рекордов…").assertIsDisplayed()
        ui.runOnIdle { personal.value = HighScoresUiState.Error }
        ui.onNodeWithText("Повторить чтение рекордов").performScrollTo().performClick()
        val name = "界".repeat(20)
        ui.runOnIdle {
            assertEquals(1, retries)
            personal.value = HighScoresUiState.Ready(listOf(HighScore(name, Long.MAX_VALUE)))
        }
        node("scores-page-1").assertIsSelected()
        ui.onNodeWithTag("personal-score-0").assert(hasText(name)).assert(hasText(Long.MAX_VALUE.toString()))
        node("personal-score-1").assertDoesNotExist()
        node("scores-page-0").performClick()
        node("score-name-0").assertTextEquals("ACE")
    }

    @Test fun configuredScoresRemainReadableWhenScrolling() = withHost { _ ->
        val capture = InstrumentationRegistry.getArguments().getString("captureScores") == "true"
        val expected = listOf(21000, 18000, 15600, 13200, 10800, 9000, 7200, 5400, 3600, 1800)
        expected.forEachIndexed { index, points ->
            node("scores-list").performScrollToIndex(index)
            val tag = "score-value-$index"
            node(tag).assertIsDisplayed().assertTextEquals(points.toString())
            assertFalse(layout(tag).hasVisualOverflow)
            if (capture && (index == 0 || index == expected.lastIndex)) capturePage("thresholds-$index.png")
        }
        node("scores-page-1").performClick()
        node("personal-score-0").assertDoesNotExist()
    }

    @Test fun tenRowsFitAndColumnsAlign() = withHost { scenario ->
        // This assertion needs the Standard viewport. The scrolling test above uses
        // the actual device dimensions, including screens shorter than ten rows.
        scenario.onActivity { activity -> activity.setContent {
            BoxWithConstraints {
                val density = minOf(constraints.maxWidth / 393f, constraints.maxHeight / 852f)
                CompositionLocalProvider(LocalDensity provides Density(density, 1f)) {
                    MenuDesignTheme {
                        HighScoresContent(HighScoresFixtures.state("ready"), {}, {}, Modifier.size(393.dp, 852.dp))
                    }
                }
            }
        } }
        val names = (0..9).map { node("score-name-$it").assertIsDisplayed().fetchSemanticsNode().boundsInRoot }
        val scores = (0..9).map { node("score-value-$it").assertIsDisplayed().fetchSemanticsNode().boundsInRoot }
        names.forEach { assertEquals(names[0].left, it.left, .5f) }
        scores.forEach { assertEquals(scores[0].right, it.right, .5f) }
        names.zipWithNext().forEach { (a,b) -> assertTrue(a.bottom < b.top) }
        names.zip(scores).forEach { (a,b) -> assertTrue(a.right <= b.left) }
        ui.onNodeWithTag("scores-list").assert(SemanticsMatcher("All baseline rows fit") {
            it.config[SemanticsProperties.VerticalScrollAxisRange].maxValue() == 0f
        })
    }

    @Test fun duplicateRowsAreSeparateAndSnapshotsKeepSourceOrder() = withHost("duplicates") { scenario ->
        node("score-name-0").assertTextEquals("SAME")
        node("score-name-1").assertTextEquals("SAME")
        node("score-place-0").assertTextEquals("1.")
        node("score-place-1").assertTextEquals("2.")
        val rows = listOf(HighScore("LOW", 1), HighScore("HIGH", Long.MAX_VALUE), HighScore("LOW", 1))
        scenario.onActivity { it.setContent {
            MenuDesignTheme { HighScoresContent(HighScoresUiState.Ready(rows), {}, {}) }
        } }
        node("score-name-0").assertTextEquals("LOW")
        node("score-value-1").assertTextEquals(Long.MAX_VALUE.toString())
        node("score-name-2").assertTextEquals("LOW")
        node("score-3").assertDoesNotExist()
    }

    @Test fun errorAndLoadingAreExplicitAndRetryIsLocal() = withHost("error") { scenario ->
        ui.onNodeWithText("Не удалось прочитать рекорды").assertExists()
        node("scores-page-1").performClick()
        ui.onNodeWithText("Повторить чтение рекордов").assertIsNotDisplayed()
        node("scores-page-0").performClick()
        ui.onNodeWithText("Повторить чтение рекордов").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("scores-list").assertDoesNotExist()
        ui.onNodeWithText("Повторить чтение рекордов").assertHeightIsAtLeast(48.dp).performClick()
        ui.waitUntil(5000) { ui.onAllNodesWithTag("scores-list").fetchSemanticsNodes().isNotEmpty() }
        node("score-name-0").assertTextEquals("ACE")
        scenario.onActivity { assertEquals("Retry", it.lastEvent) }
    }

    @Test fun loadingHasNavigationWithoutAFakeBoard() = withHost("loading") { _ ->
        ui.onNodeWithText("Загрузка рекордов…").assertExists()
        node("scores-page-1").performClick()
        ui.onNodeWithText("Личные").assertIsDisplayed()
        ui.onNodeWithText("Загрузка рекордов…").assertIsNotDisplayed()
        ui.onNodeWithTag("scores-list").assertDoesNotExist()
        ui.onNodeWithContentDescription("В главное меню").assertIsEnabled()
    }

    @Test fun headerAndRowsHaveAccessibleSemantics() = withHost { _ ->
        ui.onNodeWithText("Достижения").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        ui.onNodeWithContentDescription("В главное меню").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        ui.onNodeWithTag("score-0").assert(hasText("1.")).assert(hasText("ACE")).assert(hasText("21000"))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
    }

    @Test fun backInvokesNavigation() = withHost { scenario ->
        lateinit var host: HighScoresPrototypeActivity
        scenario.onActivity { host = it }
        ui.onNodeWithContentDescription("В главное меню").performClick()
        ui.waitUntil(5000) { host.isFinishing }
        assertEquals("Back", host.lastEvent)
    }

    @Test fun largeFontPreservesFullExtremeValuesAndLastRow() = withHost { scenario ->
        for (scale in listOf(1.3f, 2f)) {
            scenario.onActivity { activity -> activity.setContent {
                val density = LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(density, scale)) {
                    MenuDesignTheme { HighScoresContent(HighScoresUiState.Ready(List(10) { HighScore("界".repeat(20), Long.MAX_VALUE) }), {}, {}) }
                }
            } }
            // A new font scale preserves LazyColumn's scroll position; inspect the first row explicitly.
            ui.onNodeWithTag("scores-list").performScrollToIndex(0)
            node("score-name-0").assertTextEquals("界".repeat(20))
            node("score-value-0").assertTextEquals(Long.MAX_VALUE.toString())
            for (tag in listOf("score-name-0", "score-value-0")) {
                val layouts = mutableListOf<TextLayoutResult>()
                node(tag).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                assertTrue(layouts.isNotEmpty())
                if (tag == "score-name-0") {
                    assertEquals(1, layouts.single().lineCount)
                    assertTrue(layouts.single().isLineEllipsized(0))
                } else assertFalse("Clipped $tag at $scale", layouts.single().hasVisualOverflow)
            }
            val name = node("score-name-0").fetchSemanticsNode().boundsInRoot
            val value = node("score-value-0").fetchSemanticsNode().boundsInRoot
            assertTrue(name.bottom <= value.top)
            ui.onNodeWithTag("scores-list").performScrollToIndex(9)
            node("score-9").assertIsDisplayed()
            ui.onNodeWithContentDescription("В главное меню").assertIsDisplayed()
        }
    }

    @Test fun inlineRowPreservesWideNamesAndScoreAtLargeFont() = withHost { scenario ->
        scenario.onActivity { activity -> activity.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 1.3f)) {
                MenuDesignTheme { HighScoresContent(HighScoresUiState.Ready(listOf(HighScore("李🌻", 88))), {}, {}) }
            }
        } }
        val name = node("score-name-0").assertTextEquals("李🌻").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val score = node("score-value-0").assertTextEquals("88").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(name.right <= score.left)
        node("score-place-0").assertTextEquals("1.").assertIsDisplayed()
    }

    @Test fun smallHeightAllowsScrollingWithoutMovingAppBar() = withHost { scenario ->
        scenario.onActivity { activity -> activity.setContent {
            MenuDesignTheme {
                Box(Modifier.fillMaxWidth().height(300.dp)) {
                    HighScoresContent(HighScoresFixtures.state("ready"), {}, {}, personal = HighScoresFixtures.personal)
                }
            }
        } }
        val top = ui.onNodeWithContentDescription("В главное меню").fetchSemanticsNode().boundsInRoot
        ui.onNodeWithTag("scores-list").performScrollToIndex(9)
        node("score-9").assertIsDisplayed()
        val last = node("score-9").fetchSemanticsNode().boundsInRoot
        node("scores-page-1").performClick()
        node("personal-score-0").assertIsDisplayed()
        node("personal-scores-list").performScrollToIndex(5)
        val fifth = node("personal-score-5").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        node("scores-page-2").performClick()
        ui.onNodeWithText("Статистика").assertIsDisplayed()
        node("scores-page-0").performClick()
        assertEquals(last, node("score-9").fetchSemanticsNode().boundsInRoot)
        node("scores-page-1").performClick()
        assertEquals(fifth, node("personal-score-5").fetchSemanticsNode().boundsInRoot)
        assertEquals(top, ui.onNodeWithContentDescription("В главное меню").fetchSemanticsNode().boundsInRoot)
    }
}
