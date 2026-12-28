package com.cosmicpickle.citychain.session

import com.cosmicpickle.citychain.domain.scoring.ScoreTargets

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.MotionEvent
import android.view.InputDevice
import android.view.ViewTreeObserver
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.byteArrayPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.*
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.data.settings.*
import com.cosmicpickle.citychain.data.statistics.AchievementProgress
import com.cosmicpickle.citychain.data.statistics.PlayerProgress
import com.cosmicpickle.citychain.data.statistics.SessionOutcome
import com.cosmicpickle.citychain.data.statistics.SessionXpRules
import com.cosmicpickle.citychain.data.statistics.StoredChains
import com.cosmicpickle.citychain.domain.ai.RandomSource
import com.cosmicpickle.citychain.domain.catalog.*
import com.cosmicpickle.citychain.domain.engine.*
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.search.InMemoryPlayerCitiesLookup
import com.cosmicpickle.citychain.ui.completion.CompletionHandoffTrace
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.UUID
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicBoolean

class CompletionActivityTest {
    @get:Rule val ui = createEmptyComposeRule()
    @get:Rule val folder = TemporaryFolder()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    internal class Settings(mode: Difficulty) : LastGameSettingsRepository {
        override val settings = MutableStateFlow(LastGameSettings(mode, GameLanguage.Russian))
        override suspend fun read() = settings.value
        override suspend fun setDifficulty(difficulty: Difficulty): Unit = error("Continuation must not write settings")
        override suspend fun setLanguage(language: GameLanguage): Unit = error("No language change")
    }
    internal class Runtime(private val hintCost: Int = 0, private val emptyHints: Boolean = false,
        private val answerRanks: Map<String, Double> = emptyMap(),
        private val battleRules: BattleRules? = null,
        private val extendedBattle: Boolean = false,
        // Freeze active time unless a test explicitly advances it.
        val clock: () -> Long = { 0L }) : GameRuntimeFactory {
        val commands = CopyOnWriteArrayList<EngineCommand>()
        val closes = AtomicInteger()
        var before: (EngineCommand) -> Unit = {}
        var beforeClose: () -> Unit = {}
        var replyDelay: AiReplyDelay = RandomAiReplyDelay()
        var actions: ActionRewards? = null
        override fun actionRewards() = actions
        override fun open(settings: LastGameSettings, cancellation: OperationCancellation): GameRuntime {
            fun candidate(id: String, name: String, difficulty: Int) = AICandidate(
                City(id, mapOf(GameLanguage.Russian to CityNames(name))), CityGameplayData(id, settings.language, difficulty, answerRanks[name] ?: 0.0))
            val replies = listOf("Ава", "Ага", "Ада") + (if (answerRanks.isEmpty()) emptyList() else listOf("Ажа", "Аза")) +
                (if (extendedBattle) listOf("Вава") else emptyList())
            val human = listOf("Аба", "Ана", "Аса", "Ата") + (if (extendedBattle) listOf("Арков") else emptyList())
            val entries = listOf(candidate("start", "Москва", 1)) +
                replies.mapIndexed { i, name -> candidate("app-$i", name, 3) } +
                human.mapIndexed { i, name -> candidate("human-$i", name, 3) }
            val memory = InMemoryAICitiesStore(entries, "completion")
            var searchingHint = false
            val ai = object : AICitiesStore by memory {
                override fun visitCandidates(query: AICandidateQuery, consume: (AICandidate) -> Unit) {
                    if (searchingHint && emptyHints) return
                    memory.visitCandidates(query) {
                        if (if (query.requiredFirstLetter == null) it.cityId == "start" else it.cityId.startsWith("app-")) consume(it)
                    }
                }
            }
            val engine = GameEngine(ScoreTargets(100, 5000, 16500), InMemoryPlayerCitiesLookup(entries.map { City(it.cityId, mapOf(settings.language to CityNames(it.canonicalName))) }, "completion"), memory, ai, RandomSource { if (battleRules == null) .99 else 0.0 }, "rules", com.cosmicpickle.citychain.domain.language.GameLanguageProfiles.russian.copy(rulesVersion = "rules"),
                actionRewards = actions, battleRules = battleRules ?: BattleRules())
            return object : GameRuntime {
                override val config = SessionConfig(settings.language, settings.difficulty, "rules", "completion", hintCostPoints = hintCost,
                    battle = battleRules != null && settings.difficulty == Difficulty.Hard)
                override fun restore(saved: SessionCheckpoint, cancellation: OperationCancellation): GameSession {
                    cancellation.throwIfCancelled()
                    return engine.restore(saved)
                }
                override fun execute(command: EngineCommand, cancellation: OperationCancellation): EngineResult {
                    commands.add(command); before(command); cancellation.throwIfCancelled()
                    searchingHint = command is EngineCommand.RequestCityHint
                    return engine.execute(command)
                }
                override fun readGameplay(cityIds: List<String>, cancellation: OperationCancellation) = cityIds.map { id -> memory.find(id)!! }
                override fun close() { beforeClose(); closes.incrementAndGet() }
            }
        }
    }
    private class Factory(val settings: LastGameSettingsRepository, val runtime: Runtime,
        private val savedGames: SavedPartyStore?, private val statistics: StoredChains? = null) : ViewModelProvider.Factory {
        val workers = mutableListOf<TrackedWorker>()
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val worker = TrackedWorker().also { workers.add(it) }
            @Suppress("UNCHECKED_CAST")
            return GameViewModel { GameCoordinator(it, settings, runtime, worker,
                nanoTime = runtime.clock, aiReplyDelay = runtime.replyDelay, statistics = statistics)
                .also { coordinator -> savedGames?.let(coordinator::attachSavedGames) } } as T
        }
    }
    private fun waitState(model: GameViewModel, predicate: (AppSessionState) -> Boolean) {
        ui.waitUntil(20000) { predicate(model.state.value) }; ui.waitForIdle()
        if (model.state.value.completion != null) {
            ui.waitUntil(10000) { ui.onAllNodesWithTag("completion-dialog").fetchSemanticsNodes().size == 1 }
            ui.waitForIdle()
        }
    }
    private fun withGame(mode: Difficulty = Difficulty.Hard, runtime: Runtime = Runtime(), settings: LastGameSettingsRepository = Settings(mode),
        savedGames: SavedPartyStore? = null,
        statistics: StoredChains? = null,
        action: (ActivityScenario<MenuTestHost>, GameViewModel, Factory) -> Unit) {
        val factory = Factory(settings, runtime, savedGames, statistics); MenuTestHost.factory = factory
        try {
            ActivityScenario.launch(MenuTestHost::class.java).use { scenario ->
                lateinit var model: GameViewModel
                scenario.onActivity { model = it.model; it.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
                waitState(model) { it.canStart }; ui.onNodeWithText("Новая игра").performClick()
                waitState(model) { it.canSubmit }; action(scenario, model, factory)
            }
        } finally { MenuTestHost.factory = null; factory.workers.forEach { it.awaitClosed() } }
    }

    @Test fun classicResultsKeepTheirRewardThroughRotationAndBackground() =
        withExperienceStores { stats, party ->
            withGame(Difficulty.Easy, savedGames = SavedPartyStore(party), statistics = stats) { scenario, model, _ ->
                submit(model, "Аба")
                waitState(model) { it.completion?.kind == CompletionKind.LevelWin }
                ui.mainClock.autoAdvance = false
                try {
                    ui.onNodeWithTag("completion-confirm").performScrollTo().performClick()
                    waitState(model) { it.route == SessionRoute.Results }
                    ui.mainClock.advanceTimeBy(120)
                    ui.onNodeWithTag("results-exit").assertIsDisplayed()
                    ui.onNodeWithTag("results-bonuses-title").assertTextEquals("Бонусы")
                    ui.onNodeWithTag("results-achievements-title").assertDoesNotExist()
                    ui.onNodeWithTag("results-achievement-first_step").assertDoesNotExist()
                    ui.onNodeWithText("Награда за победу", useUnmergedTree = true).assertDoesNotExist()
                    scenario.moveToState(Lifecycle.State.CREATED)
                    scenario.moveToState(Lifecycle.State.RESUMED)
                    ui.mainClock.advanceTimeBy(60)
                    ui.onNodeWithText("Награда за победу", useUnmergedTree = true).assertExists()
                    ui.onNodeWithTag("results-achievement-first_step").assertExists()
                    ui.onNodeWithTag("results-xp").assertExists()
                } finally { ui.mainClock.autoAdvance = true }
                rotateAndAwaitDraw(scenario, true)
                ui.onAllNodesWithTag("results-achievement-first_step").assertCountEquals(1)
                assertRewards(model, stats, 120, 100, SessionOutcome.Victory)
                ui.onNodeWithText("Награда за победу", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
                ui.onNodeWithTag("results-exit").assertIsDisplayed().performClick()
                waitState(model) { it.canStart }
                assertProgressPage(model, 1_070, 2, 930)
            }
        }

    @Test fun awardedResourcesMatchTheNextGamesAndReset() =
        withExperienceStores { stats, party ->
            val initial = PlayerProgress(totalXp = stats.xpRules!!.levels.thresholds[49] - 1, achievements = mapOf(
                "survival_wins_10" to AchievementProgress(29),
                "battle_wins_10" to AchievementProgress(10, true),
                "no_borders" to AchievementProgress(50, true),
                "easy_change_of_course" to AchievementProgress(1, true),
            ))
            runBlocking { stats.writeProgress(initial) }
            fun engine(mode: Difficulty) = Runtime(battleRules = if (mode == Difficulty.Hard) BattleRules() else null)
                .apply { actions = ActionRewards(); replyDelay = AiReplyDelay {} }
            withGame(Difficulty.Medium, engine(Difficulty.Medium), savedGames = SavedPartyStore(party),
                statistics = stats) { _, model, _ ->
                assertEquals(4, model.state.value.session!!.survival!!.lives)
                assertEquals(ActionStock(1, 1, 1, 0), model.state.value.session!!.actions.stock)
                for (name in listOf("Аба", "Ана", "Аса", "Ата")) submit(model, name)
                waitState(model) { it.completion?.kind == CompletionKind.FullWin }
                ui.onNodeWithTag("completion-confirm").performScrollTo().performClick()
                waitState(model) { it.route == SessionRoute.Results }
                val ids = model.state.value.results!!.newAchievementIds
                assertTrue(ids.toString(), ids.containsAll(listOf("level_50", "survival_wins_10")))
                ui.onNodeWithTag("results-score").performClick()
                ui.waitUntil(10000) { ui.onAllNodesWithTag("results-xp").fetchSemanticsNodes().isNotEmpty() }
                val descriptions = listOf("level_50", "survival_wins_10").associateWith { id ->
                    ui.onNodeWithTag("results-achievement-$id").performScrollTo().fetchSemanticsNode()
                        .config[SemanticsProperties.StateDescription]
                }
                ui.onNodeWithTag("results-achievement-level_10").assertDoesNotExist()
                ui.onNodeWithTag("results-exit").performClick()
                waitState(model) { it.canStart }
                ui.onNodeWithTag("menu-scores").performScrollTo().performClick()
                waitState(model) { it.route == SessionRoute.Scores }
                ui.waitUntil(10000) { ui.onAllNodesWithTag("achievement-level_50").fetchSemanticsNodes().isNotEmpty() }
                for ((id, description) in descriptions) {
                    ui.onNodeWithTag("achievement-$id").performScrollTo().assert(hasStateDescription(description))
                }
            }
            for (mode in Difficulty.entries) withGame(mode, engine(mode), statistics = stats) { _, model, _ ->
                val session = model.state.value.session!!
                assertEquals(ActionStock(1, 1, 1, 1), session.actions.stock)
                if (mode == Difficulty.Easy) assertNull(session.survival)
                else assertEquals(SurvivalState(5, 5, 5), session.survival)
                model.coordinator.useAction(model.state.value.inputContext!!, GameAction.Joker)
                waitState(model) { it.session?.actions?.jokerActive == true && it.canSubmit }
                model.coordinator.pauseGame()
                waitState(model) { it.paused }
                model.coordinator.resumeGame()
                waitState(model) { it.canSubmit }
                assertEquals(0, model.state.value.session!!.actions.stock.joker)
            }
            runBlocking { stats.reset(true) }
            withGame(Difficulty.Medium, engine(Difficulty.Medium), statistics = stats) { _, model, _ ->
                assertEquals(GameActions(), model.state.value.session!!.actions)
                assertEquals(SurvivalState(3, 3, 5), model.state.value.session!!.survival)
            }
        }

    @Test fun ordinaryFinishShowsFirstStepOnResultsAndProgressOnlyOnce() =
        withExperienceStores { stats, party ->
            withGame(Difficulty.Medium, savedGames = SavedPartyStore(party), statistics = stats) { _, model, _ ->
                repeat(2) { index ->
                    if (index > 0) {
                        ui.onNodeWithTag("menu-start").performScrollTo().performClick()
                        waitState(model) { it.canSubmit }
                    }
                    submit(model, "Аба")
                    waitState(model) { it.canSubmit && it.session?.humanScore == 100L }
                    ui.runOnIdle { model.coordinator.requestExit() }
                    waitState(model) { it.completion?.kind == CompletionKind.Exit }
                    ui.mainClock.autoAdvance = false
                    try {
                        ui.onNodeWithTag("completion-confirm").performScrollTo().performClick()
                        waitState(model) { it.route == SessionRoute.Results }
                        ui.mainClock.advanceTimeBy(120)
                        val result = requireNotNull(model.state.value.results)
                        assertEquals(SessionOutcome.Completed, result.outcome)
                        assertEquals(result, runBlocking { stats.completedReward(result.sessionId) })
                        ui.onNodeWithTag("results-reward-card").assert(hasText("Базовый опыт"))
                        ui.onNodeWithTag("results-achievements-title").assertDoesNotExist()
                        ui.onNodeWithTag("results-xp").assertDoesNotExist()
                        ui.mainClock.advanceTimeBy(300)
                        if (index == 0) {
                            assertEquals(listOf("first_step"), result.newAchievementIds)
                            ui.onNodeWithTag("results-achievements-title").assertTextEquals("Достижения")
                            ui.onNodeWithTag("results-achievement-first_step").assertIsDisplayed()
                                .assertTextEquals("Первый шаг", "Назвать первый город.")
                            Espresso.pressBack()
                        } else {
                            assertTrue(result.newAchievementIds.isEmpty())
                            ui.onNodeWithTag("results-achievements-title").assertDoesNotExist()
                            ui.onNodeWithTag("results-exit").performClick()
                        }
                    } finally { ui.mainClock.autoAdvance = true }
                    waitState(model) { it.canStart }
                    assertProgressPage(model, 970L + 20L * index, 1, 30 - 20 * index)
                    ui.onNodeWithTag("achievement-first_step").performScrollTo().assert(hasStateDescription("Получено"))
                    Espresso.pressBack()
                    waitState(model) { it.canStart }
                }
            }
        }

    @Test fun exitAfterFailedCommitShowsNoUnconfirmedAwards() =
        withExperienceStores(failFirstReward = true) { stats, party ->
            withGame(Difficulty.Easy, savedGames = SavedPartyStore(party), statistics = stats) { _, model, _ ->
                submit(model, "Аба")
                waitState(model) { it.completion?.kind == CompletionKind.LevelWin }
                ui.onNodeWithTag("completion-confirm").performScrollTo().performClick()
                waitState(model) { it.completion?.phase == CompletionPhase.FinalizeFailed }
                ui.onNodeWithTag("completion-exit-after-failure").performScrollTo().performClick()
                waitState(model) { it.route == SessionRoute.Results }
                ui.onNodeWithText("Не удалось сохранить опыт.").assertIsDisplayed()
                ui.onNodeWithTag("results-bonuses-title").assertDoesNotExist()
                ui.onNodeWithTag("results-achievements-title").assertDoesNotExist()
                assertTrue(runBlocking { stats.progress.first().achievements.isEmpty() })
                assertEquals(950L, runBlocking { stats.progress.first().totalXp })
            }
        }

    @Test fun modeStatisticsReflectACompletedGameAndResetAfterRecreation() =
        withExperienceStores { stats, party ->
            withGame(Difficulty.Easy, savedGames = SavedPartyStore(party), statistics = stats) { scenario, model, _ ->
                val count = hasTestTag("progress-mode-count") and hasAnyAncestor(hasTestTag("progress-mode-0"))
                assertEquals(1L, runBlocking { stats.progress.first().statisticsFor(Difficulty.Easy).starts })
                assertEquals(0L, runBlocking { stats.progress.first().statisticsFor(Difficulty.Easy).wins })
                submit(model, "Аба")
                waitState(model) { it.completion?.kind == CompletionKind.LevelWin }
                ui.onNodeWithTag("completion-confirm").performScrollTo().performClick()
                waitState(model) { it.route == SessionRoute.Results }
                ui.onNodeWithTag("results-exit").performClick()
                waitState(model) { it.canStart }
                ui.onNodeWithTag("menu-scores").performClick()
                waitState(model) { it.route == SessionRoute.Scores }
                ui.onNode(count, useUnmergedTree = true).assertTextEquals("1/1")
                ui.onNodeWithTag("progress-mode-0").performClick()
                ui.onNodeWithText("Города игрока", useUnmergedTree = true).assertIsDisplayed()
                assertEquals(1L, runBlocking { stats.progress.first().statisticsFor(Difficulty.Easy).cities })
                ui.onNodeWithTag("progress-mode-0").performClick()
                scenario.recreate()
                ui.onNode(count, useUnmergedTree = true).assertTextEquals("1/1")
                ui.onNodeWithTag("clear-achievements").performClick()
                ui.onNodeWithTag("achievement-reset-yes").performClick()
                ui.waitUntil(10_000) {
                    runBlocking { stats.progress.first().statisticsFor(Difficulty.Easy).starts } == 0L
                }
                ui.onNode(count, useUnmergedTree = true).assertTextEquals("0/0")
                ui.onNodeWithTag("progress-mode-0").performClick()
                ui.onNodeWithText("Нет сыгранных игр").assertIsDisplayed()
            }
        }

    @Test fun survivalDefeatShowsAndSavesTheEarnedBaseExperience() =
        withExperienceStores { stats, party ->
            val time = java.util.concurrent.atomic.AtomicLong()
            val runtime = Runtime(clock = time::get)
            withGame(Difficulty.Medium, runtime, savedGames = SavedPartyStore(party), statistics = stats) { _, model, _ ->
                submit(model, "Аба")
                waitState(model) { it.canSubmit && it.session?.humanScore == 100L }
                repeat(3) { loss ->
                    time.addAndGet(model.state.value.booster!!.remainingNanos(time.get()))
                    model.coordinator.setForeground(true)
                    if (loss < 2) waitState(model) { it.session?.survival?.lives == 2 - loss && it.canSubmit }
                }
                waitState(model) { it.route == SessionRoute.Results }
                assertRewards(model, stats, 20, null, SessionOutcome.Defeat)
                ui.onNodeWithText("Поражение", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
                Espresso.pressBack()
                waitState(model) { it.canStart }
                assertProgressPage(model, 970, 1, 30)
            }
        }

    @Test fun battleVictoryAppliesTheModeMultiplierOnTheResultsAndProgressScreens() =
        withExperienceStores { stats, party ->
            val runtime = Runtime(battleRules = BattleRules(minShields = 1, maxShields = 1, shieldValue = 10,
                initialHealth = 20, endingSeries = 1))
            withGame(Difficulty.Hard, runtime, savedGames = SavedPartyStore(party), statistics = stats) { _, model, _ ->
                submit(model, "Аба")
                waitState(model) { it.completion?.battleVictory == true }
                ui.onNodeWithTag("completion-battle-trophy").assertIsDisplayed()
                ui.onNodeWithTag("completion-confirm").performClick()
                waitState(model) { it.route == SessionRoute.Results }
                assertRewards(model, stats, 150, 130, SessionOutcome.Victory)
                ui.onNodeWithTag("results-exit").performClick()
                waitState(model) { it.canStart }
                assertProgressPage(model, 1_100, 2, 900)
            }
        }

    @Test fun continuedBattleAwardsOrdinaryAndDoublePointsAndShowsFinalExperience() =
        withExperienceStores { stats, party ->
            val runtime = Runtime(battleRules = BattleRules(minShields = 1, maxShields = 1, shieldValue = 10,
                initialHealth = 20, endingSeries = 1), extendedBattle = true).apply { replyDelay = AiReplyDelay {} }
            withGame(Difficulty.Hard, runtime, savedGames = SavedPartyStore(party), statistics = stats) { scenario, model, _ ->
                submit(model, "Аба")
                waitState(model) { it.completion?.battleVictory == true }
                ui.onNodeWithTag("completion-battle-trophy").assertIsDisplayed()
                ui.onNodeWithText("Победа в Сражении! Можно продолжить игру и набрать больше очков.").assertIsDisplayed()
                rotateAndAwaitDraw(scenario, true)
                val exit = ui.onNodeWithTag("completion-confirm").performScrollTo().fetchSemanticsNode().boundsInRoot
                val next = ui.onNodeWithTag("completion-dismiss").performScrollTo().fetchSemanticsNode().boundsInRoot
                assertEquals(exit.top, next.top, 1f)
                assertTrue(exit.right <= next.left)
                // Outside dismissal is the same decision as Continue.
                outside()
                waitState(model) { it.canSubmit && it.session?.continuedAfterVictory == true }
                rotateAndAwaitDraw(scenario, false)
                assertEquals(1, runtime.commands.count { it is EngineCommand.Continue })
                assertEquals(0, model.state.value.session!!.battle!!.health)
                val ordinary = model.state.value.booster!!.level(runtime.clock()) * 100L
                submit(model, "Арков")
                waitState(model) { it.canSubmit && it.session?.humanCorrectMoves == 2 }
                assertEquals(ordinary, model.state.value.session!!.history.moves.first { it.playedName == "Арков" }.points)
                val doubledBase = model.state.value.booster!!.level(runtime.clock()) * 100L
                submit(model, "Ана")
                waitState(model) { it.canSubmit && it.session?.humanCorrectMoves == 3 }
                val finalSession = requireNotNull(model.state.value.session)
                assertEquals(doubledBase * 2, finalSession.history.moves.first { it.playedName == "Ана" }.points)
                assertTrue(finalSession.history.moves.first { it.playedName == "Ана" }.battleDoubled)
                rotateAndAwaitDraw(scenario, true)
                assertEquals(finalSession.humanScore, model.state.value.session?.humanScore)
                assertTrue(model.state.value.scoreGains.isEmpty())
                val base = (100 + ordinary + doubledBase * 2) / 50 * 10
                val total = (base + 100) * 13 / 100 * 10
                model.coordinator.requestExit()
                waitState(model) { it.completion?.kind == CompletionKind.Exit }
                ui.onNodeWithTag("completion-confirm").performScrollTo().performClick()
                waitState(model) { it.route == SessionRoute.Results }
                assertEquals(100 + ordinary + doubledBase * 2, model.state.value.results?.score)
                assertEquals(base, model.state.value.results?.reward?.baseXp)
                assertEquals(total, model.state.value.results?.reward?.totalXp)
                ui.waitUntil(10_000) { ui.onAllNodesWithTag("results-xp").fetchSemanticsNodes().isNotEmpty() }
                ui.onNodeWithText("+$base XP", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
                ui.onNodeWithText("+${total - base} XP", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
                ui.onNodeWithTag("results-exit").performClick()
                waitState(model) { it.canStart }
                assertProgressPage(model, 950 + total, 2, (1050 - total).toInt())
            }
        }

    @Test fun battleVictoryWaitsForImeAndUsesLocalizedTitle() = softIme {
        val runtime = Runtime(battleRules = BattleRules(minShields = 1, maxShields = 1, shieldValue = 10,
            initialHealth = 20, endingSeries = 1))
        withGame(Difficulty.Hard, runtime) { scenario, model, _ ->
            lateinit var root: android.view.View
            scenario.onActivity { root = it.window.decorView }
            fun imeVisible() = androidx.core.view.ViewCompat.getRootWindowInsets(root)
                ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())
            ui.onNodeWithTag("city-input").performClick()
            ui.waitUntil(10_000) { imeVisible() == true }
            submit(model, "Аба")
            waitState(model) { it.completion?.battleVictory == true }
            assertEquals(false, imeVisible())
            ui.onNodeWithTag("completion-battle-trophy").assertIsDisplayed()
            val titles = mapOf(
                GameLanguage.Russian to "Победа в Сражении! Можно продолжить игру и набрать больше очков.",
                GameLanguage.English to "You won the battle! Keep playing to earn more points.",
                GameLanguage.Ukrainian to "Перемога в Битві! Можна продовжити гру й набрати більше очок.",
            )
            for ((language, title) in titles) {
                assertEquals(title, com.cosmicpickle.citychain.ui.localization.GameStrings(instrumentation.targetContext, language)
                    .text(com.cosmicpickle.citychain.R.string.battle_level_win))
            }
        }
    }

    @Test fun freshActivityOwnerRecoversCommittedRewardWithoutAddingExperienceAgain() =
        withExperienceStores { stats, persistedParty ->
            val failClear = AtomicBoolean()
            val content = byteArrayPreferencesKey("party")
            val party = SavedPartyStore(object : DataStore<Preferences> by persistedParty {
                override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                    persistedParty.updateData { previous ->
                        val next = transform(previous)
                        if (content in previous && content !in next && failClear.compareAndSet(true, false)) {
                            throw java.io.IOException("Test interruption after experience was committed")
                        }
                        next
                    }
            })
            withGame(Difficulty.Easy, savedGames = party, statistics = stats) { _, model, _ ->
                submit(model, "Аба")
                waitState(model) { it.completion?.kind == CompletionKind.LevelWin }
                failClear.set(true)
                ui.onNodeWithTag("completion-confirm").performClick()
                waitState(model) { it.completion?.phase == CompletionPhase.FinalizeFailed }
                assertTrue(runBlocking { party.read().party!!.finishConfirmed })
                assertEquals(1_070L, runBlocking { stats.progress.first().totalXp })
            }
            val factory = Factory(Settings(Difficulty.Easy), Runtime(), party, stats)
            MenuTestHost.factory = factory
            try {
                ActivityScenario.launch(MenuTestHost::class.java).use { scenario ->
                    lateinit var model: GameViewModel
                    scenario.onActivity { model = it.model }
                    waitState(model) { it.route == SessionRoute.Menu && it.canStart }
                    assertNull(runBlocking { party.read().party })
                    assertEquals(1, runBlocking { stats.history().first().size })
                    assertProgressPage(model, 1_070, 2, 930)
                }
            } finally { MenuTestHost.factory = null; factory.workers.forEach { it.awaitClosed() } }
        }

    @Test fun ordinaryExitSurvivesRotationAndRetriesOnlyFailedWrite() =
        withExperienceStores(failFirstReward = true) { stats, party ->
            val release = CountDownLatch(1)
            val runtime = Runtime().apply { beforeClose = { check(release.await(40, TimeUnit.SECONDS)) } }
            withGame(Difficulty.Medium, runtime, savedGames = SavedPartyStore(party), statistics = stats) { scenario, model, _ ->
                try {
                    rotateAndAwaitDraw(scenario, false)
                    submit(model, "Аба")
                    waitState(model) { it.canSubmit && it.session?.humanScore == 100L }
                    ui.runOnIdle { model.coordinator.requestExit() }
                    waitState(model) { it.completion?.kind == CompletionKind.Exit }
                    val id = model.state.value.completion!!.id
                    ui.onNodeWithTag("completion-confirm").performScrollTo().performClick()
                    waitState(model) { it.operation == OperationPhase.Disposing }
                    rotateAndAwaitDraw(scenario, true)
                    waitState(model) { it.completion?.phase == CompletionPhase.Finalizing }
                    assertEquals(id, model.state.value.completion?.id)
                    ui.onNodeWithText("Завершение игры…").performScrollTo().assertIsDisplayed()
                    ui.onNodeWithTag("completion-confirm").assertIsNotEnabled()
                } finally { release.countDown() }
                waitState(model) { it.completion?.error == CompletionError.Statistics }
                ui.onNodeWithText("Завершение игры…").assertDoesNotExist()
                ui.onNodeWithTag("completion-exit-after-failure").performScrollTo().assertIsDisplayed().assertIsEnabled()
                assertEquals(950L, runBlocking { stats.progress.first().totalXp })
                ui.onNodeWithTag("completion-retry").performScrollTo().assertIsDisplayed().performClick()
                waitState(model) { it.route == SessionRoute.Results }
                assertEquals(1, runtime.commands.count { it is EngineCommand.Surrender })
                assertEquals(1, runtime.closes.get())
                assertEquals(1, runBlocking { stats.history().first().size })
                assertEquals(970L, runBlocking { stats.progress.first().totalXp })
            }
        }

    private fun withExperienceStores(failFirstReward: Boolean = false, action: (StoredChains, DataStore<Preferences>) -> Unit) {
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.IO)
        try {
            val statsFile = folder.newFolder().resolve("stats.preferences_pb")
            val partyFile = folder.newFolder().resolve("party.preferences_pb")
            val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { statsFile })
            val transactions = if (!failFirstReward) store else object : DataStore<Preferences> by store {
                private var failed = false
                override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                    store.updateData { previous ->
                        val next = transform(previous)
                        if (!failed && next.asMap().keys.any { it.name == "session_reward_v1" }) {
                            failed = true
                            throw java.io.IOException("Test failure")
                        }
                        next
                    }
            }
            val stats = StoredChains(transactions, 500, SessionXpRules.from(instrumentation.targetContext.resources))
            runBlocking { stats.writeProgress(com.cosmicpickle.citychain.data.statistics.PlayerProgress(totalXp = 950)) }
            action(stats, PreferenceDataStoreFactory.create(scope = scope, produceFile = { partyFile }))
        } finally { runBlocking { job.cancelAndJoin() } }
    }

    private fun assertRewards(model: GameViewModel, stats: StoredChains, xp: Long, victory: Long?, outcome: SessionOutcome) {
        val result = requireNotNull(model.state.value.results)
        val reward = requireNotNull(result.reward)
        assertEquals(outcome, result.outcome)
        assertTrue("first_step" in result.newAchievementIds)
        assertEquals(result, runBlocking { stats.completedReward(result.sessionId) })
        assertEquals(20L, reward.baseXp)
        assertEquals(victory, reward.victoryXp)
        assertEquals(xp, reward.totalXp)
        assertEquals(950L + xp, runBlocking { stats.progress.first().totalXp })
        ui.onNodeWithTag("results-score").assertTextEquals("100")
        ui.waitUntil(10_000) {
            ui.onAllNodesWithTag("results-xp", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        result.newAchievementIds.forEach { id ->
            ui.onAllNodesWithTag("results-achievement-$id").assertCountEquals(1)
        }
        ui.onNodeWithTag("results-achievement-first_step").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("+20 XP", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        if (victory != null) {
            ui.onNodeWithText("+$victory XP", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        }
        ui.onNodeWithTag("results-xp", useUnmergedTree = true).performScrollTo()
            .assertContentDescriptionEquals("Полученный опыт $xp XP")
    }

    private fun assertProgressPage(model: GameViewModel, xp: Long, level: Int, remaining: Int) {
        ui.onNodeWithTag("menu-scores").performScrollTo().performClick()
        waitState(model) { it.route == SessionRoute.Scores }
        assertEquals(xp, runBlocking { requireNotNull(model.coordinator.statistics).progress.first().totalXp })
        ui.waitUntil(10000) { ui.onAllNodesWithText("Уровень $level", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("progress-level", useUnmergedTree = true).assertTextEquals("Уровень $level")
        ui.onNodeWithTag("progress-xp", useUnmergedTree = true).assertTextEquals("${1000 - remaining} / 1 000 XP")
    }
    private fun submit(model: GameViewModel, name: String) {
        // The previous operation can be idle before the AI hands input back to the player.
        ui.waitUntil(10000) {
            ui.onAllNodes(hasTestTag("city-input") and isEnabled()).fetchSemanticsNodes().size == 1
        }
        ui.onNodeWithTag("city-input").performTextReplacement(name)
        waitState(model) { it.draft == name }
        ui.onNodeWithContentDescription("Подтвердить город").performClick()
        waitState(model) { it.operation == OperationPhase.Idle }
    }
    private fun fullWin(model: GameViewModel) {
        for (name in listOf("Аба", "Ана", "Аса", "Ата")) submit(model, name)
        waitState(model) { it.completion?.kind == CompletionKind.FullWin }
        assertEquals(900L, model.state.value.session!!.humanScore) // 100 × (1 + 2 + 3 + 3)
    }
    private fun outside() {
        // mInputShown is set before the native IME/window transition has settled.
        ui.waitForIdle(); SystemClock.sleep(600); instrumentation.waitForIdleSync()
        val now = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(now, SystemClock.uptimeMillis(), action, 2f,
                instrumentation.targetContext.resources.displayMetrics.heightPixels / 2f, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try { assertTrue(instrumentation.uiAutomation.injectInputEvent(event, true)) } finally { event.recycle() }
        }
        ui.waitForIdle()
    }
    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText().trim() }
    private fun softIme(action: () -> Unit) {
        val previous = shell("settings get secure show_ime_with_hard_keyboard")
        check(previous == "null" || previous.toIntOrNull() != null)
        try { shell("settings put secure show_ime_with_hard_keyboard 1"); action() }
        finally {
            shell(if (previous == "null") "settings delete secure show_ime_with_hard_keyboard" else "settings put secure show_ime_with_hard_keyboard $previous")
            assertEquals(previous, shell("settings get secure show_ime_with_hard_keyboard"))
        }
    }

    @Test fun survivalLifeLossPauseAndAutomaticResults() {
        val time = java.util.concurrent.atomic.AtomicLong()
        val second = 1_000_000_000L
        val runtime = Runtime(clock = time::get, hintCost = 200)
        withGame(Difficulty.Medium, runtime) { _, model, _ ->
            ui.onNodeWithTag("game-score").assertContentDescriptionEquals("Очки: 0 из 4\u00a0000")
            ui.onNodeWithTag("survival-lives").assertContentDescriptionEquals("Жизни: 3")
            ui.onNodeWithTag("score-booster").assertContentDescriptionEquals("Осталось секунд: 25")
            time.set(5 * second)
            model.coordinator.pauseGame()
            waitState(model) { it.paused }
            time.addAndGet(60 * second)
            assertEquals(20, model.state.value.booster!!.seconds(time.get()))
            model.coordinator.resumeGame()
            waitState(model) { it.canSubmit }
            repeat(3) { loss ->
                time.addAndGet(model.state.value.booster!!.remainingNanos(time.get()))
                model.coordinator.changeDraft("old")
                if (loss < 2) {
                    waitState(model) { it.session?.survival?.lives == 2 - loss && it.canSubmit }
                    ui.onNodeWithTag("survival-lives").assertContentDescriptionEquals("Жизни: ${2 - loss}")
                    assertEquals(25, model.state.value.booster!!.seconds(time.get()))
                    assertNull(model.state.value.session!!.playerRequiredLetter)
                    assertEquals("", model.state.value.draft)
                }
            }
            ui.waitUntil(20000) { model.state.value.route == SessionRoute.Results }
            ui.onNodeWithTag("results-exit").assertIsDisplayed().performClick()
            waitState(model) { it.route == SessionRoute.Menu }
            assertEquals(3, runtime.commands.count { it is EngineCommand.LoseLife })
        }
    }

    @Test fun battleFinalDamageOffersContinuationWithoutAiReply() {
        val rules = BattleRules(minShields = 1, maxShields = 1, shieldValue = 10,
            initialHealth = 20, endingSeries = 1)
        val runtime = Runtime(battleRules = rules)
        withGame(Difficulty.Hard, runtime) { _, model, _ ->
            ui.onNodeWithTag("game-score").assertContentDescriptionEquals("Здоровье противника: 20 из 20")
            ui.onNodeWithTag("battle-attack").assertContentDescriptionEquals("Атакующие окончания: а, н")
            try {
                submitForShieldPulse(model)
                assertEquals(CompletionKind.LevelWin, model.state.value.completion?.kind)
                ui.waitUntil(10000) { ui.onNodeWithTag("completion-dialog").isDisplayed() }
                ui.onNodeWithTag("completion-dialog").assertIsDisplayed()
                assertEquals(HumanVictoryReason.OpponentHealthDepleted, model.state.value.session!!.humanVictory)
                assertNull(model.state.value.session!!.result)
                assertEquals(0, model.state.value.session!!.battle!!.health)
                assertEquals(0, runtime.commands.count { it is EngineCommand.MakeAiMove })
                assertEquals(100L, model.state.value.session!!.humanScore)
                Espresso.pressBack()
            } finally { ui.mainClock.autoAdvance = true }
            waitState(model) { it.canSubmit && it.session?.continuedAfterVictory == true }
            assertEquals(1, runtime.commands.count { it is EngineCommand.Continue })
            assertEquals(0, model.state.value.session!!.battle!!.health)
        }
    }

    @Test fun battleShieldPulseKeepsInputAvailableAndDoesNotReplayAfterRotation() {
        val rules = BattleRules(minShields = 2, maxShields = 2, endingSeries = 1)
        val runtime = Runtime(battleRules = rules).apply { replyDelay = AiReplyDelay {} }
        val savedGames = SavedPartyStore(object : DataStore<Preferences> {
            override val data = MutableStateFlow(emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                transform(data.value).also { data.value = it }
        })
        withGame(Difficulty.Hard, runtime, savedGames = savedGames) { scenario, model, _ ->
            scenario.onActivity { it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
            ui.waitUntil(10000) { ui.onNodeWithTag("game-body").isDisplayed() }
            try {
                submitForShieldPulse(model)
                ui.waitUntil(10000) { model.state.value.canSubmit }
                ui.mainClock.advanceTimeBy(48)
                ui.onNodeWithTag("shield-destruction", useUnmergedTree = true).assertExists()
                ui.onNodeWithTag("battle-shield-0").assertDoesNotExist()
                ui.onNodeWithTag("battle-shield-1").assertIsDisplayed()
                ui.onNodeWithTag("city-input").assertIsEnabled().performTextReplacement("Ана")
                ui.waitUntil(10000) { model.state.value.draft == "Ана" }
                scenario.onActivity { activity ->
                    activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                }
                ui.waitUntil(10000) {
                    var landscape = false
                    scenario.onActivity {
                        landscape = it.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                    }
                    landscape
                }
                ui.mainClock.advanceTimeBy(96)
                ui.onNodeWithTag("landscape-game-body").assertIsDisplayed()
                ui.onNodeWithTag("shield-destruction", useUnmergedTree = true).assertDoesNotExist()
                ui.onNodeWithTag("battle-shield-1").assertIsDisplayed()
                assertEquals(1, model.state.value.session!!.battle!!.removed)
            } finally { ui.mainClock.autoAdvance = true }
            val savedBattle = requireNotNull(model.state.value.session?.battle)
            model.coordinator.pauseGame()
            waitState(model) { it.paused }
            model.coordinator.requestExit()
            waitState(model) { it.route == SessionRoute.Menu && it.savedGameSummary != null }
            ui.onNodeWithText("Продолжить").performClick()
            waitState(model) { it.canSubmit }
            assertEquals(savedBattle, model.state.value.session!!.battle)
            ui.onNodeWithTag("battle-shield-0").assertDoesNotExist()
            ui.onNodeWithTag("shield-destruction", useUnmergedTree = true).assertDoesNotExist()
        }
    }

    private fun submitForShieldPulse(model: GameViewModel) {
        ui.onNodeWithTag("battle-shield-0").assertIsDisplayed()
        model.coordinator.changeDraft("Аба")
        waitState(model) { it.draft == "Аба" }
        ui.mainClock.autoAdvance = false
        ui.onNodeWithContentDescription("Подтвердить город").performClick()
        ui.waitUntil(10000) { model.state.value.session?.battle?.removed == 1 }
        repeat(12) {
            ui.mainClock.advanceTimeByFrame()
            if (ui.onAllNodesWithTag("shield-destruction", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) return
        }
        ui.onNodeWithTag("shield-destruction", useUnmergedTree = true).assertExists()
    }

    @Test fun battleLifeLossAndPauseUseTheExistingTimedMode() {
        val time = java.util.concurrent.atomic.AtomicLong()
        val runtime = Runtime(battleRules = BattleRules(minShields = 4, maxShields = 4), clock = time::get)
        withGame(Difficulty.Hard, runtime) { _, model, _ ->
            val initial = model.state.value.session!!.battle!!
            assertEquals(4, initial.shields.size)
            assertEquals(5000, initial.health)
            assertEquals(5000, initial.maximumHealth)
            assertEquals(4000, initial.floor)
            for (index in 0..3) ui.onNodeWithTag("battle-shield-$index").assertIsDisplayed()
            ui.onNode(hasText("Очки 0") and hasAnyAncestor(hasTestTag("battle-score")),
                useUnmergedTree = true).assertIsDisplayed()
            ui.onNodeWithTag("survival-lives").assertContentDescriptionEquals("Жизни: 3")
            time.set(4_000_000_000L)
            model.coordinator.pauseGame(); waitState(model) { it.paused }
            time.addAndGet(25_000_000_000L)
            assertEquals(21, model.state.value.booster!!.seconds(time.get()))
            model.coordinator.resumeGame(); waitState(model) { it.canSubmit }
            assertEquals(initial, model.state.value.session!!.battle)
            repeat(3) { loss ->
                time.addAndGet(model.state.value.booster!!.remainingNanos(time.get()))
                model.coordinator.changeDraft("old")
                if (loss < 2) {
                    waitState(model) { it.session?.survival?.lives == 2 - loss && it.canSubmit }
                    assertEquals(initial.health, model.state.value.session!!.battle!!.health)
                    assertEquals(initial.attackEndings, model.state.value.session!!.battle!!.attackEndings)
                }
            }
            waitState(model) { it.route == SessionRoute.Results }
            assertEquals(3, runtime.commands.count { it is EngineCommand.LoseLife })
        }
    }

    @Test fun boosterTracksActiveTimeAcrossBackgroundRotationAndKeyboard() = softIme {
        val time = java.util.concurrent.atomic.AtomicLong()
        val second = 1_000_000_000L
        withGame(runtime = Runtime(clock = time::get)) { scenario, model, _ ->
            submit(model, "Аба")
            waitState(model) { it.canSubmit }
            fun reserve() = model.state.value.booster!!.value(time.get())
            fun expectLevel(level: Int) {
                ui.waitUntil(10000) {
                    ui.onAllNodesWithContentDescription("Множитель очков ×$level").fetchSemanticsNodes().size == 1
                }
            }
            time.set(3 * second)
            expectLevel(2)
            assertEquals(61, reserve())
            scenario.moveToState(Lifecycle.State.CREATED)
            ui.waitUntil(10000) { !model.state.value.booster!!.running }
            time.addAndGet(60 * second)
            scenario.moveToState(Lifecycle.State.RESUMED)
            waitState(model) { it.paused }
            assertEquals(61, reserve())
            ui.onNodeWithTag("pause-toggle").performClick()
            waitState(model) { it.booster?.running == true }
            assertEquals(61, reserve())
            for (landscape in listOf(true, false)) {
                scenario.onActivity { it.requestedOrientation = if (landscape)
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                    else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
                // Configuration changes before the replacement window is ready. Waiting
                // for Compose idle here can wait for a frame on the detached root.
                ui.waitUntil(10000) {
                    var ready = false
                    scenario.onActivity {
                        val view = it.window.decorView
                        ready = view.hasWindowFocus() && view.width > 0 && view.height > 0 &&
                            (view.width > view.height) == landscape
                    }
                    ready && model.state.value.booster?.running == true
                }
                assertEquals(61, reserve())
            }
            ui.onNodeWithTag("city-input").performClick()
            fun keyboardVisible(): Boolean {
                var visible = false
                scenario.onActivity {
                    visible = androidx.core.view.ViewCompat.getRootWindowInsets(it.window.decorView)
                        ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true
                }
                return visible
            }
            ui.waitUntil(10000) { keyboardVisible() }
            time.addAndGet(8 * second)
            assertEquals(42, reserve())
            scenario.onActivity {
                androidx.core.view.WindowCompat.getInsetsController(it.window, it.window.decorView)
                    .hide(androidx.core.view.WindowInsetsCompat.Type.ime())
            }
            ui.waitUntil(10000) { !keyboardVisible() }
            expectLevel(1)
            submit(model, "Ана")
            waitState(model) { it.canSubmit }
            assertEquals(200L, model.state.value.session!!.humanScore)
            assertEquals(112, reserve())
            time.addAndGet(60 * second)
            expectLevel(1)
            assertFalse(model.state.value.booster!!.needsFrame(time.get()))
        }
    }

    @Test fun hintedMoveStaysSilentDuringDelayExecutionAndReturn() = softIme {
        for (ime in listOf(false, true)) {
            val replies = Channel<Unit>(Channel.UNLIMITED)
            val release = CountDownLatch(1)
            val entered = CountDownLatch(1)
            val runtime = Runtime(hintCost = 35).apply {
                replyDelay = AiReplyDelay { replies.receive() }
                before = { command ->
                    if (command is EngineCommand.MakeAiMove) {
                        entered.countDown()
                        check(release.await(30, TimeUnit.SECONDS))
                    }
                }
            }
            withGame(runtime = runtime) { scenario, model, _ ->
                val message = ui.onNodeWithTag("game-message")
                val area = ui.onNodeWithTag("game-feedback")
                val ring = ui.onNodeWithTag("score-booster")
                val input = ui.onNodeWithTag("city-input")
                fun geometry() = listOf(area, ring).map { it.fetchSemanticsNode().size }
                fun checkLength() {
                    ui.onNodeWithTag("chain-digits", useUnmergedTree = true).assertDoesNotExist()
                }
                fun silent() {
                    checkLength()
                    assertNull(model.state.value.game.message)
                    message.assertIsDisplayed().assertTextEquals("")
                        .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
                    ui.onNodeWithTag("game-hint").assertDoesNotExist()
                    ring.assertIsDisplayed()
                }
                try {
                    // Compare turns at the same adaptive scale, after the first keyboard measurement.
                    input.performClick()
                    if (instrumentation.targetContext.resources.configuration.orientation ==
                        android.content.res.Configuration.ORIENTATION_PORTRAIT) {
                        ui.waitUntil(10000) {
                            model.imeLayoutCache.imeCache.value.heights.imeAvailableHeightPx != null
                        }
                        if (ime) {
                            // Compare two restored windows. The first live keyboard measurement
                            // and the restored portrait baseline can yield different scales.
                            scenario.recreate()
                            waitState(model) { it.canSubmit }
                            input.performClick()
                            ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=true") }
                        }
                        ui.waitForIdle()
                    }
                    ui.onNodeWithTag("city-hint").performClick()
                    waitState(model) { it.canSubmit && it.session?.paidHint != null }
                    checkLength()
                    if (ime) input.performImeAction() else ui.onNodeWithTag("city-submit").performClick()
                    waitState(model) { it.game.step == GameStep.WaitingForAi }
                    silent()
                    val sizes = geometry()
                    if (ime) {
                        scenario.recreate()
                        waitState(model) { it.game.step == GameStep.WaitingForAi }
                        silent()
                    }
                    replies.trySend(Unit).getOrThrow()
                    ui.waitUntil(10000) { entered.count == 0L }
                    // The held reply runs beyond the normal delay for an operation indicator.
                    SystemClock.sleep(400)
                    silent()
                    assertEquals(sizes, geometry())
                    release.countDown()
                    waitState(model) { it.canSubmit && it.session!!.humanCorrectMoves == 1 }
                    silent()
                    assertEquals(sizes, geometry())
                    input.performTextReplacement("Аба")
                    waitState(model) { it.draft == "Аба" && it.canSubmit }
                    ui.onNodeWithTag("city-submit").performClick()
                    waitState(model) { it.game.step == GameStep.WaitingForAi }
                    val praise = model.state.value.game.message as GameMessage.Praise
                    val context = InstrumentationRegistry.getInstrumentation().targetContext
                    val text = com.cosmicpickle.citychain.ui.localization.GameStrings(context, GameLanguage.Russian).text(praise.text)
                    message.assertTextEquals(text)
                    replies.trySend(Unit).getOrThrow()
                    waitState(model) { it.canSubmit && it.session!!.humanCorrectMoves == 2 }
                    message.assertTextEquals(text)
                } finally {
                    replies.cancel()
                    release.countDown()
                }
            }
        }
    }

    @Test fun paidHintRestoresFieldAndChargesActualPriceBeforeManualConfirmation() = softIme {
        withGame(runtime = Runtime(hintCost = 35)) { _, model, _ ->
            val bulb = ui.onNodeWithTag("city-hint").assertContentDescriptionEquals("Подсказка за 35 очков")
            ui.onNodeWithText("−35", useUnmergedTree = true).assertDoesNotExist()
            val input = ui.onNodeWithTag("city-input")
            input.performClick()
            ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=true") }
            bulb.performClick()
            waitState(model) { it.draft.isNotEmpty() && it.canSubmit }
            val first = model.state.value.draft
            ui.onNodeWithText("−35", useUnmergedTree = true).assertDoesNotExist()
            input.assertIsFocused()
            assertEquals(androidx.compose.ui.text.TextRange(first.length),
                input.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.TextSelectionRange])
            assertTrue(shell("dumpsys input_method").contains("mInputShown=true"))
            assertEquals(0L, model.state.value.session!!.hintSpend)
            ui.onNodeWithTag("city-submit").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            waitState(model) { it.canSubmit && it.session!!.humanCorrectMoves == 1 }
            assertNull(model.state.value.game.message)
            assertEquals(0L, model.state.value.session!!.humanScore)
            input.performTextReplacement("Аба")
            waitState(model) { it.draft == "Аба" }
            ui.onNodeWithTag("city-submit").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            waitState(model) { it.canSubmit && it.session!!.humanScore == 100L }
        }
        withGame(runtime = Runtime(hintCost = 35)) { scenario, model, _ ->
            submit(model, "Аба")
            waitState(model) { it.canSubmit && it.session!!.humanScore == 100L }
            val bulb = ui.onNodeWithTag("city-hint")
            bulb.performClick()
            waitState(model) { it.session!!.humanScore == 65L }
            val city = model.state.value.draft
            scenario.recreate()
            val input = ui.onNodeWithTag("city-input")
            input.performClick().performTextReplacement("Черновик")
            waitState(model) { it.draft == "Черновик" }
            bulb.performClick()
            waitState(model) { it.draft == city }
            assertEquals(65L, model.state.value.session!!.humanScore)
            assertEquals(20, model.state.value.booster!!.value(0L))
            submit(model, "Ана")
            waitState(model) { it.canSubmit && it.session!!.humanScore == 165L }
            ui.onNodeWithContentDescription("В главное меню").performClick()
            waitState(model) { it.completion?.score == 165L }
            ui.onNodeWithTag("record-name").assertDoesNotExist()
            ui.onNodeWithTag("completion-confirm").performScrollTo().performClick()
            waitState(model) { it.route == SessionRoute.Results }
            ui.onNodeWithTag("results-exit").performClick()
            waitState(model) { it.canStart }
        }
    }

    @Test fun exhaustedHintPreservesDraftAndSession() {
        withGame(runtime = Runtime(hintCost = 50, emptyHints = true)) { _, model, _ ->
            ui.onNodeWithTag("city-input").performClick().performTextReplacement("Черновик")
            waitState(model) { it.draft == "Черновик" }
            val original = model.state.value.session
            ui.onNodeWithTag("city-hint").performClick()
            waitState(model) { it.game.message == GameMessage.HintExhausted }
            ui.onNodeWithTag("game-message").assertTextEquals("Города на букву 'А' исчерпаны")
            assertEquals("Черновик", model.state.value.draft)
            assertSame(original, model.state.value.session)
        }
    }

    @Test fun configuredHintDebitsOnlyAvailablePointsOnce() = softIme {
        val resources = instrumentation.targetContext.resources
        val price = resources.getInteger(com.cosmicpickle.citychain.R.integer.city_hint_cost_points)
        val target = resources.scoreTargets().targetFor(Difficulty.Hard)
        val capture = InstrumentationRegistry.getArguments().getString("captureHintDebit") == "true"
        val landscape = capture && InstrumentationRegistry.getArguments().getString("hintLandscape") == "true"
        // Frozen time gives successive multipliers 1, 2, 3, 3. Earn the balances through real moves.
        val cases = listOf(
            800L to listOf(1.0, .08, 0.0, 0.0),
            500L to listOf(0.0, .48, 0.0),
            120L to listOf(1.0, .48),
            0L to emptyList(),
        )
        for ((balance, ranks) in cases) {
            val answers = listOf("Аба", "Ана", "Аса", "Ата").zip(ranks).toMap()
            val runtime = Runtime(hintCost = price, answerRanks = answers).apply { replyDelay = AiReplyDelay {} }
            withGame(runtime = runtime) { scenario, model, _ ->
                answers.keys.forEach { submit(model, it); waitState(model) { s -> s.canSubmit } }
                if (landscape) {
                    scenario.onActivity { it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
                    ui.waitUntil(10000) {
                        var ready = false
                        scenario.onActivity { ready = it.window.decorView.run { hasWindowFocus() && width > height } }
                        ready
                    }
                }
                val bulb = ui.onNodeWithTag("city-hint")
                fun checkBalance(expected: Long) {
                    assertEquals(expected, model.state.value.session!!.humanScore)
                    bulb.assertContentDescriptionEquals("Подсказка за $price очков")
                    // Compact landscape can scroll the bar outside the keyboard viewport.
                    if (landscape) return
                    val bar = ui.onNodeWithTag("game-score").fetchSemanticsNode()
                    assertEquals(expected.toFloat() / target, bar.config[SemanticsProperties.ProgressBarRangeInfo].current, .000001f)
                }
                if (capture) {
                    ui.onNodeWithTag("city-input").performClick()
                    ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=true") }
                    SystemClock.sleep(1100)
                }
                checkBalance(balance)
                ui.mainClock.autoAdvance = false
                try {
                    val after = (balance - price).coerceAtLeast(0)
                    fun frame(name: String, millis: Long) {
                        ui.mainClock.advanceTimeBy(millis)
                        ui.waitForIdle()
                        if (!capture) return
                        SystemClock.sleep(350)
                        val folder = if (landscape) "hint-debit-landscape" else "hint-debit"
                        val dir = File(instrumentation.targetContext.getExternalFilesDir(null), folder).apply { mkdirs() }
                        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("screencap -p")).use { input ->
                            File(dir, "$balance-$name.png").outputStream().use { input.copyTo(it) }
                        }
                    }
                    bulb.performClick()
                    ui.waitUntil(10000) { model.state.value.session!!.paidHint != null && model.state.value.canSubmit }
                    val purchased = model.state.value.session!!
                    assertEquals(balance - after, purchased.hintSpend)
                    frame("start", 96)
                    frame("middle", 448)
                    frame("end", 640)
                    checkBalance(after)
                    ui.onNodeWithTag("city-input").performTextClearance()
                    ui.mainClock.advanceTimeBy(64)
                    assertTrue(model.state.value.draft.isEmpty())
                    bulb.performClick()
                    ui.waitUntil(10000) { model.state.value.draft == purchased.paidHint!!.name }
                    frame("repeat", 160)
                    assertEquals(purchased.hintSpend, model.state.value.session!!.hintSpend)
                    checkBalance(after)
                } finally { ui.mainClock.autoAdvance = true }
            }
        }
    }

    @Test fun paidHintRowInCompactConfigurations() {
        val configuredCost = instrumentation.targetContext.resources.getInteger(com.cosmicpickle.citychain.R.integer.city_hint_cost_points)
        withGame(runtime = Runtime(hintCost = configuredCost)) { scenario, model, _ ->
            // Earn points first so the same layout can be inspected with a real debit.
            submit(model, "Аба")
            waitState(model) { it.canSubmit && it.session!!.humanScore == 100L }
            for ((orientation, label) in listOf(
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT to "portrait",
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE to "landscape")) {
                scenario.onActivity { it.requestedOrientation = orientation }
                val expected = if (label == "portrait") android.content.res.Configuration.ORIENTATION_PORTRAIT
                    else android.content.res.Configuration.ORIENTATION_LANDSCAPE
                ui.waitUntil(10000) {
                    var matches = false
                    scenario.onActivity {
                        val view = it.window.decorView
                        matches = it.resources.configuration.orientation == expected &&
                            view.hasWindowFocus() && view.width > 0 && view.height > 0 &&
                            (view.width > view.height) == (label == "landscape")
                    }
                    matches
                }
                ui.waitForIdle()
                val bulb = ui.onNodeWithTag("city-hint").assertIsDisplayed()
                    .assertContentDescriptionEquals("Подсказка за $configuredCost очков")
                val palette = ui.onNodeWithTag("theme-toggle")
                val hintNode = bulb.fetchSemanticsNode()
                val inputNode = ui.onNodeWithTag("city-input").fetchSemanticsNode()
                // The IME can move both controls between separate semantics queries.
                val (bounds, editor) = ui.runOnUiThread { hintNode.boundsInRoot to inputNode.boundsInRoot }
                assertTrue(bounds.right <= editor.left)
                assertEquals(editor.top, bounds.top, 1f)
                assertEquals(editor.bottom, bounds.bottom, 1f)
                val before = model.state.value.session
                palette.performClick()
                assertSame(before, model.state.value.session)
                val directory = File(instrumentation.targetContext.getExternalFilesDir(null), "paid-city-hint").apply { mkdirs() }
                val config = instrumentation.targetContext.resources.configuration
                ui.waitForIdle()
                if (label == "landscape") {
                    ui.mainClock.autoAdvance = false
                    try {
                        bulb.performClick()
                        ui.waitUntil(10000) { model.state.value.session!!.hintSpend > 0 }
                        ui.mainClock.advanceTimeBy(160)
                        ui.waitForIdle()
                        saveHintPreview(directory, label + "-debit", config)
                    } finally { ui.mainClock.autoAdvance = true }
                }
                saveHintPreview(directory, label, config)
            }
        }
    }

    private fun saveHintPreview(directory: File, label: String, config: android.content.res.Configuration) {
        val frame = instrumentation.uiAutomation.takeScreenshot()
        File(directory, "$label-${frame.width}x${frame.height}-${config.densityDpi}dpi-font${config.fontScale}-01.png")
            .outputStream().use { frame.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        frame.recycle()
    }

    private fun rotateAndAwaitDraw(scenario: ActivityScenario<MenuTestHost>, landscape: Boolean) {
        scenario.onActivity { it.requestedOrientation = if (landscape)
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        ui.waitUntil(10000) {
            var matches = false
            scenario.onActivity { matches = it.resources.configuration.orientation == if (landscape)
                android.content.res.Configuration.ORIENTATION_LANDSCAPE else android.content.res.Configuration.ORIENTATION_PORTRAIT }
            matches
        }
        // Configuration changes before the replacement window is necessarily drawn.
        // Do not let Compose await a frame on a root being detached by rotation.
        val windowDrawn = CountDownLatch(1)
        scenario.onActivity { activity ->
            val decor = activity.window.decorView
            val listener = object : ViewTreeObserver.OnDrawListener {
                override fun onDraw() {
                    decor.post {
                        if (decor.viewTreeObserver.isAlive) decor.viewTreeObserver.removeOnDrawListener(this)
                        windowDrawn.countDown()
                    }
                }
            }
            decor.viewTreeObserver.addOnDrawListener(listener)
            decor.invalidate()
        }
        assertTrue("Replacement window did not draw after rotation", windowDrawn.await(10, TimeUnit.SECONDS))
        ui.waitForIdle()
    }

    @Test fun historyWaitsForRealEditorAndKeepsDraft() = softIme {
        val trace = CopyOnWriteArrayList<String>()
        com.cosmicpickle.citychain.ui.completion.CompletionHandoffTrace.sink = { trace.add(it) }
        try {
            for (landscape in listOf(false, true)) withGame(Difficulty.Hard) { scenario, model, _ ->
                rotateAndAwaitDraw(scenario, landscape)
                val editor = ui.onNodeWithTag("city-input")
                editor.performClick()
                editor.performTextInput("Аба")
                ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=true") }
                trace.clear()
                // The fixture uses synthetic city IDs. Gesture routing is covered separately.
                scenario.onActivity { model.coordinator.historyLinks.select("https://www.geonames.org/123/") }
                ui.waitUntil(10000) { trace.any { " visible id=history-" in it } }
                val panel = ui.onNodeWithTag("history-link-dialog")
                panel.assertIsDisplayed()
                ui.waitForIdle()
                val events = trace.toList()
                val hide = events.indexOfFirst { "ime-hide-request" in it }
                val show = events.indexOfFirst { " visible id=history-" in it }
                assertTrue(events.toString(), hide >= 0 && show > hide)
                assertTrue(events.toString(), events.subList(hide, show).any {
                    "known=true visible=false bottom=0 animations=0 settled=true" in it
                })
                val layouts = events.filter { "prompt-layout tag=history-link " in it }
                assertTrue(events.toString(), events.indexOfFirst { it in layouts } > show)
                val bounds = layouts.map { it.substringAfter("bounds=") }.distinct()
                assertEquals(events.toString(), 1, bounds.size)
                android.util.Log.i("DialogHandoffTest", "History stable ${bounds.single()}")
                ui.onNodeWithTag("history-link-cancel").performScrollTo().performClick()
                ui.runOnIdle {
                    assertEquals("Аба", model.state.value.draft)
                    assertNull(model.coordinator.historyLinks.request.value)
                    assertEquals(1, trace.count { " visible id=history-" in it })
                }
            }
        } finally {
            com.cosmicpickle.citychain.ui.completion.CompletionHandoffTrace.sink = null
        }
    }

    @Test fun handoffFromRealEditorClosesImeBeforeAllKinds() = softIme {
        val trace = CopyOnWriteArrayList<String>()
        com.cosmicpickle.citychain.ui.completion.CompletionHandoffTrace.sink = { trace.add(it); android.util.Log.i("DialogHandoffTest", it) }
        val directory = File(instrumentation.targetContext.getExternalFilesDir(null), "dialog-handoff").apply { mkdirs() }
        fun capture(name: String) {
            File(directory, "$name.png").outputStream().use {
                instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        try {
            for (landscape in listOf(false, true)) for (kind in CompletionKind.entries.filter { it != CompletionKind.Defeat }) {
                withGame(if (kind == CompletionKind.LevelWin) Difficulty.Easy else Difficulty.Hard) { scenario, model, _ ->
                    rotateAndAwaitDraw(scenario, landscape)
                    if (kind == CompletionKind.FullWin) for (name in listOf("Аба", "Ана", "Аса")) submit(model, name)
                    ui.onNodeWithTag("city-input").performClick()
                    ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=true") }
                    ui.waitForIdle(); SystemClock.sleep(250) // Test capture only; no product delay.
                    trace.clear()
                    val label = "${kind.name}-${if (landscape) "landscape" else "portrait"}"
                    capture("$label-before")
                    when (kind) {
                        CompletionKind.Exit -> {
                            ui.onNodeWithContentDescription("В главное меню").performClick()
                        }
                        CompletionKind.LevelWin -> submit(model, "Аба")
                        CompletionKind.FullWin -> submit(model, "Ата")
                        CompletionKind.Defeat -> error("Automatic defeat has no decision dialog")
                    }
                    ui.waitUntil(10000) { ui.onAllNodesWithTag("completion-dialog").fetchSemanticsNodes().size == 1 }
                    ui.waitForIdle()
                    assertEquals(kind, model.state.value.completion!!.kind)
                    assertFalse(shell("dumpsys input_method").contains("mInputShown=true"))
                    val events = trace.toList()
                    val visible = events.indexOfFirst { " visible id=" in it }
                    assertTrue("Missing gate event: $events", visible >= 0)
                    val settled = events.take(visible).lastOrNull { "root-settled" in it }
                    assertNotNull("No settled root before show: $events", settled)
                    assertTrue(settled!!.contains("visible=false bottom=0 animations=0 settled=true"))
                    assertTrue(events.indexOfFirst { "dialog-layout" in it } > visible)
                    capture("$label-after")
                    File(directory, "$label-trace.txt").writeText(events.joinToString("\n"))
                    ui.onNodeWithTag("record-name").assertDoesNotExist()
                    assertNotNull(model.state.value.completion)
                }
            }
        } finally {
            File(directory, "last-trace.txt").writeText(trace.joinToString("\n"))
            com.cosmicpickle.citychain.ui.completion.CompletionHandoffTrace.sink = null
        }
    }

    @Test fun cancelExitAndConfirmShowsResultsThenMenu() = softIme {
        withGame { scenario, model, _ ->
            ui.onNodeWithTag("city-input").performTextReplacement("Аба")
            waitState(model) { it.draft == "Аба" }
            val snapshot = model.state.value.session
            ui.runOnIdle { model.coordinator.requestExit() }
            waitState(model) { it.completion?.kind == CompletionKind.Exit }
            ui.onNodeWithTag("record-name").assertDoesNotExist()
            ui.onNodeWithTag("completion-crown").assertDoesNotExist()
            ui.onNodeWithTag("completion-dismiss").performClick()
            waitState(model) { it.completion == null && it.canSubmit }
            assertSame(snapshot, model.state.value.session)
            assertEquals("Аба", model.state.value.draft)
            ui.runOnIdle { model.coordinator.requestExit() }
            waitState(model) { it.completion != null }
            ui.onNodeWithTag("completion-confirm").performClick()
            waitState(model) { it.route == SessionRoute.Results }
            scenario.recreate()
            ui.onNodeWithTag("results-exit").assertIsDisplayed()
            assertNull(model.state.value.session)
            Espresso.pressBack()
            waitState(model) { it.canStart }
        }
    }

    @Test fun victoryButtonsShareOneRowInLandscapeAndContinueOnHard() = withGame(Difficulty.Easy) { scenario, model, _ ->
        submit(model, "Аба")
        waitState(model) { it.completion?.kind == CompletionKind.LevelWin }
        rotateAndAwaitDraw(scenario, true)
        val exit = ui.onNodeWithTag("completion-confirm").performScrollTo().fetchSemanticsNode().boundsInRoot
        val next = ui.onNodeWithTag("completion-dismiss").performScrollTo().fetchSemanticsNode().boundsInRoot
        assertEquals(exit.top, next.top, 1f)
        assertEquals(exit.width, next.width, 1f)
        assertEquals(exit.height, next.height, 1f)
        assertTrue(exit.right <= next.left)
        ui.onNodeWithTag("completion-crown").assertExists()
        ui.onNodeWithTag("completion-dismiss").performClick()
        waitState(model) { it.canSubmit }
        assertEquals(Difficulty.Hard, model.state.value.session!!.effectiveAiDifficulty)
        assertEquals(Difficulty.Easy, model.state.value.displayedSettings!!.difficulty)
    }

    @Test fun fullVictoryBackLeadsToResults() = withGame { _, model, _ ->
        fullWin(model)
        ui.onNodeWithTag("completion-crown").assertExists()
        ui.onNodeWithTag("completion-dismiss").assertDoesNotExist()
        Espresso.pressBack()
        waitState(model) { it.route == SessionRoute.Results }
        ui.onNodeWithTag("results-exit").performClick()
        waitState(model) { it.canStart }
    }

    @Test fun exitKeepsGameGeometryUntilResults() = checkExitGeometry(holdClose = true)

    @Test fun fastExitKeepsDialogGeometryUntilResults() = checkExitGeometry(holdClose = false)

    private fun checkExitGeometry(holdClose: Boolean) = softIme {
        val changes = mutableListOf<String>()
        for (landscape in listOf(false, true)) {
            val label = "landscape=$landscape held=$holdClose"
            val release = CountDownLatch(if (holdClose) 1 else 0)
            val runtime = Runtime().apply {
                if (holdClose) beforeClose = { check(release.await(40, TimeUnit.SECONDS)) }
            }
            withGame(runtime = runtime) { scenario, model, _ ->
                val trace = CopyOnWriteArrayList<Pair<String, Rect>>()
                val previous = CompletionHandoffTrace.dialogLayoutSink
                try {
                    rotateAndAwaitDraw(scenario, landscape)
                    submit(model, "Аба")
                    waitState(model) { it.canSubmit && it.session!!.humanScore == 100L }
                    CompletionHandoffTrace.dialogLayoutSink = { id, bounds -> trace.add(id to bounds) }
                    ui.onNodeWithContentDescription("В главное меню").performClick()
                    waitState(model) { it.completion != null }
                    val confirm = ui.onNodeWithTag("completion-confirm").performScrollTo().assertIsDisplayed()
                    val tags = listOf("game-score", "game-history", "game-action-Skip", "score-booster", "city-submit",
                        "completion-dialog", "completion-score", "completion-confirm", "completion-dismiss")
                    fun geometry() = tags.associateWith { ui.onNodeWithTag(it, true).fetchSemanticsNode().boundsInWindow }
                    val before = geometry()
                    fun compare(tag: String, actual: Rect) {
                        val expected = before.getValue(tag)
                        val differences = listOf(actual.left - expected.left, actual.top - expected.top,
                            actual.width - expected.width, actual.height - expected.height)
                        if (differences.any { kotlin.math.abs(it) > 1f })
                            changes.add("$label $tag $expected -> $actual")
                    }
                    val id = model.state.value.completion!!.id
                    assertTrue("No initial panel placement", trace.any { it.first == id })
                    trace.clear()
                    confirm.performClick()
                    if (holdClose) {
                        waitState(model) { it.session?.status is GameStatus.Finished && it.operation == OperationPhase.Disposing }
                        val after = geometry()
                        android.util.Log.i("ExitGeometry", "$label ready=$before finalizing=$after")
                        after.forEach { (tag, bounds) -> compare(tag, bounds) }
                        confirm.assertIsNotEnabled()
                        ui.onNodeWithTag("completion-dismiss").assertIsNotEnabled()
                        ui.onNodeWithText("Завершение игры…").assertExists()
                        confirm.performTouchInput { click() }
                        outside()
                        Espresso.pressBack()
                        ui.waitForIdle()
                        assertEquals(id, model.state.value.completion?.id)
                        assertEquals(CompletionPhase.Finalizing, model.state.value.completion?.phase)
                        geometry().forEach { (tag, bounds) -> compare(tag, bounds) }
                    }
                    release.countDown()
                    waitState(model) { it.route == SessionRoute.Results }
                    ui.onNodeWithTag("completion-dialog").assertDoesNotExist()
                    ui.onNodeWithTag("results-exit").assertIsDisplayed()
                    assertEquals(1, runtime.closes.get())
                    assertEquals(1, runtime.commands.count { it is EngineCommand.Surrender })
                    // A fast exit may finish without another layout. Check every placement that did occur.
                    val placements = trace.filter { it.first == id }.map { it.second }
                    android.util.Log.i("ExitGeometry", "$label panel=${before["completion-dialog"]} placements=$placements")
                    placements.forEach { compare("completion-dialog", it) }
                } finally {
                    release.countDown()
                    CompletionHandoffTrace.dialogLayoutSink = previous
                }
            }
        }
        assertTrue(changes.joinToString("\n"), changes.isEmpty())
    }
}
