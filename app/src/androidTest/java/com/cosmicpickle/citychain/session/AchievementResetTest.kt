package com.cosmicpickle.citychain.session

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.data.scores.*
import com.cosmicpickle.citychain.data.settings.LastGameSettings
import com.cosmicpickle.citychain.data.settings.LastGameSettingsRepository
import com.cosmicpickle.citychain.data.statistics.*
import com.cosmicpickle.citychain.domain.model.GameLanguage
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AchievementResetTest {
    @get:Rule val ui = createEmptyComposeRule()
    @get:Rule val folder = TemporaryFolder()

    private fun node(tag: String) = ui.onNodeWithTag(tag)
    private fun visible(tag: String) = ui.waitUntil(15000) {
        ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    }

    @Test fun failedDeleteRecoversBeforeNextGame() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = HighScoresStorage.openDatabase(context, folder.root.resolve("retry.sqlite"))
        val seeds = HighScoresStorage.starters(context.resources)
        val scores = RoomHighScoresRepository(db, seeds)
        val job = SupervisorJob()
        val stats = StoredChains(PreferenceDataStoreFactory.create(scope = CoroutineScope(job + Dispatchers.IO),
            produceFile = { folder.root.resolve("retry.preferences_pb") }), 500)
        MenuTestHost.factory = GameViewModelFactory(TestSettings, scores,
            { AndroidGameRuntimeFactory(context) }, statistics = stats)
        try {
            runBlocking {
                scores.save("Old", 50000)
                stats.append("old", 123, mapOf("PL" to 10))
            }
            db.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_reset BEFORE DELETE ON high_scores " +
                "BEGIN SELECT RAISE(ABORT, 'test failure'); END")
            ActivityScenario.launch(MenuTestHost::class.java).use { activity ->
                visible("menu-scores")
                node("menu-scores").performClick()
                visible("clear-achievements")
                activity.onActivity {
                    it.model.coordinator.clearAchievements()
                    it.model.coordinator.clearAchievements()
                }
                ui.waitUntil(10000) { ui.onAllNodesWithText("Повторить").fetchSemanticsNodes().isNotEmpty() }
                runBlocking {
                    assertEquals("Old", scores.readTopTen().first().playerName)
                    assertEquals(listOf(123), stats.history().first())
                }
            }
            ActivityScenario.launch(MenuTestHost::class.java).use { activity ->
                ui.waitUntil(10000) { ui.onAllNodesWithText("Повторить").fetchSemanticsNodes().isNotEmpty() }
                node("menu-start").assertDoesNotExist()
                db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_reset")
                ui.onNodeWithText("Повторить").performClick()
                visible("menu-start")
                runBlocking {
                    assertEquals(seeds, scores.readTopTen())
                    assertTrue(scores.personalTopTen.first().isEmpty())
                    assertTrue(stats.history().first().isEmpty())
                }
                lateinit var model: GameViewModel
                activity.onActivity { model = it.model }
                ui.waitUntil(15000) { model.state.value.canStart }
                node("menu-start").performScrollTo().performClick()
                ui.waitUntil(60000) { model.state.value.canSubmit }
                // A session enters history only after an accepted player move.
                node("city-hint").performScrollTo().performClick()
                ui.waitUntil(15000) { model.state.value.draft.isNotBlank() && model.state.value.canSubmit }
                node("city-submit").performScrollTo().performClick()
                ui.waitUntil(30000) { model.state.value.session?.humanCorrectMoves == 1 && model.state.value.canSubmit }
                val length = model.state.value.session!!.history.moves.size
                model.coordinator.requestExit()
                visible("completion-confirm")
                node("completion-confirm").performScrollTo().performClick()
                visible("menu-start")
                assertEquals(listOf(length), runBlocking { stats.history().first() })
            }
        } finally {
            MenuTestHost.factory = null
            runBlocking { job.cancelAndJoin() }
            db.close()
        }
    }

    @Test fun localizedConfirmationAndPersistentReset() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val seeds = HighScoresStorage.starters(context.resources)
        val db = HighScoresStorage.openDatabase(context, folder.root.resolve("scores.sqlite"))
        val scores = RoomHighScoresRepository(db, seeds)
        val job = SupervisorJob()
        val stats = StoredChains(PreferenceDataStoreFactory.create(scope = CoroutineScope(job + Dispatchers.IO),
            produceFile = { folder.root.resolve("stats.preferences_pb") }), 500)
        val cases = listOf(
            Triple(GameLanguage.English, "Clear all records and statistics?", "Yes" to "No"),
            Triple(GameLanguage.Russian, "Очистить все рекорды и статистику?", "Да" to "Нет"),
            Triple(GameLanguage.Ukrainian, "Очистити всі рекорди та статистику?", "Так" to "Ні"),
        )
        try {
            cases.forEachIndexed { page, (language, question, answers) ->
                val settings = object : LastGameSettingsRepository by TestSettings {
                    override val settings = flowOf(LastGameSettings(language = language))
                    override suspend fun read() = settings.first()
                }
                MenuTestHost.factory = GameViewModelFactory(settings, scores,
                    { AndroidGameRuntimeFactory(context) }, statistics = stats)
                runBlocking {
                    scores.save("Player", 50000)
                    stats.append("game", 7, mapOf("PL" to 2))
                }
                ActivityScenario.launch(MenuTestHost::class.java).use { activity ->
                    visible("menu-scores")
                    node("clear-achievements").assertDoesNotExist()
                    node("menu-scores").performClick()
                    visible("clear-achievements")
                    node("scores-page-$page").performClick()
                    if (page == 0) {
                        visible("country-legend")
                        node("chain-chart").assertContentDescriptionContains("7", substring = true)
                    }
                    ui.waitForIdle()
                    val brush = node("clear-achievements")
                    val palette = node("theme-toggle")
                    lateinit var model: GameViewModel
                    activity.onActivity { model = it.model }
                    assertTrue(brush.fetchSemanticsNode().boundsInRoot.right <= palette.fetchSemanticsNode().boundsInRoot.left)
                    repeat(3) { attempt ->
                        val next = requireNotNull(model.theme.value).next()
                        palette.performClick()
                        ui.waitUntil(5000) { model.theme.value == next }
                        brush.performClick()
                        ui.onNodeWithText(question).assertIsDisplayed()
                        val yes = node("achievement-reset-yes").fetchSemanticsNode().boundsInRoot
                        val no = node("achievement-reset-no").fetchSemanticsNode().boundsInRoot
                        assertEquals(yes.width, no.width, 1f)
                        assertTrue(yes.bottom <= no.top)
                        when (attempt) {
                            0 -> ui.onNodeWithText(answers.second).performScrollTo().performClick()
                            1 -> instrumentation.uiAutomation.executeShellCommand("input keyevent 4").close()
                            else -> instrumentation.uiAutomation.executeShellCommand("input tap 10 100").close()
                        }
                        ui.waitUntil(5000) { ui.onAllNodesWithText(question).fetchSemanticsNodes().isEmpty() }
                        node("scores-page-$page").assertIsSelected()
                        runBlocking {
                            assertEquals("Player", scores.readTopTen().first().playerName)
                            assertEquals("Player", scores.personalTopTen.first().single().playerName)
                            assertEquals(listOf(7), stats.history().first())
                        }
                    }
                    brush.performClick()
                    val original = context.resources.configuration.orientation
                    var requested = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    if (page == 0) {
                        val landscape = original != Configuration.ORIENTATION_LANDSCAPE
                        activity.onActivity {
                            requested = it.requestedOrientation
                            it.requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                                else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        }
                        ui.waitUntil(10000) {
                            (context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) == landscape
                        }
                        ui.waitForIdle()
                    }
                    ui.onNodeWithText(question).assertIsDisplayed()
                    val theme = model.theme.value
                    ui.onNodeWithText(answers.first).performScrollTo().performClick()
                    ui.waitUntil(15000) { runBlocking { stats.history().first().isEmpty() } }
                    visible("scores-page-$page")
                    node("scores-page-$page").assertIsSelected()
                    assertEquals(theme, model.theme.value)
                    assertEquals(LastGameSettings(language = language), model.state.value.displayedSettings)
                    runBlocking {
                        assertEquals(seeds, scores.readTopTen())
                        assertTrue(scores.personalTopTen.first().isEmpty())
                        assertTrue(stats.countries.first().isEmpty())
                        assertEquals(Milestones(), stats.milestones.first())
                    }
                    if (page == 0) {
                        visible("country-legend")
                        node("chain-chart").assertContentDescriptionContains("No completed games", substring = true)
                        node("country-legend").assertContentDescriptionEquals("Gray means 0 answers.")
                        ui.onNodeWithTag("milestone-value-0", useUnmergedTree = true).assertTextEquals("No record")
                        activity.onActivity { it.requestedOrientation = requested }
                        ui.waitUntil(10000) { context.resources.configuration.orientation == original }
                        ui.waitForIdle()
                    }
                }
            }
        } finally {
            MenuTestHost.factory = null
            runBlocking { job.cancelAndJoin() }
            db.close()
        }
    }
}
