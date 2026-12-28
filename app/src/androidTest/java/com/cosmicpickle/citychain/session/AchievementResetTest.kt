package com.cosmicpickle.citychain.session

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.espresso.action.ViewActions
import androidx.test.espresso.matcher.RootMatchers
import androidx.test.espresso.matcher.ViewMatchers
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.data.settings.*
import com.cosmicpickle.citychain.data.statistics.*
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.domain.model.Difficulty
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

    @Test fun localizedConfirmationAndPersistentReset() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for (language in listOf(GameLanguage.Russian, GameLanguage.English, GameLanguage.Ukrainian)) {
            val job = SupervisorJob()
            val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(job + Dispatchers.IO),
                produceFile = { folder.root.resolve("stats-${language.code}.preferences_pb") })
            val stats = StoredChains(store, 500)
            val settings = object : LastGameSettingsRepository {
                override val settings = flowOf(LastGameSettings(language = language))
                override suspend fun read() = LastGameSettings(language = language)
                override suspend fun setDifficulty(difficulty: Difficulty) = Unit
                override suspend fun setLanguage(language: GameLanguage) = Unit
            }
            MenuTestHost.factory = GameViewModelFactory(settings, { AndroidGameRuntimeFactory(context) }, statistics = stats)
            try {
                val progress = PlayerProgress(1000, mapOf(Difficulty.Easy to 1L), mapOf("first_step" to AchievementProgress(1, true)))
                runBlocking {
                    stats.append("game", 7, mapOf("PL" to 2), Milestones(chain = 7, score = 400))
                    stats.writeProgress(progress)
                }
                ActivityScenario.launch(MenuTestHost::class.java).use { activity ->
                    visible("menu-scores")
                    node("menu-scores").performClick()
                    visible("clear-achievements")
                    node("achievement-page-0").assertIsSelected()
                    if (language == GameLanguage.English) node("achievement-page-1").performClick()
                    val question = when (language) {
                        GameLanguage.English -> "Clear all progress and statistics?"
                        GameLanguage.Ukrainian -> "Очистити весь прогрес і статистику?"
                        else -> "Очистить весь прогресс и статистику?"
                    }
                    node("clear-achievements").performClick()
                    ui.onNodeWithText(question).assertIsDisplayed()
                    node("achievement-reset-no").performClick()
                    assertEquals(listOf(7), runBlocking { stats.history().first() })
                    assertEquals(progress, runBlocking { stats.progress.first() })
                    node("clear-achievements").performClick()
                    ui.onNodeWithText(question).assertIsDisplayed()
                    Espresso.onView(ViewMatchers.isRoot()).inRoot(RootMatchers.isDialog())
                        .perform(ViewActions.pressBack())
                    ui.onNodeWithText(question).assertDoesNotExist()
                    assertEquals(progress, runBlocking { stats.progress.first() })
                    node("clear-achievements").performClick()
                    ui.onNodeWithText(question).assertIsDisplayed()
                    activity.recreate()
                    node("achievement-reset-yes").performClick()
                    ui.waitUntil(10000) { runBlocking { stats.history().first().isEmpty() } }
                    assertTrue(runBlocking { stats.countries.first().isEmpty() })
                    assertEquals(Milestones(), runBlocking { stats.milestones.first() })
                    assertEquals(PlayerProgress(), runBlocking { stats.progress.first() })
                }
                ActivityScenario.launch(MenuTestHost::class.java).use {
                    visible("menu-scores")
                    assertTrue(runBlocking { stats.history().first().isEmpty() })
                    assertEquals(PlayerProgress(), runBlocking { stats.progress.first() })
                }
            } finally { MenuTestHost.factory = null; runBlocking { job.cancelAndJoin() } }
        }
    }

    @Test fun failedResetCanRetryAndPreservesDataUntilCommit() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val job = SupervisorJob()
        val backing = PreferenceDataStoreFactory.create(scope = CoroutineScope(job + Dispatchers.IO),
            produceFile = { folder.root.resolve("retry.preferences_pb") })
        var fail = false
        val store = object : DataStore<Preferences> by backing {
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                if (fail) throw java.io.IOException("Test reset failure")
                return backing.updateData(transform)
            }
        }
        val stats = StoredChains(store, 500)
        MenuTestHost.factory = GameViewModelFactory(TestSettings, { AndroidGameRuntimeFactory(context) }, statistics = stats)
        try {
            val progress = PlayerProgress(1700, mapOf(Difficulty.Medium to 7L))
            runBlocking {
                stats.append("old", 123, mapOf("PL" to 10))
                stats.writeProgress(progress)
            }
            ActivityScenario.launch(MenuTestHost::class.java).use {
                visible("menu-scores")
                node("menu-scores").performClick()
                visible("clear-achievements")
                fail = true
                node("clear-achievements").performClick()
                node("achievement-reset-yes").performClick()
                visible("achievement-reset-retry")
                assertEquals(listOf(123), runBlocking { stats.history().first() })
                assertEquals(progress, runBlocking { stats.progress.first() })
                fail = false
                node("achievement-reset-retry").performClick()
                ui.waitUntil(10000) { runBlocking { stats.history().first().isEmpty() } }
                assertEquals(PlayerProgress(), runBlocking { stats.progress.first() })
            }
        } finally { MenuTestHost.factory = null; runBlocking { job.cancelAndJoin() } }
    }
}
