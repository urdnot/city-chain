package com.cosmicpickle.citychain.session

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.data.catalog.AndroidCatalogProvider
import com.cosmicpickle.citychain.data.statistics.StoredChains
import com.cosmicpickle.citychain.data.statistics.PlayerProgress
import com.cosmicpickle.citychain.data.statistics.SessionXpRules
import com.cosmicpickle.citychain.domain.model.GameLanguage
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CountrySessionTest {
    @get:Rule val ui = createEmptyComposeRule()
    @get:Rule val folder = TemporaryFolder()

    @Test fun unnamedExitPersistsRealCatalogCountryAcrossReopen() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = folder.root.resolve("stats.preferences_pb")
        fun open(job: Job) = StoredChains(PreferenceDataStoreFactory.create(
            scope = CoroutineScope(job + Dispatchers.IO), produceFile = { file }), 500, SessionXpRules.from(context.resources))
        val job = SupervisorJob()
        val repo = open(job)
        val language = GameLanguage.Russian
        lateinit var code: String
        var earnedXp = 0L
        MenuTestHost.factory = GameViewModelFactory(TestSettings,
            { AndroidGameRuntimeFactory(context) {
                com.cosmicpickle.citychain.domain.ai.KotlinRandomSource(kotlin.random.Random(42))
            } }, statistics = repo)
        try {
            ActivityScenario.launch(MenuTestHost::class.java).use { activity ->
                lateinit var model: GameViewModel
                activity.onActivity { model = it.model }
                ui.waitUntil(30000) { model.state.value.canStart }
                ui.onNodeWithTag("menu-start").performScrollTo().performClick()
                ui.waitUntil(60000) { model.state.value.canSubmit }
                val session = requireNotNull(model.state.value.session)
                val answer = AndroidCatalogProvider(context).getOrOpen(language).use { owner ->
                    owner.read {
                        owner.query("""SELECT displayName, countryCode FROM city_names JOIN cities ON cities.id=cityId
                            WHERE language=? AND firstLetter=? AND cityId<>?
                            GROUP BY normalizedKey HAVING count(*)=1 AND max(isCanonical)=1
                            ORDER BY familiarityRank DESC LIMIT 1""",
                            arrayOf(language.code, session.requiredFirstLetter.toString(), session.history.moves.first().cityId)
                        ).use { rows ->
                            check(rows.moveToFirst())
                            code = rows.getString(1)
                            rows.getString(0)
                        }
                    }
                }
                ui.onNodeWithTag("city-input").performScrollTo().performTextReplacement(answer)
                ui.onNodeWithTag("city-submit").performScrollTo().performClick()
                ui.waitUntil(30000) { model.state.value.session?.humanCorrectMoves == 1 && model.state.value.canSubmit }
                assertTrue(runBlocking { repo.countries.first().isEmpty() })
                model.coordinator.pauseGame()
                ui.waitUntil(10000) { model.state.value.paused }
                assertEquals(PlayerProgress(), runBlocking { repo.progress.first() })
                model.coordinator.resumeGame()
                ui.waitUntil(10000) { model.state.value.canSubmit }
                model.coordinator.requestExit()
                ui.waitUntil(10000) { model.state.value.completion != null }
                ui.onNodeWithTag("completion-confirm").performScrollTo().performClick()
                ui.waitUntil(15000) { model.state.value.route == SessionRoute.Results }
                val result = requireNotNull(model.state.value.results)
                assertTrue(result.score > 0)
                earnedXp = result.score / 50 * 10
                assertEquals(earnedXp, result.reward?.totalXp)
                ui.onNodeWithTag("results-score").assertIsDisplayed()
                ui.onNodeWithTag("results-exit").performClick()
                ui.waitUntil(10000) { model.state.value.route == SessionRoute.Menu }
                ui.onNodeWithTag("menu-scores").performClick()
                ui.onNodeWithTag("progress-level").assertTextEquals("Уровень 1")
                ui.onNodeWithTag("achievement-page-1").performClick()
                ui.onNodeWithTag("statistics-page").assertExists()
            }
        } finally {
            MenuTestHost.factory = null
            runBlocking { job.cancelAndJoin() }
        }
        val reopened = SupervisorJob()
        try {
            val saved = open(reopened)
            assertEquals(mapOf(code to 1L), runBlocking { saved.countries.first() })
            assertEquals(listOf(3), runBlocking { saved.history().first() })
            assertEquals(PlayerProgress(totalXp = earnedXp), runBlocking { saved.progress.first() })
            val records = runBlocking { saved.milestones.first() }
            assertEquals(3, records.chain)
            assertEquals(1, records.countries)
            assertEquals("ru", records.name!!.language)
            assertTrue(records.fastestNanos!! >= 0)
            assertTrue(records.kilometers!! > 0)
            assertTrue(records.score!! > 0)
        } finally { runBlocking { reopened.cancelAndJoin() } }
    }
}
