package com.cosmicpickle.citychain.session

import com.cosmicpickle.citychain.data.statistics.Milestones
import com.cosmicpickle.citychain.data.statistics.AchievementProgress
import com.cosmicpickle.citychain.data.statistics.PlayerProgress
import com.cosmicpickle.citychain.data.statistics.SessionOutcome
import com.cosmicpickle.citychain.data.statistics.StoredChains
import com.cosmicpickle.citychain.data.statistics.XpBonus
import com.cosmicpickle.citychain.data.statistics.sessionXpTestRules

import com.cosmicpickle.citychain.data.settings.*
import com.cosmicpickle.citychain.domain.ai.RandomSource
import com.cosmicpickle.citychain.domain.catalog.*
import com.cosmicpickle.citychain.domain.engine.*
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.search.InMemoryPlayerCitiesLookup
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class GameCoordinatorTest {
    private class Settings(mode: Difficulty) : LastGameSettingsRepository {
        val values = MutableStateFlow(Result.success(LastGameSettings(mode, GameLanguage.Russian)))
        var custom: Flow<LastGameSettings>? = null
        override val settings get() = custom ?: values.map { it.getOrThrow() }
        override suspend fun read() = settings.first()
        override suspend fun setDifficulty(difficulty: Difficulty): Unit = error("Read-only boundary")
        override suspend fun setLanguage(language: GameLanguage): Unit = error("Read-only boundary")
    }
    private class ManualWorker : GameWorker {
        val tasks = ArrayDeque<() -> Unit>()
        var closes = 0
        override fun execute(action: () -> Unit) { check(closes == 0); tasks.addLast(action) }
        override fun close() { closes++ }
        fun next() { tasks.removeFirst()() }
    }
    private class RuntimeFactory(val threshold: Boolean = false) : GameRuntimeFactory {
        var actions: ActionRewards? = null
        override fun actionRewards() = actions
        var opens = 0
        var closes = 0
        var failOpen = false
        var hintCostPoints = 0
        var battleRules: BattleRules? = null
        var replaySubmit = false
        var closeFailure: Exception? = null
        var closeAttempts = 0
        var before: (EngineCommand) -> Unit = {}
        var after: (EngineCommand, OperationCancellation) -> Unit = { _, _ -> }
        var inside = false
        val commands = mutableListOf<EngineCommand>()
        val humanNames = (0..20).map { "А${('б'.code + it).toChar()}ва" }

        override fun open(settings: LastGameSettings, cancellation: OperationCancellation): GameRuntime {
            opens++
            cancellation.throwIfCancelled()
            if (failOpen) throw IOException("open")
            fun city(id: String, name: String) = City(id, mapOf(GameLanguage.Russian to CityNames(name)), "RU")
            val cities = if (threshold) listOf(city("app-start", "Аба")) +
                (0..25).map { city("app-$it", "А${('б'.code + it).toChar()}ба") } +
                humanNames.mapIndexed { index, name -> city("human-$index", name) }
            else listOf(city("app-start", "Москва"), city("af", "Афины"), city("app-n", "Нью-Йорк"),
                city("k", "Казань"), city("one", "Анапа"), city("two", "Анапа"))
            val candidates = cities.map {
                val human = threshold && it.id.startsWith("human")
                AICandidate(it, CityGameplayData(it.id, GameLanguage.Russian, if (human) 3 else 1, if (human) 0.0 else 0.8))
            }
            val memory = InMemoryAICitiesStore(candidates, "fixture")
            val ai = object : AICitiesStore by memory {
                override fun visitCandidates(query: AICandidateQuery, consume: (AICandidate) -> Unit) {
                    memory.visitCandidates(query) { candidate ->
                        if (query.requiredFirstLetter == null) {
                            if (candidate.cityId == "app-start") consume(candidate)
                        } else if (!threshold || candidate.cityId.startsWith("app")) consume(candidate)
                    }
                }
            }
            // Two ordinary moves reach the Easy target in the short completion fixture.
            val targets = if (threshold) testScoreTargets else com.cosmicpickle.citychain.domain.scoring.ScoreTargets(60, 5000, 16500)
            val engine = GameEngine(targets, InMemoryPlayerCitiesLookup(cities, "fixture"), memory, ai, RandomSource { if (battleRules == null) .99999 else 0.0 }, "rules", com.cosmicpickle.citychain.domain.language.GameLanguageProfiles.russian.copy(rulesVersion = "rules"),
                actionRewards = actions, battleRules = battleRules ?: BattleRules())
            return object : GameRuntime {
                override fun restore(saved: SessionCheckpoint, cancellation: OperationCancellation) = engine.restore(saved)
                override val config = SessionConfig(settings.language, settings.difficulty, "rules", "fixture",
                    hintCostPoints = hintCostPoints, battle = settings.difficulty == Difficulty.Hard && battleRules != null)
                override fun readGameplay(cityIds: List<String>, cancellation: OperationCancellation) = cityIds.map { id ->
                    cancellation.throwIfCancelled(); candidates.single { it.cityId == id }.data
                }
                override fun execute(command: EngineCommand, cancellation: OperationCancellation): EngineResult {
                    check(!inside); inside = true
                    try {
                        cancellation.throwIfCancelled()
                        commands.add(command); before(command)
                        val result = engine.execute(command)
                        after(command, cancellation)
                        return if (replaySubmit && command is EngineCommand.Submit) engine.execute(command) else result
                    } finally { inside = false }
                }
                override fun close() { check(!inside); closeAttempts++; closeFailure?.let { throw it }; closes++ }
            }
        }
    }
    private class Fixture(val test: TestScope, mode: Difficulty = Difficulty.Hard, threshold: Boolean = false,
        deliver: ((() -> Unit) -> Unit) = { it() }, languages: List<GameLanguage> = listOf(GameLanguage.Russian),
        aiDelay: AiReplyDelay = AiReplyDelay {},
        statisticsOverride: com.cosmicpickle.citychain.data.statistics.ChainStatistics? = null) {
        val settings = Settings(mode)
        val worker = ManualWorker()
        val factory = RuntimeFactory(threshold)
        var id = 0
        val parent = SupervisorJob(test.coroutineContext[Job])
        var now = 0L
        val recorded = mutableListOf<Milestones>()
        val lengths = mutableListOf<Int>()
        val contributions = mutableListOf<Map<String, Int>>()
        var failStatistics = false
        val statistics = object : com.cosmicpickle.citychain.data.statistics.ChainStatistics {
            override fun history() = flowOf(lengths.toList())
            override val countries = flowOf(emptyMap<String, Long>())
            override val milestones = flowOf(Milestones())
            override suspend fun append(sessionId: String, length: Int, countries: Map<String, Int>, records: Milestones) {
                if (failStatistics) throw IOException()
                contributions.add(countries)
                recorded.add(records)
                lengths.add(length)
            }
        }
        val coordinator = GameCoordinator(CoroutineScope(test.coroutineContext + parent), settings, factory,
            worker, { "id-${++id}" }, deliver, StandardTestDispatcher(test.testScheduler), languages, aiDelay, nanoTime = { now }, statistics = statisticsOverride ?: statistics)
        val state get() = coordinator.state.value
        fun control() = test.testScheduler.runCurrent()
        fun pump() {
            repeat(100) {
                control()
                if (worker.tasks.isEmpty()) return
                worker.next()
            }
            error("Unexpected work loop")
        }
        fun start() { control(); coordinator.start(state.menuContext); pump() }
        fun submit(text: String) { coordinator.changeDraft(text); control(); coordinator.submit(state.inputContext!!); pump() }
        fun close() { coordinator.close(); pump(); parent.cancel() }
    }

    internal class Checkpoints : androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences> {
        override val data = MutableStateFlow(androidx.datastore.preferences.core.emptyPreferences())
        var writesBeforeFailure = -1
        override suspend fun updateData(transform: suspend (androidx.datastore.preferences.core.Preferences) ->
            androidx.datastore.preferences.core.Preferences): androidx.datastore.preferences.core.Preferences {
            if (writesBeforeFailure >= 0 && writesBeforeFailure-- == 0) throw IOException("checkpoint unavailable")
            return transform(data.value).also { data.value = it }
        }
    }

    private fun rewardedProfile(hearts: Int = 3) = PlayerProgress(
        totalXp = sessionXpTestRules.levels.thresholds[49],
        achievements = buildMap {
            put("no_borders", AchievementProgress(50, true))
            put("easy_change_of_course", AchievementProgress(1, true))
            if (hearts and 1 != 0) put("survival_wins_10", AchievementProgress(30, true))
            if (hearts and 2 != 0) put("battle_wins_10", AchievementProgress(10, true))
        },
    )

    @Test fun eachHeartAppliesToBothTimedModesAndActionsToEveryMode() = runTest {
        for (mode in Difficulty.entries) for (mask in 0..3) {
            val stats = StoredChains(Checkpoints(), 500, sessionXpTestRules)
            stats.writeProgress(rewardedProfile(mask))
            val f = Fixture(this, mode, statisticsOverride = stats)
            f.factory.actions = ActionRewards()
            f.factory.battleRules = BattleRules()
            try {
                f.start()
                val game = requireNotNull(f.state.session)
                assertEquals(GameActions(ActionStock(1, 1, 1, 1)), game.actions)
                val lives = listOf(3, 4, 4, 5)[mask]
                if (mode == Difficulty.Easy) assertNull(game.survival) else {
                    assertEquals(SurvivalState(lives, lives, 5), game.survival)
                    assertEquals(25, f.state.booster!!.seconds(f.now))
                }
            } finally { f.close() }
        }
    }

    @Test fun replacementUsesNewRewardsOnlyAfterConfirmationAndSuccessfulStart() = runTest {
        val stats = StoredChains(Checkpoints(), 500, sessionXpTestRules)
        stats.writeProgress(rewardedProfile())
        val disk = SavedPartyStore(Checkpoints())
        val f = Fixture(this, Difficulty.Medium, statisticsOverride = stats)
        f.factory.actions = ActionRewards()
        try {
            f.coordinator.attachSavedGames(disk)
            f.factory.failOpen = true
            f.start()
            f.factory.failOpen = false
            f.coordinator.retryOperation(f.state.operationId!!); f.pump()
            f.coordinator.useAction(f.state.inputContext!!, GameAction.Joker); f.pump()
            val spent = f.state.session!!.actions
            assertTrue(spent.jokerActive)
            assertEquals(0, spent.stock.joker)
            f.coordinator.pauseGame(); f.pump()
            f.coordinator.requestExit(); f.pump()
            val original = disk.read().party!!
            stats.reset(true)
            f.start()
            f.coordinator.cancelReplacement(); f.pump()
            assertEquals(original, disk.read().party)
            f.start()
            f.factory.failOpen = true
            f.coordinator.start(f.state.menuContext, replace = true); f.pump()
            assertEquals(original, disk.read().party)
            f.factory.failOpen = false
            f.coordinator.resumeGame(); f.pump()
            assertEquals(spent, f.state.session!!.actions)
            assertEquals(5, f.state.session!!.survival!!.lives)
            f.coordinator.pauseGame(); f.pump()
            f.coordinator.requestExit(); f.pump()
            f.start()
            f.coordinator.start(f.state.menuContext, replace = true); f.pump()
            assertEquals(GameActions(), f.state.session!!.actions)
            assertEquals(3, f.state.session!!.survival!!.lives)
        } finally { f.close() }
    }

    @Test fun losingOneOfFiveHeartsPreventsAnUnhurtWin() = runTest {
        val stats = StoredChains(Checkpoints(), 500, sessionXpTestRules)
        stats.writeProgress(rewardedProfile())
        val f = Fixture(this, Difficulty.Medium, statisticsOverride = stats)
        try {
            f.start()
            f.now += 25_000_000_000L
            testScheduler.advanceTimeBy(25000)
            f.pump()
            assertEquals(4, f.state.session!!.survival!!.lives)
            f.submit("Афины")
            f.submit("Казань")
            f.coordinator.confirmCompletion(f.state.completion!!.id); f.pump()
            val saved = stats.progress.first()
            assertEquals(1L, saved.statisticsFor(Difficulty.Medium).wins)
            assertEquals(0L, saved.statisticsFor(Difficulty.Medium).noLifeLossWins)
            assertEquals(0L, saved.achievements["survival_flawless"]?.amount ?: 0L)
        } finally { f.close() }
    }

    @Test fun continuingAfterVictoryDoesNotRefillTheJoker() = runTest {
        val stats = StoredChains(Checkpoints(), 500, sessionXpTestRules)
        stats.writeProgress(rewardedProfile())
        val f = Fixture(this, Difficulty.Easy, statisticsOverride = stats)
        f.factory.actions = ActionRewards()
        try {
            f.start()
            f.coordinator.useAction(f.state.inputContext!!, GameAction.Joker); f.pump()
            f.submit("Афины")
            f.submit("Казань")
            assertEquals(CompletionKind.LevelWin, f.state.completion!!.kind)
            f.coordinator.dismissCompletion(f.state.completion!!.id); f.pump()
            assertTrue(f.state.session!!.continuedAfterVictory)
            assertEquals(0, f.state.session!!.actions.stock.joker)
        } finally { f.close() }
    }

    @Test fun modeStartsAreRegisteredOnlyOnSuccessAndReplacementKeepsTheOriginalStart() = runTest {
        val stats = StoredChains(Checkpoints(), 500, sessionXpTestRules)
        val parties = SavedPartyStore(Checkpoints())
        val f = Fixture(this, Difficulty.Easy, statisticsOverride = stats)
        try {
            f.coordinator.attachSavedGames(parties); f.pump()
            f.factory.failOpen = true
            f.start()
            assertEquals(0L, stats.progress.first().statisticsFor(Difficulty.Easy).starts)
            f.factory.failOpen = false
            f.coordinator.retryOperation(f.state.operationId!!); f.pump()
            assertEquals(1L, stats.progress.first().statisticsFor(Difficulty.Easy).starts)
            f.coordinator.pauseGame(); f.pump()
            f.coordinator.resumeGame(); f.pump()
            assertEquals(1L, stats.progress.first().statisticsFor(Difficulty.Easy).starts)
            f.submit("Афины")
            f.coordinator.pauseGame(); f.pump()
            f.coordinator.requestExit(); f.pump()
            assertEquals(SessionRoute.Menu, f.state.route)
            f.start()
            assertTrue(f.state.confirmingReplacement)
            f.coordinator.start(f.state.menuContext, replace = true); f.pump()
            val totals = stats.progress.first().statisticsFor(Difficulty.Easy)
            assertEquals(2L, totals.starts)
            assertTrue(stats.progress.first().achievements.isEmpty())
            assertEquals(0L, totals.points)
            assertEquals(0L, totals.cities)
        } finally { f.close() }
    }

    @Test fun modeTimeExcludesExitDialogPauseAndBackgroundAcrossCheckpoint() = runTest {
        val stats = StoredChains(Checkpoints(), 500, sessionXpTestRules)
        val parties = SavedPartyStore(Checkpoints())
        val f = Fixture(this, Difficulty.Hard, statisticsOverride = stats)
        try {
            f.coordinator.attachSavedGames(parties); f.pump()
            f.start()
            f.now = 10
            f.coordinator.requestExit(); f.pump()
            f.now = 30
            f.coordinator.dismissCompletion(f.state.completion!!.id); f.pump()
            f.now = 40
            f.coordinator.pauseGame(); f.pump()
            assertEquals(20L, parties.read().party!!.modeStatistics!!.activeNanos)
            f.now = 50
            f.coordinator.background(); f.pump()
            f.now = 60
            f.coordinator.setForeground(true)
            f.coordinator.resumeGame(); f.pump()
            f.now = 70
            f.submit("Афины")
            val score = f.state.session!!.humanScore
            f.now = 90
            f.coordinator.requestExit(); f.pump()
            f.now = 110
            f.coordinator.confirmCompletion(f.state.completion!!.id); f.pump()
            val totals = stats.progress.first().statisticsFor(Difficulty.Hard)
            assertEquals(1L, totals.starts)
            assertEquals(0L, totals.wins)
            assertEquals(score, totals.points)
            assertEquals(1L, totals.cities)
            assertEquals(50L, totals.activeNanos)
            assertTrue(stats.progress.first().achievements.getValue("first_step").earned)
            assertEquals(1L, stats.progress.first().achievements.getValue("cities_1000").amount)
        } finally { f.close() }
    }

    @Test fun battleStatisticsCountBlockedAttackAndExcludeTurnsAfterVictory() = runTest {
        val stats = StoredChains(Checkpoints(), 500, sessionXpTestRules)
        val parties = SavedPartyStore(Checkpoints())
        val f = Fixture(this, Difficulty.Hard, threshold = true, statisticsOverride = stats)
        f.factory.battleRules = BattleRules(minShields = 2, maxShields = 2, shieldValue = 60,
            initialHealth = 121, endingSeries = 3)
        try {
            f.coordinator.attachSavedGames(parties); f.pump()
            f.start()
            repeat(6) { index ->
                f.now = (index + 1) * 1_000_000_000L
                f.submit(f.factory.humanNames[index])
                if (index in 0..1) assertEquals(120, f.state.session!!.battle!!.health)
            }
            assertEquals(0, f.state.session!!.battle!!.health)
            assertEquals(0L, stats.progress.first().statisticsFor(Difficulty.Hard).wins)
            f.coordinator.dismissCompletion(f.state.completion!!.id); f.pump()
            f.now += 1_000_000_000L
            f.submit(f.factory.humanNames[6])
            assertTrue(f.state.session!!.history.moves.any { it.battleDoubled })
            repeat(3) {
                f.now += f.state.booster!!.remainingNanos(f.now)
                f.coordinator.changeDraft("old"); f.pump()
            }
            assertEquals(SessionOutcome.Defeat, f.state.results!!.outcome)
            val totals = stats.progress.first().statisticsFor(Difficulty.Hard)
            assertEquals(0L, totals.wins)
            assertEquals(121L, totals.damage)
            val cards = stats.progress.first().achievements
            assertEquals(7L, cards.getValue("battle_hit_streak_50").amount)
            assertTrue(cards.getValue("battle_hit_streak_3").earned)
            assertFalse(cards.getValue("battle_hit_streak_6").earned)
            assertEquals(7L, cards.getValue("battle_hit_streak_6").amount)
            assertEquals(2L, cards.getValue("battle_shield_ending").amount)
            assertEquals(2L, cards.getValue("battle_shields_20").amount)
            assertFalse(cards.containsKey("battle_first_battle"))
            assertEquals(7L, totals.cities)
            assertEquals(6L, totals.attacks)
            assertEquals(6L, totals.matches)
            assertEquals(2L, totals.endingShields)
            assertEquals(2L, totals.timedShieldCount)
            assertEquals(3_000_000_000L, totals.averageShieldRemovalNanos)
        } finally { f.close() }
    }

    @Test fun shieldTimingIncludesPartialBattleAndSurvivesPause() = runTest {
        val stats = StoredChains(Checkpoints(), 500, sessionXpTestRules)
        val f = Fixture(this, Difficulty.Hard, threshold = true, statisticsOverride = stats)
        f.factory.battleRules = BattleRules(minShields = 2, maxShields = 2, shieldValue = 60,
            initialHealth = 200, endingSeries = 1)
        try {
            f.coordinator.attachSavedGames(SavedPartyStore(Checkpoints())); f.pump()
            f.start()
            f.now = 2_000_000_000L
            f.coordinator.pauseGame(); f.pump()
            f.now = 12_000_000_000L
            f.coordinator.resumeGame(); f.pump()
            f.now = 13_000_000_000L
            f.submit(f.factory.humanNames.first())
            assertEquals(1, f.state.session!!.battle!!.remaining)
            f.now = 20_000_000_000L
            f.coordinator.requestExit(); f.pump()
            f.coordinator.confirmCompletion(f.state.completion!!.id); f.pump()
            val totals = stats.progress.first().statisticsFor(Difficulty.Hard)
            assertEquals(1L, totals.timedShieldCount)
            assertEquals(3_000_000_000L, totals.averageShieldRemovalNanos)
            assertEquals(10_000_000_000L, totals.activeNanos)
        } finally { f.close() }
    }

    @Test fun modeCitiesExcludePaidHintsAndIncludeTextCorrections() = runTest {
        for (paid in listOf(false, true)) {
            val stats = StoredChains(Checkpoints(), 500, sessionXpTestRules)
            val f = Fixture(this, Difficulty.Hard, statisticsOverride = stats)
            try {
                f.start()
                if (paid) {
                    f.coordinator.requestCityHint(f.state.inputContext!!); f.pump()
                    f.submit(requireNotNull(f.state.session!!.paidHint).name)
                } else {
                    f.submit("Афини")
                    val correction = requireNotNull(f.state.game.hint)
                    f.coordinator.tapHint(correction); f.pump()
                    f.submit(correction.playedName)
                }
                f.coordinator.requestExit(); f.pump()
                f.coordinator.confirmCompletion(f.state.completion!!.id); f.pump()
                assertEquals(if (paid) 0L else 1L, stats.progress.first().statisticsFor(Difficulty.Hard).cities)
            } finally { f.close() }
        }
    }

    @Test fun obsoleteUnfinishedTimedGameIsRemovedBeforeMenuBecomesReady() = runTest {
        for (difficulty in listOf(Difficulty.Medium, Difficulty.Hard)) {
            val disk = Checkpoints()
            val config = SessionConfig(GameLanguage.Russian, difficulty, "rules", "fixture")
            val party = SavedParty(SessionCheckpoint.from(GameSession.newGame("obsolete", config)))
            val encoded = PartyCodec.encode(party)
            val flag = java.io.DataInputStream(encoded.inputStream()).use { input ->
                input.readInt(); repeat(5) { input.readUTF() }; input.readInt(); input.readInt()
                encoded.size - input.available()
            }
            val old = (encoded.copyOfRange(0, flag) + encoded.copyOfRange(flag + 1, encoded.size - 2)).apply { this[3] = 4 }
            val key = androidx.datastore.preferences.core.byteArrayPreferencesKey("party")
            val other = androidx.datastore.preferences.core.stringPreferencesKey("unrelated")
            disk.data.value = androidx.datastore.preferences.core.mutablePreferencesOf(key to old, other to "preserved")
            val store = SavedPartyStore(disk)
            val f = Fixture(this, difficulty)
            try {
                f.coordinator.attachSavedGames(store); f.pump()
                assertNull(f.state.savedGameSummary)
                assertNull(store.read().party)
                assertEquals("preserved", disk.data.value[other])
                assertTrue(f.lengths.isEmpty())
                assertTrue(f.state.canStart)
            } finally { f.close() }
        }
    }

    @Test fun continuedWinPersistsBonusProgressAndAwardsOnceOnExit() = runTest {
        val sessions = SavedPartyStore(Checkpoints())
        val rules = sessionXpTestRules
        val country = rules.bonuses.getValue(XpBonus.Country).copy(count = 2)
        val stats = StoredChains(Checkpoints(), 500, rules.copy(bonuses = rules.bonuses + (XpBonus.Country to country)))
        val f = Fixture(this, Difficulty.Easy, statisticsOverride = stats)
        try {
            f.coordinator.attachSavedGames(sessions)
            f.reach(CompletionKind.LevelWin)
            f.coordinator.dismissCompletion(f.state.completion!!.id)
            f.pump()
            assertTrue(f.state.session!!.continuedAfterVictory)
            assertEquals(1, sessions.read().party!!.rewards!!.bonuses.counts[XpBonus.Country])
            assertEquals(0L, stats.progress.first().totalXp)
            f.coordinator.pauseGame(); f.pump()
            f.coordinator.resumeGame(); f.pump()
            f.coordinator.requestExit(); f.pump()
            val id = f.state.completion!!.id
            f.coordinator.confirmCompletion(id)
            f.coordinator.confirmCompletion(id)
            f.pump()
            assertEquals(SessionRoute.Results, f.state.route)
            val results = f.state.results!!
            assertEquals(SessionOutcome.Victory, results.outcome)
            assertEquals(100L, results.reward!!.victoryXp)
            assertEquals(70L, results.reward.bonuses.single { it.type == XpBonus.Country }.xp)
            assertEquals(results.currentXp, stats.progress.first().totalXp)
            assertEquals(1, stats.history().first().size)
            assertNull(sessions.read().party)
        } finally { f.close() }
    }

    @Test fun explicitEarlyExitDoesNotTurnEngineSurrenderIntoDefeat() = runTest {
        val stats = StoredChains(Checkpoints(), 500, sessionXpTestRules)
        val f = Fixture(this, Difficulty.Hard, statisticsOverride = stats)
        try {
            f.start()
            f.submit("Афины")
            f.coordinator.requestExit(); f.pump()
            f.coordinator.confirmCompletion(f.state.completion!!.id); f.pump()
            assertEquals(SessionOutcome.Completed, f.state.results!!.outcome)
            assertNotNull(f.state.results!!.reward)
            assertNull(f.state.results!!.reward!!.victoryXp)
        } finally { f.close() }
    }

    @Test fun restartAfterRewardCommitOnlyClearsThePendingCheckpoint() = runTest {
        val disk = Checkpoints()
        val sessions = SavedPartyStore(disk)
        val stats = StoredChains(Checkpoints(), 500, sessionXpTestRules)
        val first = Fixture(this, Difficulty.Easy, statisticsOverride = stats)
        var earnedXp: Long
        try {
            first.coordinator.attachSavedGames(sessions)
            first.reach(CompletionKind.LevelWin)
            disk.writesBeforeFailure = 1
            first.coordinator.confirmCompletion(first.state.completion!!.id); first.pump()
            earnedXp = stats.progress.first().totalXp
            assertTrue(earnedXp > 0)
            assertTrue(sessions.read().party!!.finishConfirmed)
            assertEquals(CompletionPhase.FinalizeFailed, first.state.completion!!.phase)
        } finally { first.close() }
        val recovered = Fixture(this, Difficulty.Easy, statisticsOverride = stats)
        try {
            recovered.coordinator.attachSavedGames(sessions); recovered.pump()
            assertEquals(SessionRoute.Menu, recovered.state.route)
            assertNull(sessions.read().party)
            assertEquals(earnedXp, stats.progress.first().totalXp)
            assertEquals(1, stats.history().first().size)
        } finally { recovered.close() }
    }

    @Test fun survivalDeadlineExpiresWithoutFramesAndFinalizesOnce() = runTest {
        val disk = SavedPartyStore(Checkpoints())
        val stats = StoredChains(Checkpoints(), 500, sessionXpTestRules)
        val f = Fixture(this, Difficulty.Medium, statisticsOverride = stats)
        try {
            f.coordinator.attachSavedGames(disk)
            f.start()
            assertEquals(25, f.state.booster!!.seconds(f.now))
            f.coordinator.changeDraft("old"); f.pump()
            repeat(3) { index ->
                f.now += 25_000_000_000L
                testScheduler.advanceTimeBy(25000)
                f.pump()
                if (index < 2) {
                    assertEquals(2 - index, f.state.session!!.survival!!.lives)
                    assertEquals("", f.state.draft)
                    assertEquals(25, f.state.booster!!.seconds(f.now))
                    assertNull(f.state.session!!.playerRequiredLetter)
                    assertEquals(2 - index, disk.read().party!!.engine.survival!!.lives)
                }
            }
            assertEquals(SessionRoute.Results, f.state.route)
            assertEquals(SessionOutcome.Defeat, f.state.results!!.outcome)
            assertEquals(0L, f.state.results!!.reward!!.totalXp)
            assertNull(disk.read().party)
            assertEquals(3, f.factory.commands.count { it is EngineCommand.LoseLife })
            assertTrue(stats.history().first().isEmpty())
        } finally { f.close() }
    }

    @Test fun battleVictoryDecisionSurvivesPauseAndFinalizesWithoutAiWork() = runTest {
        val disk = SavedPartyStore(Checkpoints())
        val f = Fixture(this, Difficulty.Hard, threshold = true)
        f.factory.battleRules = BattleRules(minShields = 1, maxShields = 1, shieldValue = 10,
            initialHealth = 20, endingSeries = 1)
        try {
            f.coordinator.attachSavedGames(disk); f.start()
            assertEquals(20, f.state.session!!.battle!!.health)
            f.submit(f.factory.humanNames.first())
            assertEquals(CompletionKind.LevelWin, f.state.completion!!.kind)
            assertTrue(f.state.completion!!.battleVictory)
            assertEquals(0, f.state.session!!.battle!!.health)
            assertEquals(0, f.factory.commands.count { it is EngineCommand.MakeAiMove })
            val saved = disk.read().party!!
            assertEquals(GameStatus.AwaitingFinishOrContinue, saved.engine.status)
            assertNull(saved.engine.completion)
            assertEquals(2, saved.engine.moves.size)
            assertEquals(0, saved.engine.battle!!.health)
            f.coordinator.pauseGame(); f.pump()
            f.coordinator.resumeGame(); f.pump()
            assertTrue(f.state.completion!!.battleVictory)
            f.coordinator.confirmCompletion(f.state.completion!!.id); f.pump()
            assertEquals(SessionRoute.Results, f.state.route)
            assertEquals(0, f.factory.commands.count { it is EngineCommand.MakeAiMove })
            assertEquals(listOf(2), f.lengths)
            assertNull(disk.read().party)
        } finally { f.close() }
    }

    @Test fun bothLengthShieldVariantsContributeToTheSameCounter() {
        val config = SessionConfig(GameLanguage.Russian, Difficulty.Hard, "rules", "fixture", battle = true)
        val shields = listOf(BattleShield.Length(7, 2), BattleShield.Length(13, 1), BattleShield.Country())
        val battle = BattleState(5000, 3000, shields, 2, 0, null, "аник".toList())
        val session = GameSession.newGame("lengths", config, battle = battle)
        val result = ModePartyStatistics(0).result(session)
        assertEquals(2L, result.lengthShields)
        assertEquals(0L, result.countryShields)
    }

    @Test fun historicalBattleScoreVictoryFinalizesOnce() = runTest {
        val disk = SavedPartyStore(Checkpoints())
        val f = Fixture(this, Difficulty.Hard, threshold = true)
        f.factory.battleRules = BattleRules()
        val config = SessionConfig(GameLanguage.Russian, Difficulty.Hard, "rules", "fixture", battle = true)
        val battle = BattleState(16500, 12000, listOf(BattleShield.Ending('а')), 1, 0, null, "ани".toList())
        val victory = HumanVictoryReason.BattleScoreTargetReached
        val historical = SessionCheckpoint.from(GameSession.newGame("historic", config, battle = battle)).copy(
            revision = 2,
            status = GameStatus.Finished(GameResult.HumanWon(victory)),
            victory = victory,
            completion = CompletionReason.BattleScoreTargetReached,
            moves = listOf(SessionCheckpoint.AcceptedMove(Player.App, "app-start", "Аба", 0, false),
                SessionCheckpoint.AcceptedMove(Player.Human, "human-0", f.factory.humanNames.first(), 5200, false)),
        )
        disk.replace(0, SavedParty(historical, finishConfirmed = true))
        try {
            f.coordinator.attachSavedGames(disk)
            f.pump()
            assertEquals(listOf(2), f.lengths)
            assertNull(disk.read().party)
            f.coordinator.attachSavedGames(disk)
            f.pump()
            assertEquals(listOf(2), f.lengths)
            assertTrue(f.factory.commands.isEmpty())
        } finally { f.close() }
    }

    @Test fun battleTimeoutUsesPausedTimeAndDurableState() = runTest {
        val disk = SavedPartyStore(Checkpoints())
        val f = Fixture(this, Difficulty.Hard)
        f.factory.battleRules = BattleRules()
        try {
            f.coordinator.attachSavedGames(disk); f.start()
            val battle = f.state.session!!.battle!!
            f.now = 5_000_000_000L
            f.coordinator.pauseGame(); f.pump()
            f.now += 60_000_000_000L
            f.coordinator.resumeGame(); f.pump()
            assertEquals(20, f.state.booster!!.seconds(f.now))
            assertEquals(battle, f.state.session!!.battle)
            repeat(3) { loss ->
                f.now += f.state.booster!!.remainingNanos(f.now)
                f.coordinator.changeDraft("old"); f.pump()
                if (loss < 2) {
                    assertEquals(2 - loss, f.state.session!!.survival!!.lives)
                    assertEquals(battle, disk.read().party!!.engine.battle)
                    assertEquals(25, f.state.booster!!.seconds(f.now))
                }
            }
            assertEquals(SessionRoute.Results, f.state.route)
            assertNull(disk.read().party)
            assertEquals(3, f.factory.commands.count { it is EngineCommand.LoseLife })
        } finally { f.close() }
    }

    @Test fun survivalClockPausesAndTimeoutWinsAgainstLateSubmit() = runTest {
        val f = Fixture(this, Difficulty.Medium)
        try {
            f.start()
            f.now = 5_000_000_000L
            f.coordinator.pauseGame(); f.pump()
            assertEquals(20, f.state.booster!!.seconds(f.now))
            f.now += 100_000_000_000L
            f.coordinator.resumeGame(); f.pump()
            assertEquals(20, f.state.booster!!.seconds(f.now))
            f.coordinator.changeDraft("Афины"); f.pump()
            val input = f.state.inputContext!!
            f.now += 20_000_000_000L
            f.coordinator.submit(input); f.pump()
            assertEquals(2, f.state.session!!.survival!!.lives)
            assertEquals(0, f.factory.commands.count { it is EngineCommand.Submit })
            assertEquals(25, f.state.booster!!.seconds(f.now))
        } finally { f.close() }
    }

    @Test fun survivalRecordsAcceptedCitiesDespiteLifeLossAndRetriesStatistics() = runTest {
        val store = SavedPartyStore(Checkpoints())
        val f = Fixture(this, Difficulty.Medium)
        try {
            f.coordinator.attachSavedGames(store)
            f.start()
            f.submit("Афины")
            val acceptedLength = f.state.session!!.history.moves.size
            assertTrue(acceptedLength > 1)
            f.failStatistics = true
            repeat(3) {
                f.now += f.state.booster!!.remainingNanos(f.now)
                f.coordinator.setForeground(true)
                f.pump()
            }
            assertEquals(CompletionKind.Defeat, f.state.completion!!.kind)
            assertEquals(CompletionError.Statistics, f.state.completion!!.error)
            assertTrue(store.read().party!!.finishConfirmed)
            assertEquals(0, store.read().party!!.engine.survival!!.lives)
            f.failStatistics = false
            f.coordinator.retryCompletion(f.state.completion!!.id); f.pump()
            assertEquals(SessionRoute.Results, f.state.route)
            assertEquals(listOf(acceptedLength), f.lengths)
            assertNull(store.read().party)
        } finally { f.close() }
    }

    @Test fun survivalRestoresPartialCountdownAndConfirmedDefeatAcrossOwners() = runTest {
        val parties = SavedPartyStore(Checkpoints())
        val stats = com.cosmicpickle.citychain.data.statistics.StoredChains(Checkpoints(), 500)
        val original = Fixture(this, Difficulty.Medium, statisticsOverride = stats)
        try {
            original.coordinator.attachSavedGames(parties); original.start()
            original.submit("Афины")
            original.now += original.state.booster!!.remainingNanos(original.now)
            original.coordinator.setForeground(true); original.pump()
            original.now += 4_500_000_000L
            original.coordinator.background(); original.pump()
            assertEquals(2, parties.read().party!!.engine.survival!!.lives)
        } finally { original.close() }

        val resumed = Fixture(this, Difficulty.Medium, statisticsOverride = stats)
        var chainLength = 0
        try {
            resumed.now = 900_000_000_000L
            resumed.coordinator.attachSavedGames(parties); resumed.pump()
            assertTrue(resumed.state.hasSavedGame)
            resumed.coordinator.resumeGame(); resumed.pump()
            assertEquals(21, resumed.state.booster!!.seconds(resumed.now))
            assertEquals(2, resumed.state.session!!.survival!!.lives)
            assertNull(resumed.state.session!!.playerRequiredLetter)
            chainLength = resumed.state.session!!.history.moves.size
            resumed.now += resumed.state.booster!!.remainingNanos(resumed.now)
            resumed.coordinator.setForeground(true); resumed.pump()
            resumed.now += resumed.state.booster!!.remainingNanos(resumed.now)
            resumed.coordinator.setForeground(true)
            resumed.control(); resumed.worker.next(); resumed.control()
            // The confirmed terminal checkpoint can survive interruption independently of UI.
            assertTrue(parties.read().party?.finishConfirmed == true || stats.history().first() == listOf(chainLength))
        } finally { resumed.close() }

        val fresh = Fixture(this, Difficulty.Medium, statisticsOverride = stats)
        try {
            fresh.coordinator.attachSavedGames(parties); fresh.pump()
            assertEquals(listOf(chainLength), stats.history().first())
            assertEquals(mapOf("RU" to 1L), stats.countries.first())
            assertFalse(fresh.state.hasSavedGame)
            assertNull(parties.read().party)
        } finally { fresh.close() }
    }

    @Test fun survivalHintFloorAndValidationAndDialogFreeze() = runTest {
        val f = Fixture(this, Difficulty.Medium, threshold = true, aiDelay = AiReplyDelay { delay(1000) })
        val second = 1_000_000_000L
        try {
            f.start()
            f.now = 8 * second
            f.coordinator.requestCityHint(f.state.inputContext!!); f.control()
            f.now += 60 * second
            f.pump()
            assertEquals(17, f.state.booster!!.seconds(f.now))
            f.coordinator.changeDraft(f.factory.humanNames[0]); f.control()
            f.coordinator.submit(f.state.inputContext!!); f.control()
            f.now += 60 * second
            f.pump()
            assertEquals(GameStep.WaitingForAi, f.state.game.step)
            val before = f.state.booster!!.value(f.now)
            f.now += 60 * second
            assertEquals(before, f.state.booster!!.value(f.now))
            testScheduler.advanceTimeBy(1000); f.pump()
            assertTrue(f.state.canSubmit)
            assertTrue(f.state.booster!!.level(f.now) > 1)
            f.coordinator.requestCityHint(f.state.inputContext!!); f.pump()
            assertTrue(f.state.booster!!.value(f.now) >= 50)
            f.coordinator.requestExit(); f.control()
            val frozen = f.state.booster!!.remaining(f.now)
            f.now += 100 * second
            assertEquals(frozen, f.state.booster!!.remaining(f.now))
            f.coordinator.cancelExit(); f.pump()
            assertEquals(3, f.state.session!!.survival!!.lives)
        } finally { f.close() }
    }

    @Test fun interruptedConfirmedExitRecordsStatisticsOnceAndClearsCheckpoint() = runTest {
        val disk = Checkpoints()
        val parties = SavedPartyStore(disk)
        val stats = com.cosmicpickle.citychain.data.statistics.StoredChains(Checkpoints(), 500)
        val original = Fixture(this, statisticsOverride = stats)
        var length = 0
        try {
            original.coordinator.attachSavedGames(parties)
            original.start()
            original.submit("Афины")
            length = original.state.session!!.history.moves.size
            original.coordinator.requestExit(); original.pump()
            original.coordinator.confirmCompletion(original.state.completion!!.id)
            original.control() // Confirmation is durable; the worker has not finished yet.
            assertTrue(parties.read().party!!.finishConfirmed)
            assertTrue(stats.history().first().isEmpty())
        } finally { original.close() }

        val interrupted = Fixture(this, statisticsOverride = stats)
        try {
            disk.writesBeforeFailure = 0 // Simulate process interruption after statistics commit.
            interrupted.coordinator.attachSavedGames(parties); interrupted.pump()
            assertEquals(listOf(length), stats.history().first())
            assertTrue(parties.read().party!!.finishConfirmed)
        } finally { interrupted.close() }

        val fresh = Fixture(this, statisticsOverride = stats)
        try {
            fresh.coordinator.attachSavedGames(parties); fresh.pump()
            assertEquals(SessionRoute.Menu, fresh.state.route)
            assertTrue(fresh.state.canStart)
            assertFalse(fresh.state.hasSavedGame)
            assertNull(parties.read().party)
            assertEquals(listOf(length), stats.history().first())
            assertEquals(mapOf("RU" to 1L), stats.countries.first())
        } finally { fresh.close() }
    }

    @Test fun savedBeforeAiAndRetriedWithoutResubmittingOrLosingWinDecision() = runTest {
        val disk = Checkpoints()
        val store = SavedPartyStore(disk)
        val f = Fixture(this, Difficulty.Easy, aiDelay = AiReplyDelay { delay(1000) })
        try {
            f.coordinator.attachSavedGames(store)
            f.start()
            disk.writesBeforeFailure = 1
            f.submit("Афины")
            assertEquals(OperationPhase.Failed, f.state.operation)
            assertEquals(1, store.read().party!!.engine.moves.size)
            f.coordinator.retryOperation(f.state.operationId!!)
            f.pump()
            assertEquals(GameStatus.AppTurn, store.read().party!!.engine.status)
            val score = f.state.session!!.humanScore
            f.coordinator.pauseGame(); f.pump()
            testScheduler.advanceTimeBy(2000); f.pump()
            assertTrue(f.state.paused)
            assertEquals(0, f.factory.commands.count { it is EngineCommand.MakeAiMove })
            f.coordinator.resumeGame(); f.coordinator.resumeGame(); f.pump()
            testScheduler.advanceTimeBy(1000); f.pump()
            assertEquals(score, f.state.session!!.humanScore)
            assertEquals(1, f.factory.commands.count { it is EngineCommand.Submit })
            assertEquals(1, f.factory.commands.count { it is EngineCommand.MakeAiMove })
            f.submit("Казань")
            f.coordinator.pauseGame(); f.pump()
            f.coordinator.resumeGame(); f.pump()
            testScheduler.advanceTimeBy(1000); f.pump()
            assertEquals(CompletionKind.LevelWin, f.state.completion?.kind)
        } finally { f.close() }
    }

    @Test fun restoredMenuShowsAcceptedSpellingInSavedLanguage() = runTest {
        val disk = SavedPartyStore(Checkpoints())
        val original = Fixture(this)
        try {
            original.coordinator.attachSavedGames(disk)
            original.start()
            original.coordinator.pauseGame(); original.pump()
            val entry = disk.read()
            val party = requireNotNull(entry.party)
            val snapshot = party.engine
            val move = snapshot.moves.single().copy(spelling = "Moskva")
            disk.replace(entry.version, party.copy(engine = snapshot.copy(
                config = snapshot.config.copy(language = GameLanguage.English), moves = listOf(move))))
        } finally { original.close() }
        val fresh = Fixture(this)
        try {
            fresh.coordinator.attachSavedGames(disk); fresh.pump()
            assertEquals(GameLanguage.Russian, fresh.state.displayedSettings!!.language)
            assertEquals("EN - Moskva", fresh.state.savedGameSummary?.subtitle)
        } finally { fresh.close() }
    }

    @Test fun interruptionDuringOpeningRestoresExactlyOneFirstCity() = runTest {
        val disk = SavedPartyStore(Checkpoints())
        val stats = StoredChains(Checkpoints(), 500, sessionXpTestRules)
        stats.writeProgress(rewardedProfile())
        val f = Fixture(this, Difficulty.Medium, statisticsOverride = stats)
        f.factory.actions = ActionRewards()
        try {
            f.factory.hintCostPoints = 500
            f.coordinator.attachSavedGames(disk); f.control()
            f.coordinator.start(f.state.menuContext); f.control()
            f.worker.next(); f.control()
            val opening = disk.read().party!!
            assertTrue(opening.engine.moves.isEmpty())
            assertEquals(GameActions(ActionStock(1, 1, 1, 1)), opening.engine.actions)
            assertEquals(SurvivalState(5, 5, 5), opening.engine.survival)
            assertEquals(500, opening.engine.config.hintCostPoints)
            f.coordinator.background(); f.pump()
            assertEquals(SessionRoute.Menu, f.state.route)
            assertTrue(f.state.hasSavedGame)
            assertNull(f.state.savedGameSummary?.subtitle)
            stats.reset(true)
            f.factory.hintCostPoints = 200
            f.coordinator.setForeground(true)
            f.coordinator.resumeGame(); f.pump()
            assertEquals(opening.engine.sessionId, f.state.session!!.sessionId)
            assertEquals(opening.engine.actions, f.state.session!!.actions)
            assertEquals(opening.engine.survival, f.state.session!!.survival)
            assertEquals(1, f.state.session!!.history.moves.size)
            assertEquals(1, f.factory.commands.count { it is EngineCommand.Start })
            assertEquals(200, f.state.session!!.config.hintCostPoints)
            assertEquals(200, disk.read().party!!.engine.config.hintCostPoints)
        } finally { f.close() }
    }

    @Test fun resumeUsesNewHintPriceAndKeepsPreviousPurchase() = runTest {
        val disk = SavedPartyStore(Checkpoints())
        val original = Fixture(this, threshold = true)
        val previous = try {
            original.factory.hintCostPoints = 500
            original.coordinator.attachSavedGames(disk)
            original.start()
            original.submit(original.factory.humanNames.first())
            original.coordinator.requestCityHint(original.state.inputContext!!)
            original.pump()
            requireNotNull(disk.read().party)
        } finally { original.close() }
        val previousHint = requireNotNull(previous.engine.hint)
        val oldCheckpoint = previous.engine.copy(
            // Give the saved player enough points to exercise both full prices.
            moves = previous.engine.moves.map { if (it.player == Player.Human) it.copy(points = 1200) else it },
            hintSpend = 500,
        )
        disk.replace(disk.read().version, previous.copy(engine = oldCheckpoint))

        val fresh = Fixture(this, threshold = true)
        try {
            fresh.factory.hintCostPoints = 200
            fresh.coordinator.attachSavedGames(disk); fresh.pump()
            fresh.coordinator.resumeGame(); fresh.pump()
            val restored = requireNotNull(fresh.state.session)
            assertEquals(200, restored.config.hintCostPoints)
            assertEquals(oldCheckpoint.revision, restored.revision)
            assertEquals(700L, restored.humanScore)
            assertEquals(previousHint, restored.paidHint)
            assertEquals(oldCheckpoint.copy(config = oldCheckpoint.config.copy(hintCostPoints = 200)),
                disk.read().party!!.engine)

            fresh.coordinator.requestCityHint(fresh.state.inputContext!!); fresh.pump()
            assertEquals(previousHint.name, fresh.state.draft)
            assertEquals(500L, fresh.state.session!!.hintSpend)
            fresh.submit(previousHint.name)
            fresh.coordinator.requestCityHint(fresh.state.inputContext!!); fresh.pump()
            assertNotNull(fresh.state.session!!.paidHint)
            assertEquals(700L, fresh.state.session!!.hintSpend)
            assertEquals(500L, fresh.state.session!!.humanScore)
        } finally { fresh.close() }
    }

    @Test fun ignoreOldAiResultAndRetainOriginalOnFailedReplacement() = runTest {
        var late: (() -> Unit)? = null
        var hold = false
        val f = Fixture(this, deliver = { if (hold) late = it else it() })
        try {
            f.coordinator.attachSavedGames(SavedPartyStore(Checkpoints()))
            f.start()
            f.coordinator.changeDraft("Афины"); f.control()
            f.coordinator.submit(f.state.inputContext!!); f.control()
            f.worker.next(); f.control()
            hold = true
            f.worker.next()
            f.coordinator.pauseGame(); f.pump()
            f.coordinator.requestExit(); f.pump()
            val sessionId = f.factory.commands.first().header.sessionId
            f.coordinator.start(f.state.menuContext); f.control()
            f.factory.failOpen = true
            hold = false
            f.coordinator.start(f.state.menuContext, replace = true); f.pump()
            assertTrue(f.state.hasSavedGame)
            f.factory.failOpen = false
            f.coordinator.resumeGame(); f.pump()
            late!!(); f.pump()
            assertEquals(sessionId, f.state.session!!.sessionId)
            assertEquals(3, f.state.session!!.history.moves.size)
            assertTrue(f.lengths.isEmpty())
        } finally { f.close() }
    }

    @Test fun backgroundKeepsCorrectionSelectionAndActiveTimeAcrossFreshOwner() = runTest {
        val disk = SavedPartyStore(Checkpoints())
        val first = Fixture(this)
        try {
            first.coordinator.attachSavedGames(disk)
            first.start()
            first.submit("Афины")
            first.now += 400_000_000L
            first.submit("Казаньь")
            first.coordinator.editorPosition(1, 3, true)
            first.coordinator.background()
            first.pump()
            val stored = disk.read().party!!
            assertNotNull(stored.correctedId)
            assertEquals(400_000_000L, stored.answerNanos)
            val resumed = Fixture(this)
            try {
                resumed.now = 900_000_000_000L
                resumed.coordinator.attachSavedGames(disk)
                resumed.pump()
                assertEquals(SessionRoute.Menu, resumed.state.route)
                resumed.coordinator.resumeGame(); resumed.pump()
                assertEquals(first.state.draft, resumed.state.draft)
                assertEquals(first.state.game.hint?.cityId, resumed.state.game.hint?.cityId)
                val editor = resumed.state.resumeEditor!!
                assertEquals(1, editor.start)
                assertEquals(3, editor.end)
                assertTrue(editor.openIme)
                assertEquals(stored.boosterUnits, resumed.state.booster!!.remaining(resumed.now).units)
                resumed.coordinator.pauseGame(); resumed.pump()
                assertEquals(stored.answerNanos, disk.read().party!!.answerNanos)
            } finally { resumed.close() }
        } finally { first.close() }
    }

    @Test fun correctionUsesFinalChoiceTimeAndNeverChargesAnError() = runTest {
        val f = Fixture(this)
        try {
            f.start()
            f.submit("Афины")
            val first = f.state.session!!.humanScore
            f.submit("Казаньь")
            val choice = requireNotNull(f.state.session!!.pendingChoice)
            assertEquals(2, f.state.booster!!.level(f.now))
            f.now += 11_000_000_000L
            f.coordinator.confirm(f.state.inputContext!!, choice.token, choice.candidates.first().cityId)
            f.pump()
            assertEquals(1, f.factory.commands.filterIsInstance<EngineCommand.Confirm>().last().multiplier)
            assertEquals(first * 2, f.state.session!!.humanScore)
            assertEquals(f.state.session!!.history.moves.size, f.state.session!!.completedChainLength)
            assertEquals(112, f.state.booster!!.value(f.now))
        } finally { f.close() }
    }

    @Test fun dismissingHistoryQuestionDuringAiTurnDoesNotStartBooster() = runTest {
        val f = Fixture(this, aiDelay = AiReplyDelay { delay(1000) })
        try {
            f.start()
            f.submit("Афины")
            assertEquals(GameStep.WaitingForAi, f.state.game.step)
            val links = f.coordinator.historyLinks
            links.select("https://www.geonames.org/123/")
            f.control()
            links.dismiss(requireNotNull(links.request.value).id)
            f.control()
            val before = f.state.booster!!.value(f.now)
            f.now += 10_000_000_000L
            assertEquals(before, f.state.booster!!.value(f.now))
            testScheduler.advanceTimeBy(1000)
            f.pump()
            assertTrue(f.state.canSubmit)
            assertEquals(before, f.state.booster!!.value(f.now))
        } finally { f.close() }
    }

    @Test fun historyQuestionFreezesBoosterUntilLastPauseEnds() = runTest {
        val f = Fixture(this)
        try {
            f.start()
            f.submit("Афины")
            val links = f.coordinator.historyLinks
            val before = f.state.booster!!.value(f.now)
            links.select("https://www.geonames.org/123/")
            f.control()
            val question = requireNotNull(links.request.value)
            f.now += 30_000_000_000L
            assertEquals(before, f.state.booster!!.value(f.now))
            f.coordinator.setForeground(false)
            links.dismiss(question.id)
            f.control()
            f.now += 30_000_000_000L
            assertEquals(before, f.state.booster!!.value(f.now))
            f.coordinator.setForeground(true)
            f.control()
            assertTrue(f.state.booster!!.value(f.now + 1_000_000_000L) < before)
        } finally { f.close() }
    }

    @Test fun boosterUsesPressTimeAcrossValidationAndOverlappingPauses() = runTest {
        val f = Fixture(this, threshold = true)
        val second = 1_000_000_000L
        try {
            f.start()
            f.submit(f.factory.humanNames[0])
            f.now = 3 * second
            f.coordinator.requestExit(); f.control()
            f.coordinator.setForeground(false); f.control()
            f.now += 40 * second
            f.coordinator.cancelExit(); f.control()
            f.now += 40 * second
            f.coordinator.setForeground(true); f.control()
            f.now += 4 * second
            assertEquals(50, f.state.booster!!.value(f.now))
            f.coordinator.changeDraft(f.factory.humanNames[1]); f.control()
            f.coordinator.submit(f.state.inputContext!!)
            f.now += 30 * second
            f.pump()
            assertEquals(300L, f.state.session!!.humanScore)
            assertEquals(120, f.state.booster!!.value(f.now))
            f.submit("Не существует")
            assertEquals(120, f.state.booster!!.value(f.now))
            f.coordinator.requestCityHint(f.state.inputContext!!); f.pump()
            assertEquals(70, f.state.booster!!.value(f.now))
            f.coordinator.requestCityHint(f.state.inputContext!!); f.pump()
            assertEquals(70, f.state.booster!!.value(f.now))
            f.submit(f.state.draft)
            assertEquals(300L, f.state.session!!.humanScore)
            assertEquals(70, f.state.booster!!.value(f.now))
        } finally { f.close() }
    }

    @Test fun acceptedMovesPublishBeforeOneDelayIncludingAutoConfirmAndFuzzyConfirm() = runTest {
        for (millis in listOf(1000L, 2000L)) {
            for (input in listOf("Афины", "Анапа", "Афиныы")) {
                var waits = 0
                val deliveries = mutableListOf<() -> Unit>()
                val f = Fixture(this, deliver = { deliveries.add(it); it() },
                    aiDelay = AiReplyDelay { waits++; delay(millis) })
                try {
                    f.start()
                    assertEquals(0, waits)
                    val host = Any()
                    f.coordinator.startScoreGainHost(host, f.state.session!!.sessionId); f.control()
                    f.coordinator.changeDraft(input); f.control()
                    val context = f.state.inputContext!!
                    f.coordinator.submit(context); f.coordinator.submit(context); f.pump()
                    if (input == "Афиныы") {
                        assertEquals(0, waits) // A fuzzy hint alone is not a move.
                        val choice = f.state.session!!.pendingChoice!!
                        f.coordinator.confirm(f.state.inputContext!!, choice.token, choice.candidates.first().cityId)
                        f.pump()
                    }
                    assertEquals(1, waits)
                    assertEquals(GameStep.WaitingForAi, f.state.game.step)
                    assertEquals(OperationPhase.Executing, f.state.operation)
                    assertEquals(2, f.state.session!!.history.moves.size)
                    val score = f.state.session!!.humanScore
                    assertTrue(score > 0)
                    assertEquals(score, f.state.scoreGains.single().points)
                    assertFalse(f.state.canEdit); assertFalse(f.state.canSubmit)
                    assertTrue(f.state.awaitingAiReply)
                    assertEquals('а', f.state.game.lastPlayerLetter)
                    assertEquals('а', f.state.playerInputLetter)
                    assertTrue(f.worker.tasks.isEmpty())
                    assertFalse(f.factory.commands.any { it is EngineCommand.MakeAiMove })
                    // Duplicate the acceptance delivery while a different work is reserved.
                    deliveries.last().invoke()
                    f.coordinator.submit(context); f.pump()
                    assertEquals(1, waits)
                    testScheduler.advanceTimeBy(millis - 1); f.pump()
                    assertEquals(GameStep.WaitingForAi, f.state.game.step)
                    testScheduler.advanceTimeBy(1); f.pump()
                    assertEquals(1, f.factory.commands.count { it is EngineCommand.MakeAiMove })
                    assertEquals(score, f.state.session!!.humanScore)
                    assertEquals(OperationPhase.Idle, f.state.operation)
                    assertFalse(f.state.awaitingAiReply)
                    assertEquals(f.state.session!!.requiredFirstLetter, f.state.playerInputLetter)
                    testScheduler.advanceTimeBy(2000); f.pump()
                    assertEquals(1, waits)
                    assertEquals(1, f.factory.commands.count { it is EngineCommand.MakeAiMove })
                } finally { f.close() }
            }
        }
    }

    @Test fun playerLetterStaysFrozenWhileAiCommandExecutes() = runTest {
        val f = Fixture(this, aiDelay = AiReplyDelay { delay(1000) })
        try {
            f.start(); f.submit("Афины")
            assertEquals('н', f.state.session!!.requiredFirstLetter)
            assertEquals('а', f.state.playerInputLetter)
            testScheduler.advanceTimeBy(1000); f.control()
            assertEquals(1, f.worker.tasks.size)
            assertTrue(f.state.awaitingAiReply)
            assertEquals('а', f.state.playerInputLetter)
            f.coordinator.changeDraft("Новый"); f.coordinator.submit(f.state.inputContext!!); f.control()
            assertEquals("", f.state.draft)
            f.pump()
            assertTrue(f.state.canEdit)
            assertEquals('к', f.state.playerInputLetter)
            assertEquals(1, f.factory.commands.count { it is EngineCommand.MakeAiMove })
        } finally { f.close() }
    }

    @Test fun invalidInputAndUnconfirmedHintDoNotStartTimers() = runTest {
        var waits = 0
        val f = Fixture(this, aiDelay = AiReplyDelay { waits++; delay(1000) })
        try {
            f.start(); f.submit("Не существует")
            assertTrue(f.state.problem is SessionProblem.Rejected)
            f.submit("Афиныы")
            assertNotNull(f.state.game.hint)
            testScheduler.advanceTimeBy(3000); f.pump()
            assertEquals(0, waits)
            assertEquals(1, f.state.session!!.history.moves.size)
        } finally { f.close() }
    }

    @Test fun waitingIsCancelledByReleaseOrOwnerCloseWithoutHoldingWorker() = runTest {
        for (release in listOf(true, false)) {
            var cancelled = 0
            val f = Fixture(this, aiDelay = AiReplyDelay {
                try { delay(2000) } finally { if (!currentCoroutineContext().isActive) cancelled++ }
            })
            try {
                f.start(); f.submit("Афины")
                assertEquals(GameStep.WaitingForAi, f.state.game.step)
                if (release) f.coordinator.releaseSession() else f.parent.cancel()
                f.pump()
                assertEquals(1, cancelled)
                assertEquals(1, f.factory.closes) // Cleanup did not wait for the deadline.
                if (release) f.start()
                if (release) assertNull(f.state.game.lastPlayerLetter)
                val fresh = f.state.session
                testScheduler.advanceTimeBy(3000); f.pump()
                assertSame(fresh, f.state.session)
                assertFalse(f.factory.commands.any { it is EngineCommand.MakeAiMove })
            } finally { f.close() }
        }
    }

    @Test fun queuedTimerCallbackCannotLaunchAfterReleaseAndNewSession() = runTest {
        lateinit var f: Fixture
        f = Fixture(this, aiDelay = AiReplyDelay {
            delay(1000)
            // The actor receives release before the timer's already completed continuation.
            f.coordinator.releaseSession()
        })
        try {
            f.start(); f.submit("Афины")
            testScheduler.advanceTimeBy(1000); f.pump()
            assertEquals(SessionRoute.Menu, f.state.route)
            assertEquals(1, f.factory.closes)
            f.start()
            val fresh = f.state.session
            testScheduler.advanceTimeBy(3000); f.pump()
            assertSame(fresh, f.state.session)
            assertEquals(1, fresh!!.history.moves.size)
            assertFalse(f.factory.commands.any { it is EngineCommand.MakeAiMove })
        } finally { f.close() }
    }

    @Test fun exitDuringWaitStaysResponsiveAndRetryDoesNotWaitAgain() = runTest {
        for (cancelExit in listOf(false, true)) {
            var waits = 0
            val f = Fixture(this, aiDelay = AiReplyDelay { waits++; delay(2000) })
            try {
                f.start()
                f.factory.before = { if (it is EngineCommand.MakeAiMove) throw IOException("AI") }
                f.submit("Афины")
                f.coordinator.requestExit(); f.control()
                assertFalse(f.state.exitRequest!!.ready)
                assertNull(f.state.completion)
                if (cancelExit) {
                    f.coordinator.cancelExit(); f.control()
                    assertNull(f.state.exitRequest)
                }
                testScheduler.advanceTimeBy(1999); f.pump()
                assertEquals(GameStep.WaitingForAi, f.state.game.step)
                testScheduler.advanceTimeBy(1); f.pump()
                assertEquals(OperationPhase.Failed, f.state.operation)
                assertTrue(f.state.awaitingAiReply)
                assertEquals('а', f.state.playerInputLetter)
                val command = f.factory.commands.last()
                val score = f.state.session!!.humanScore
                f.factory.before = {}
                f.coordinator.retryOperation(f.state.operationId!!); f.pump()
                assertEquals(command, f.factory.commands.last())
                assertEquals(1, waits)
                assertEquals(score, f.state.session!!.humanScore)
                assertEquals(3, f.state.session!!.history.moves.size)
                if (cancelExit) assertNull(f.state.completion)
                else {
                    assertTrue(f.state.exitRequest!!.ready)
                }
            } finally { f.close() }
        }
    }

    @Test fun scoreVictoryAndExhaustionWaitButContinueDoesNot() = runTest {
        for (mode in listOf(Difficulty.Easy, Difficulty.Hard)) {
            var waits = 0
            val f = Fixture(this, mode, aiDelay = AiReplyDelay { waits++; delay(1000) })
            try {
                f.start()
                f.submit("Афины"); testScheduler.advanceTimeBy(1000); f.pump()
                f.submit("Казань")
                assertEquals(GameStep.WaitingForAi, f.state.game.step)
                assertNull(f.state.completion)
                testScheduler.advanceTimeBy(1000); f.pump()
                assertEquals(2, waits)
                if (mode == Difficulty.Easy) {
                    assertEquals(CompletionKind.LevelWin, f.state.completion!!.kind)
                    f.coordinator.continueGame(f.state.inputContext!!); f.pump()
                    assertEquals(2, waits)
                    assertTrue(f.factory.commands.last() is EngineCommand.Continue)
                }
                assertEquals(CompletionKind.FullWin, f.state.completion!!.kind)
            } finally { f.close() }
        }
    }

    @Test fun replacingStateSubscriberWithSameOwnerDoesNotRestartWait() = runTest {
        var waits = 0
        val f = Fixture(this, aiDelay = AiReplyDelay { waits++; delay(2000) })
        var subscription: Job? = null
        try {
            f.start(); f.submit("Афины")
            val operationId = f.state.operationId
            subscription = launch { f.coordinator.state.collect {} }; f.control()
            testScheduler.advanceTimeBy(1000)
            subscription.cancel()
            subscription = launch { f.coordinator.state.collect {} }; f.control()
            assertEquals(operationId, f.state.operationId)
            assertEquals('а', f.state.playerInputLetter)
            testScheduler.advanceTimeBy(1000); f.pump()
            assertEquals(1, waits)
            assertEquals(1, f.factory.commands.count { it is EngineCommand.MakeAiMove })
        } finally { subscription?.cancel(); f.close() }
    }

    @Test fun scoreGainQueueKeepsBurstsClaimsOnceAndDropsHiddenHostAwards() = runTest {
        val f = Fixture(this, threshold = true)
        try {
            f.start()
            assertTrue(f.state.scoreGains.isEmpty())
            val host = Any()
            f.coordinator.startScoreGainHost(host, f.state.session!!.sessionId); f.control()
            f.factory.replaySubmit = true // AlreadyApplied can deliver a previously unseen accepted move.
            f.factory.humanNames.take(3).forEach(f::submit)
            val gains = f.state.scoreGains
            assertEquals(3, gains.size)
            assertEquals(3, gains.map { it.id }.distinct().size)
            assertTrue(gains.all { it.points > 0 })
            assertEquals(listOf(100L, 200L, 300L), gains.map { it.points })
            assertEquals(listOf(0L, 100L, 300L), gains.map { it.before })
            assertEquals(listOf(100L, 300L, 600L), gains.map { it.after })
            assertEquals(f.state.session!!.humanScore, gains.sumOf { it.points })
            val receipt = async { f.coordinator.claimScoreGains(host) }; f.control()
            assertEquals(gains, receipt.await())
            val duplicate = async { f.coordinator.claimScoreGains(host) }; f.control()
            assertTrue(duplicate.await().isEmpty())
            f.submit("Не существует")
            assertTrue(f.state.scoreGains.isEmpty())
            f.coordinator.stopScoreGainHost(host); f.control()
            f.submit(f.factory.humanNames[3])
            assertTrue(f.state.scoreGains.isEmpty())
            val restored = Any()
            f.coordinator.startScoreGainHost(restored, f.state.session!!.sessionId); f.control()
            val stale = async { f.coordinator.claimScoreGains(host) }; f.control()
            assertTrue(stale.await().isEmpty())
            f.submit(f.factory.humanNames[4])
            assertEquals(1, f.state.scoreGains.size)
            f.coordinator.requestExit(); f.pump()
            assertTrue(f.state.scoreGains.isEmpty())
        } finally { f.close() }
    }

    @Test fun scoreGainsIgnoreBaselineSameSnapshotAiAndZeroAndPreserveLongPoints() = runTest {
        val f = Fixture(this)
        try {
            f.start()
            val baseline = f.state.session!!
            val appMove = baseline.history.moves.single()
            val humanCity = City("human", mapOf(GameLanguage.Russian to CityNames("Аба")))
            val human = Move(Player.Human, humanCity, GameLanguage.Russian, 'а', LetterRange(2, 3), 0)
            assertTrue(newScoreGains(null, baseline).isEmpty())
            assertTrue(newScoreGains(baseline, baseline).isEmpty())
            val zero = baseline.withAcceptedHistory(listOf(appMove, human))
            assertTrue(newScoreGains(baseline, zero).isEmpty())
            val full = baseline.withAcceptedHistory(listOf(appMove, human.copy(points = Long.MAX_VALUE)))
            assertEquals(Long.MAX_VALUE, newScoreGains(baseline, full).single().points)
            assertTrue(newScoreGains(full, full).isEmpty())
        } finally { f.close() }
    }

    @Test fun lateLanguageSelectorEventCannotChangeLiveSessionOrWritePreferences() = runTest {
        val f=Fixture(this,languages=listOf(GameLanguage.Russian,GameLanguage.English))
        try {
            f.start()
            val session=f.state.session
            val selected=f.state.selectedSettings
            f.coordinator.changeLanguage(1,f.state.menuContext);f.pump()
            assertSame(session,f.state.session);assertEquals(selected,f.state.selectedSettings)
            assertEquals(SettingsChange.Idle,f.state.settingsChange)
            assertEquals(GameLanguage.Russian,f.settings.read().language)
            f.coordinator.requestExit();f.pump()
            f.coordinator.changeLanguage(1,f.state.menuContext);f.pump()
            assertEquals(GameLanguage.Russian,f.state.session!!.config.language)
            assertEquals(selected,f.state.selectedSettings)
        } finally { f.close() }
    }

    private fun Fixture.reach(kind: CompletionKind) {
        start()
        if (kind == CompletionKind.Exit) { coordinator.requestExit(); pump() }
        else { submit("Афины"); submit("Казань") }
        assertEquals(kind, state.completion!!.kind)
    }

    @Test fun fastestCountsErrorsButExcludesBackgroundAndValidationLatency() = runTest {
        val f = Fixture(this)
        try {
            f.start()
            f.now = 2_000_000_000
            f.submit("Нетгорода")
            f.coordinator.setForeground(false)
            f.pump()
            f.now += 10_000_000_000
            f.coordinator.setForeground(true)
            f.pump()
            f.now += 3_240_000_000
            f.factory.replaySubmit = true
            f.factory.before = { f.now += 1_000_000_000 }
            f.submit("Афины")
            f.coordinator.requestExit()
            f.pump()
            f.coordinator.confirmCompletion(f.state.completion!!.id)
            f.pump()
            val records = f.recorded.single()
            assertEquals(5_240_000_000L, records.fastestNanos)
            assertEquals("Афины", records.name!!.spelling)
            assertEquals(1, records.countries)
        } finally { f.close() }
    }

    @Test fun explicitChoiceUsesFinalPressAndRetainsBestAcrossTurns() = runTest {
        val f = Fixture(this)
        try {
            f.start()
            f.now = 9_000_000_000
            f.submit("Афины")
            f.now += 1_000_000_000
            f.submit("Казаньь")
            val choice = requireNotNull(f.state.session!!.pendingChoice)
            f.now += 2_000_000_000
            f.coordinator.confirm(f.state.inputContext!!, choice.token, choice.candidates.first().cityId)
            f.pump()
            f.coordinator.requestExit()
            f.pump()
            f.coordinator.confirmCompletion(f.state.completion!!.id)
            f.pump()
            assertEquals(3_000_000_000L, f.recorded.single().fastestNanos)
            assertEquals(1, f.recorded.single().countries)
        } finally { f.close() }
    }

    @Test fun hintedOnlyExitRecordsFullHistoryWithoutCountryCredit() = runTest {
        val f = Fixture(this)
        try {
            f.start()
            f.coordinator.requestCityHint(f.state.inputContext!!)
            f.pump()
            f.submit(requireNotNull(f.state.session!!.paidHint).name)
            val length = f.state.session!!.history.moves.size
            assertTrue(length >= 2)
            f.coordinator.requestExit()
            f.pump()
            f.coordinator.confirmCompletion(f.state.completion!!.id)
            f.pump()
            assertEquals(listOf(length), f.lengths)
            assertTrue(f.contributions.single().isEmpty())
            assertEquals(Milestones(chain = length), f.recorded.single())
        } finally { f.close() }
    }

    @Test fun cancelledExitDoesNotRecordAndConfirmedExitRecordsWithoutName() = runTest {
        val f = Fixture(this)
        try {
            f.start()
            f.submit("Афины")
            val length = f.state.session!!.history.moves.size
            f.coordinator.requestExit()
            f.pump()
            f.coordinator.dismissCompletion(f.state.completion!!.id)
            f.pump()
            assertTrue(f.lengths.isEmpty())
            f.coordinator.requestExit()
            f.pump()
            f.coordinator.confirmCompletion(f.state.completion!!.id)
            f.pump()
            assertEquals(listOf(length), f.lengths)
            assertEquals(listOf(mapOf("RU" to 1)), f.contributions)
        } finally { f.close() }
    }

    @Test fun retryStatisticsDoesNotRepeatWriteOrClose() = runTest {
        val f = Fixture(this, Difficulty.Easy)
        try {
            f.reach(CompletionKind.LevelWin)
            val id = f.state.completion!!.id
            val length = f.state.session!!.history.moves.size
            f.failStatistics = true
            f.coordinator.confirmCompletion(id)
            f.pump()
            assertEquals(CompletionError.Statistics, f.state.completion!!.error)
            f.failStatistics = false
            f.coordinator.retryCompletion(id)
            f.pump()
            assertEquals(listOf(length), f.lengths)
            assertEquals(length, f.recorded.single().chain)
            assertEquals(listOf(mapOf("RU" to 2)), f.contributions)
            assertEquals(1, f.factory.closes)
        } finally { f.close() }
    }

    @Test fun completionMatrixShowsResultsAndRecordsOnce() = runTest {
        for (kind in CompletionKind.entries.filter { it != CompletionKind.Defeat }) {
            val f = Fixture(this, if (kind == CompletionKind.LevelWin) Difficulty.Easy else Difficulty.Hard)
            try {
                f.reach(kind)
                val modal = f.state.completion!!
                assertTrue(modal.canDecide)
                val session = f.state.session!!
                val expected = if (session.humanCorrectMoves > 0) listOf(session.history.moves.size) else emptyList()
                f.coordinator.confirmCompletion(modal.id)
                f.coordinator.confirmCompletion(modal.id)
                f.pump()
                assertEquals(expected, f.lengths)
                assertEquals(expected, f.recorded.map { it.chain })
                assertEquals(expected.map { session.humanScore.takeIf { it > 0 } }, f.recorded.map { it.score })
                assertEquals(expected.map { mapOf("RU" to session.humanCorrectMoves) }, f.contributions)
                assertNull(f.state.session)
                assertNull(f.state.completion)
                assertEquals(1, f.factory.closes)
                assertEquals(SessionRoute.Results, f.state.route)
                assertFalse(f.state.canStart)
                val context = f.state.menuContext
                f.coordinator.backToMenu(context)
                f.coordinator.backToMenu(context)
                f.pump()
                assertEquals(SessionRoute.Menu, f.state.route)
                assertTrue(f.state.canStart)
                assertEquals(expected, f.lengths)
            } finally { f.close() }
        }
    }

    @Test fun explicitFailureExitDoesNotRetryEngineOrBlockOnClose() = runTest {
        val f = Fixture(this)
        try {
            f.reach(CompletionKind.Exit)
            val id = f.state.completion!!.id
            f.factory.before = { if (it is EngineCommand.Surrender) throw IOException("finish") }
            f.coordinator.confirmCompletion(id)
            f.pump()
            assertEquals(CompletionPhase.FinalizeFailed, f.state.completion!!.phase)
            val commands = f.factory.commands.size
            f.factory.closeFailure = IOException("close")
            f.coordinator.exitAfterCompletionFailure(id)
            f.pump()
            assertEquals(SessionRoute.Results, f.state.route)
            assertEquals(commands, f.factory.commands.size)
            assertNull(f.state.session)
        } finally { f.factory.closeFailure = null; f.close() }
    }

    @Test fun failedFinalizationRetriesSameCommandOnly() = runTest {
        val f = Fixture(this)
        try {
            f.reach(CompletionKind.Exit)
            val id = f.state.completion!!.id
            f.factory.before = { if (it is EngineCommand.Surrender) throw IOException("finish") }
            f.coordinator.confirmCompletion(id); f.pump()
            assertEquals(CompletionPhase.FinalizeFailed, f.state.completion!!.phase)
            f.factory.before = {}
            f.factory.closeFailure = IOException("cleanup")
            f.coordinator.retryCompletion(id); f.pump()
            assertEquals(CompletionPhase.FinalizeFailed, f.state.completion!!.phase)
            f.factory.closeFailure = null
            f.coordinator.retryCompletion(id); f.pump()
            assertEquals(SessionRoute.Results, f.state.route)
            val commands = f.factory.commands.filterIsInstance<EngineCommand.Surrender>()
            assertEquals(2, commands.size)
            assertEquals(commands[0].header, commands[1].header)
        } finally { f.close() }
    }

    @Test fun dismissLevelContinuesHardAndFullWinDismissShowsResults() = runTest {
        val f = Fixture(this, Difficulty.Easy)
        try {
            f.reach(CompletionKind.LevelWin)
            val modal = f.state.completion!!
            f.coordinator.dismissCompletion(modal.id); f.coordinator.dismissCompletion(modal.id); f.pump()
            assertEquals(1, f.factory.commands.count { it is EngineCommand.Continue })
            assertTrue(f.lengths.isEmpty())
            assertEquals(Difficulty.Easy, f.state.selectedSettings!!.difficulty)
            assertEquals(Difficulty.Hard, f.state.session!!.effectiveAiDifficulty)
            assertEquals(CompletionKind.FullWin, f.state.completion!!.kind)
            val full = f.state.completion!!
            f.coordinator.dismissCompletion(full.id); f.pump()
            assertEquals(listOf(mapOf("RU" to 2)), f.contributions)
            assertEquals(0L, f.recorded.single().fastestNanos)
            assertNull(f.state.session)
        } finally { f.close() }
    }

    @Test fun initialStateAndAllModesPinSettingsAndStartExactlyOnce() = runTest {
        for (mode in Difficulty.entries) {
            val f = Fixture(this, mode)
            try {
                assertEquals(SessionRoute.Menu, f.state.route); assertNull(f.state.session); assertFalse(f.state.canStart)
                f.control()
                val token = f.state.menuContext
                f.coordinator.start(token); f.coordinator.start(token); f.control()
                assertEquals(OperationPhase.Starting, f.state.operation)
                assertFalse(f.state.canSubmit); assertEquals(0, f.factory.opens)
                f.pump()
                assertEquals(1, f.factory.opens)
                assertEquals(1, f.state.session!!.history.moves.size)
                assertEquals(mode, f.state.session!!.config.difficulty)
                assertTrue(f.state.canSubmit)
                f.settings.values.value = Result.success(LastGameSettings(Difficulty.Hard))
                f.control(); assertEquals(mode, f.state.session!!.config.difficulty)
                f.coordinator.start(f.state.menuContext); f.pump(); assertEquals(1, f.factory.opens)
            } finally { f.close() }
        }
    }

    @Test fun readOnlySourceFailuresRetryAndLateOldSubscriptionDoNotResetGame() = runTest {
        val f = Fixture(this)
        try {
            f.settings.values.value = Result.failure(IOException("settings"))
            f.control(); f.coordinator.start(f.state.menuContext); f.pump()
            assertEquals(0, f.factory.opens); assertTrue(f.state.settings is SourceState.Error)
            f.settings.values.value = Result.success(LastGameSettings())
            f.coordinator.retrySettings(); f.start()
            val session = f.state.session
            val context = f.state.inputContext
            val gate = CompletableDeferred<Unit>()
            f.settings.custom = flow {
                withContext(NonCancellable) { gate.await() }
                emit(LastGameSettings(Difficulty.Medium))
            }
            f.coordinator.retrySettings(); f.control()
            f.settings.custom = flowOf(LastGameSettings(Difficulty.Hard))
            f.coordinator.retrySettings(); f.control()
            gate.complete(Unit); f.control()
            assertEquals(Difficulty.Hard, (f.state.settings as SourceState.Ready).value.difficulty)
            assertSame(session, f.state.session)
        } finally { f.close() }
    }

    @Test fun duplicateButtonImeStaleContextAndAlreadyAppliedNeverDuplicateAiOrPoints() = runTest {
        val f = Fixture(this)
        try {
            f.start(); f.factory.replaySubmit = true
            f.coordinator.changeDraft("Афины"); f.control()
            val context = f.state.inputContext!!
            f.coordinator.submit(context); f.coordinator.submit(context); f.control()
            assertFalse(f.state.canSubmit)
            f.pump()
            val snapshot = f.state.session!!
            assertEquals(3, snapshot.history.moves.size); assertEquals(30L, snapshot.humanScore)
            assertEquals(1, f.factory.commands.count { it is EngineCommand.Submit })
            assertEquals(1, f.factory.commands.count { it is EngineCommand.MakeAiMove })
            f.coordinator.submit(context); f.pump(); assertSame(snapshot, f.state.session)
            f.submit("Афины") // wrong current first letter: accepted data must not change.
            assertSame(snapshot, f.state.session); assertTrue(f.state.problem is SessionProblem.Rejected)
        } finally { f.close() }
    }

    @Test fun fuzzyChoiceRetainsFullListAndOldChoiceCannotConfirm() = runTest {
        val f = Fixture(this)
        try {
            f.start(); f.submit("Анапо")
            assertTrue(f.state.canConfirm); assertTrue(f.state.canSubmit)
            val snapshot = f.state.session!!
            val choice = snapshot.pendingChoice!!
            assertEquals(2, choice.candidates.size)
            val old = f.state.inputContext!!
            f.coordinator.cancelChoice(old, choice.token); f.pump()
            f.coordinator.confirm(old, choice.token, choice.candidates.first().cityId); f.pump()
            assertEquals(GameStatus.HumanTurn, f.state.session!!.status)
            assertEquals(1, f.state.session!!.history.moves.size)
            f.submit("Афиныы")
            assertTrue(f.state.canConfirm); assertEquals(0L, f.state.session!!.humanScore)
            val fuzzy = f.state.session!!.pendingChoice!!
            f.coordinator.confirm(f.state.inputContext!!, fuzzy.token, fuzzy.candidates.first().cityId); f.pump()
            assertEquals(3, f.state.session!!.history.moves.size)
        } finally { f.close() }
    }

    @Test fun startFailureClosesRuntimeAndExplicitRetryCreatesOnlyOneSuccessfulStart() = runTest {
        val f = Fixture(this)
        try {
            f.factory.before = { if (it is EngineCommand.Start) throw IOException("start") }
            f.start(); assertNull(f.state.session); assertEquals(OperationPhase.Failed, f.state.operation)
            assertEquals(1, f.factory.closes)
            f.factory.before = {}
            f.coordinator.retryOperation(f.state.operationId!!); f.pump()
            assertEquals(2, f.factory.opens); assertEquals(1, f.state.session!!.history.moves.size)
        } finally { f.close() }
    }

    @Test fun failedAiRetriesOnlySameAiCommandAndRetainsHumanPoints() = runTest {
        val f = Fixture(this)
        try {
            f.start()
            f.factory.before = { if (it is EngineCommand.MakeAiMove) throw IOException("AI") }
            f.submit("Афины")
            assertEquals(OperationPhase.Failed, f.state.operation)
            assertEquals(2, f.state.session!!.history.moves.size); assertEquals(30L, f.state.session!!.humanScore)
            val first = f.factory.commands.last().header
            f.coordinator.requestExit(); f.control()
            assertFalse(f.state.exitRequest!!.ready)
            f.factory.before = {}
            f.coordinator.retryOperation(f.state.operationId!!); f.pump()
            assertEquals(first, f.factory.commands.last().header)
            assertEquals(3, f.state.session!!.history.moves.size); assertEquals(30L, f.state.session!!.humanScore)
            assertTrue(f.state.exitRequest!!.ready)
            assertEquals(1, f.factory.commands.count { it is EngineCommand.Submit })
        } finally { f.close() }
    }

    @Test fun exitWaitsForStartAndHumanThenAiAndCoalescesWithoutFinishing() = runTest {
        val f = Fixture(this)
        try {
            f.control(); f.coordinator.start(f.state.menuContext); f.control()
            f.coordinator.requestExit(); f.coordinator.requestExit(); f.control()
            assertFalse(f.state.exitRequest!!.ready)
            f.pump(); assertTrue(f.state.exitRequest!!.ready)
            val start = f.state.session
            f.coordinator.cancelExit(); f.control(); assertSame(start, f.state.session)
            f.coordinator.changeDraft("Афины"); f.control()
            f.coordinator.submit(f.state.inputContext!!); f.control()
            f.coordinator.requestExit(); f.control(); f.pump()
            assertEquals(3, f.state.session!!.history.moves.size); assertTrue(f.state.exitRequest!!.ready)
            assertFalse(f.state.canSubmit)
            assertFalse(f.factory.commands.any { it is EngineCommand.Finish || it is EngineCommand.Surrender || it is EngineCommand.Abandon })
            val game = f.state.session
            f.coordinator.cancelExit(); f.control(); assertSame(game, f.state.session)
        } finally { f.close() }
    }

    @Test fun victoryContinueAndFinishPreserveEnginePhasesAndDoNotMakeExtraAiMove() = runTest {
        val f = Fixture(this, Difficulty.Easy, threshold = true)
        try {
            f.start()
            for (name in f.factory.humanNames) {
                f.submit(name)
                if (f.state.canContinue) break
            }
            assertTrue(f.state.canContinue); assertFalse(f.state.canSubmit)
            assertEquals(GameStatus.AwaitingFinishOrContinue, f.state.session!!.status)
            val victory = f.state.session!!.humanVictory
            val historySize = f.state.session!!.history.moves.size
            val aiCalls = f.factory.commands.count { it is EngineCommand.MakeAiMove }
            f.coordinator.continueGame(f.state.inputContext!!); f.pump()
            assertEquals(historySize + 1, f.state.session!!.history.moves.size)
            assertEquals(aiCalls, f.factory.commands.count { it is EngineCommand.MakeAiMove })
            assertEquals(victory, f.state.session!!.humanVictory); assertTrue(f.state.canFinish)
            f.coordinator.finishGame(f.state.inputContext!!); f.pump()
            assertTrue(f.state.session!!.status is GameStatus.Finished)
            assertFalse(f.state.canStart); assertFalse(f.state.canSubmit)
            assertEquals(CompletionKind.FullWin, f.state.completion!!.kind)
        } finally { f.close() }
    }

    @Test fun delayedCommittedCompletionCannotOverwriteNewSessionAndClosesOnce() = runTest {
        val held = mutableListOf<() -> Unit>()
        var hold = true
        val f = Fixture(this, deliver = { if (hold) held.add(it) else it() })
        try {
            f.start(); assertNull(f.state.session) // engine committed, delivery held.
            f.coordinator.releaseSession(); f.pump()
            assertEquals(1, f.factory.closes)
            hold = false; f.start()
            val fresh = f.state.session
            held.forEach { it() }; f.control()
            assertSame(fresh, f.state.session); assertEquals(2, f.factory.opens)
        } finally { f.close() }
        assertEquals(2, f.factory.closes); assertEquals(1, f.worker.closes)
    }

    @Test fun parentCancellationAndReleaseBeforeWorkStillCleanupWithoutPublishing() = runTest {
        val f = Fixture(this)
        f.control(); f.coordinator.start(f.state.menuContext); f.control()
        f.coordinator.releaseSession(); f.control(); f.pump()
        assertEquals(0, f.factory.opens)
        f.start()
        val snapshot = f.state.session
        f.parent.cancel(); f.pump(); f.coordinator.close(); f.pump()
        assertSame(snapshot, f.state.session)
        assertEquals(1, f.factory.closes); assertEquals(1, f.worker.closes)
    }

    @Test fun openFailureAndSpontaneousCancellationRemainDistinctAndRetryable() = runTest {
        val f = Fixture(this)
        try {
            f.factory.failOpen = true; f.start()
            assertEquals(OperationPhase.Failed, f.state.operation); assertNull(f.state.session)
            f.factory.failOpen = false
            f.coordinator.retryOperation(f.state.operationId!!); f.pump()
            val before = f.state.session
            f.factory.before = { if (it is EngineCommand.Submit) throw CancellationException("cancel") }
            f.submit("Афины")
            assertEquals(OperationPhase.Cancelled, f.state.operation)
            assertNull(f.state.problem); assertSame(before, f.state.session)
            f.factory.before = {}
            f.coordinator.retryOperation(f.state.operationId!!); f.pump()
            assertEquals(30L, f.state.session!!.humanScore)
        } finally { f.close() }
    }

    @Test fun cancellationSignalAfterCommitDoesNotDiscardAppliedInCurrentGeneration() = runTest {
        val f = Fixture(this)
        try {
            f.start()
            f.factory.after = { command, cancellation -> if (command is EngineCommand.Submit) cancellation.cancel() }
            f.submit("Афины")
            assertEquals(OperationPhase.Idle, f.state.operation)
            assertEquals(30L, f.state.session!!.humanScore)
            assertEquals(3, f.state.session!!.history.moves.size)
        } finally { f.close() }
    }

    @Test fun closeDuringWorkerCallDoesNotPublishItsCommitAndCleanupIsQueuedAfterCall() = runTest {
        val f = Fixture(this)
        f.start()
        val before = f.state.session
        f.factory.before = { if (it is EngineCommand.Submit) f.coordinator.close() }
        f.coordinator.changeDraft("Афины"); f.control()
        f.coordinator.submit(f.state.inputContext!!); f.control(); f.pump()
        assertSame(before, f.state.session)
        assertEquals(1, f.factory.closes); assertEquals(1, f.worker.closes)
        f.close()
    }
}
