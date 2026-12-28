package com.cosmicpickle.citychain.data.statistics

import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import com.cosmicpickle.citychain.data.settings.testSettingsStorage
import com.cosmicpickle.citychain.domain.model.Difficulty
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StoredChainsTest {
    private val lastAchievements = stringPreferencesKey("session_achievements_v1")
    private val earnedOrder = stringPreferencesKey("progress_v1_earned_order")

    @Test fun upgradeKeepsLastKnownAwardsEvenIfNextSessionPrecedesFirstVisit() = runBlocking {
        val file = folder.root.resolve("order-upgrade.preferences_pb")
        val levels = sessionXpTestRules.levels
        val migration = RestoreEarnedOrder(levels)
        val old = PlayerProgress(totalXp = levels.thresholds[9], achievements = mapOf(
            "first_step" to AchievementProgress(1, true),
            "wins_10" to AchievementProgress(10, true),
            "wins_100" to AchievementProgress(10),
            "cities_1000" to AchievementProgress(1000, true),
        ), modeStatistics = mapOf(Difficulty.Easy to ModeStatistics(starts = 12, wins = 10)))
        val expected = old.copy(earnedOrder = listOf("wins_10", "cities_1000"))
        val reward = SessionReward(0, SessionOutcome.Completed, 0, emptyList(), null, 0)
        suspend fun open(block: suspend (StoredChains, DataStore<Preferences>) -> Unit) {
            val job = SupervisorJob()
            try {
                val store = PreferenceDataStoreFactory.create(storage = testSettingsStorage(file),
                    migrations = listOf(RemoveTestAchievements, migration), scope = CoroutineScope(job + Dispatchers.IO))
                block(StoredChains(store, 500, sessionXpTestRules), store)
            } finally { job.cancelAndJoin() }
        }
        open { repo, store ->
            repo.writeProgress(old)
            repo.complete("old:1", 0, reward, 5, mapOf("PL" to 1), Milestones(chain = 5))
            store.edit {
                it.remove(earnedOrder)
                it[lastAchievements] = "old:1:cities_1000,unknown,wins_100,wins_10,all_modes,wins_10"
            }
        }
        open { repo, store ->
            assertTrue(repo.complete("next", 0, reward, null, emptyMap(), Milestones()).newAchievementIds.isEmpty())
            assertFalse(lastAchievements in store.data.first())
            val actual = repo.progress.first()
            assertEquals(expected, actual)
            assertEquals(listOf(2, 4, 1, 6), actual.cards(10).filter { it.state == AchievementState.Earned }
                .map { it.definition.number })
            assertEquals(listOf(5), repo.history().first())
            assertEquals(mapOf("PL" to 1L), repo.countries.first())
            assertEquals(5, repo.milestones.first().chain)
        }
        open { repo, store ->
            assertEquals(expected, repo.progress.first())
            val reordered = expected.copy(earnedOrder = listOf("level_10", "wins_10", "cities_1000"))
            repo.writeProgress(reordered)
            assertEquals(reordered, repo.progress.first())
            store.edit { it[lastAchievements] = "next:first_step" }
            assertFalse(migration.shouldMigrate(store.data.first()))
        }
    }

    @Test fun upgradeIgnoresMissingOrUnrelatedAwardsAndRecognizesLevelAwards() = runBlocking {
        val levels = sessionXpTestRules.levels
        val migration = RestoreEarnedOrder(levels)
        val prefs = mutablePreferencesOf(
            longPreferencesKey("progress_v1_xp") to levels.thresholds[9],
            stringPreferencesKey("processed_session_v2") to "last",
            lastAchievements to "last:level_10",
        )
        assertFalse(migration.shouldMigrate(prefs))
        prefs[stringPreferencesKey("session_reward_v1")] = "0,0,Completed,0,-1,0"
        prefs.remove(lastAchievements)
        assertFalse(migration.shouldMigrate(prefs))
        for (invalid in listOf("other:level_10", "last:", "last:unknown,level_50")) {
            prefs[lastAchievements] = invalid
            assertEquals("", migration.migrate(prefs)[earnedOrder])
        }
        prefs[lastAchievements] = "last:level_10,level_10"
        assertTrue(migration.shouldMigrate(prefs))
        val restored = migration.migrate(prefs)
        assertEquals("level_10", restored[earnedOrder])
        assertFalse(migration.shouldMigrate(restored))
    }

    @Test fun achievementsBelongToOneRewardAcrossReopenAndOlderFormats() = runBlocking {
        val file = folder.root.resolve("session-awards.preferences_pb")
        val levels = sessionXpTestRules.levels
        val xp = levels.thresholds[49] - levels.thresholds[8]
        val bonus = XpBonusAward(XpBonus.Country, 1, 75)
        val reward = SessionReward(400, SessionOutcome.Completed, xp - 75, listOf(bonus), null, xp)
        val session = "game:1"
        suspend fun open(block: suspend (StoredChains, DataStore<Preferences>) -> Unit) {
            val job = SupervisorJob()
            try {
                val store = PreferenceDataStoreFactory.create(storage = testSettingsStorage(file),
                    scope = CoroutineScope(job + Dispatchers.IO))
                block(StoredChains(store, 500, sessionXpTestRules), store)
            } finally { job.cancelAndJoin() }
        }
        val expected = SessionResults(session, 400, SessionOutcome.Completed, reward,
            levels.thresholds[8], levels.thresholds[49], listOf("level_10", "level_50"))
        val bonuses = listOf(StartingReward.TextHint, StartingReward.Joker)
        open { repo, _ ->
            repo.writeProgress(PlayerProgress(totalXp = expected.previousXp))
            assertTrue(repo.rewardBaseline().startingRewards.isEmpty())
            assertEquals(expected, repo.complete(session, 0, reward, 3, emptyMap(), Milestones()))
            assertEquals(bonuses, repo.rewardBaseline().startingRewards)
            assertEquals(expected.newAchievementIds, repo.progress.first().earnedOrder)
        }
        open { repo, store ->
            assertEquals(expected, repo.completedReward(session))
            assertNull(repo.completedReward("other"))
            assertEquals(expected, repo.complete(session, 0, reward.copy(totalXp = 0), 5, emptyMap(), Milestones()))
            assertEquals(bonuses, repo.rewardBaseline().startingRewards)
            assertEquals(listOf(3), repo.history().first())
            assertEquals(expected.currentXp, repo.progress.first().totalXp)
            assertEquals(expected.newAchievementIds, repo.progress.first().earnedOrder)
            store.edit { it[lastAchievements] = "$session:level_50,unknown,level_10,level_50" }
            assertEquals(expected, repo.completedReward(session))
            val noAwards = expected.copy(newAchievementIds = emptyList())
            store.edit { it[lastAchievements] = "other:first_step" }
            assertEquals(noAwards, repo.completedReward(session))
            store.edit { it.remove(lastAchievements) }
            assertEquals(noAwards, repo.completedReward(session))
            val remaining = levels.thresholds.last() - expected.currentXp
            val last = repo.complete("last", 0, reward.copy(totalXp = remaining), null, emptyMap(), Milestones())
            assertEquals(listOf("level_100"), last.newAchievementIds)
            assertEquals(last, repo.completedReward("last"))
            repo.append("next", 2, emptyMap())
            assertNull(repo.completedReward("last"))
            assertFalse(lastAchievements in store.data.first())
        }
        open { repo, _ ->
            val saved = repo.progress.first()
            val newestFirst = listOf("level_100", "level_10", "level_50")
            assertEquals(newestFirst, saved.earnedOrder)
            assertEquals(newestFirst, saved.cards(100).take(3).map { it.definition.id })
            assertEquals(bonuses, repo.rewardBaseline().startingRewards)
            repo.reset(true)
            val clean = repo.rewardBaseline()
            assertTrue(clean.startingRewards.isEmpty())
            repo.complete("again", clean.generation, reward.copy(totalXp = levels.thresholds[49]), null, emptyMap(), Milestones())
            assertEquals(bonuses, repo.rewardBaseline().startingRewards)
        }
    }

    @Test fun aDefeatCanEarnAnAchievementWithZeroXpAndNextGameReplacesTheList() = runBlocking {
        val job = SupervisorJob()
        try {
            val store = PreferenceDataStoreFactory.create(storage = testSettingsStorage(folder.root.resolve("zero.preferences_pb")),
                scope = CoroutineScope(job + Dispatchers.IO))
            val repo = StoredChains(store, 500, sessionXpTestRules)
            val mode = ModeSessionResult(Difficulty.Medium, 0, 100, 1, false, 0, 0, 0, 0, 0, 0, 0, 0)
            val data = AchievementResult(PartyAchievements(), AchievementCities().apply {
                add("123", XpAnswer("PL", false, 100000L, 'a', 'b', 5, true, null, false), emptyMap())
            }, 0)
            val reward = SessionReward(0, SessionOutcome.Defeat, 0, emptyList(), null, 0)
            suspend fun finish(id: String): SessionResults {
                repo.registerModeStart(id, mode.mode, 0)
                return repo.complete(id, 0, reward, 2, emptyMap(), Milestones(), mode, data)
            }
            val first = finish("one")
            assertEquals(listOf("first_step"), first.newAchievementIds)
            assertEquals(first, repo.completedReward("one"))
            assertEquals(first, finish("one"))
            assertEquals(listOf("first_step"), repo.progress.first().earnedOrder)
            assertTrue(finish("two").newAchievementIds.isEmpty())
            assertEquals(listOf("first_step"), repo.progress.first().earnedOrder)
            assertFalse(lastAchievements in store.data.first())
            assertNull(repo.completedReward("one"))
            assertEquals(0L, repo.progress.first().totalXp)
            assertEquals(2L, repo.progress.first().statisticsFor(mode.mode).cities)
        } finally { job.cancelAndJoin() }
    }

    @Test fun firstSurvivalVictoryRevealsOnlyTwoAwardsAndNineCumulativeGoals() = runBlocking {
        val job = SupervisorJob()
        try {
            val store = PreferenceDataStoreFactory.create(
                storage = testSettingsStorage(folder.root.resolve("survival.preferences_pb")),
                scope = CoroutineScope(job + Dispatchers.IO))
            val repo = StoredChains(store, 500, sessionXpTestRules)
            val levels = sessionXpTestRules.levels
            val xp = levels.thresholds[2]
            val reward = SessionReward(10_000, SessionOutcome.Victory, xp, emptyList(), null, xp)
            val mode = ModeSessionResult(Difficulty.Medium, 0, 170_000_000_000, 30, true, 0, 0, 0, 0, 0, 0, 0, 0)
            val cities = AchievementCities()
            var party = PartyAchievements(peak = reward.score)
            repeat(30) { i ->
                val answer = XpAnswer(if (i % 2 == 0) "PL" else "DE", i == 0, 100_000, 'a',
                    if (i % 2 == 0) 'b' else 'c', 6, true, if (i < 5) 4_000_000_000 else 6_000_000_000, false)
                party = party.accept(answer)
                cities.add("city-$i", answer, emptyMap())
            }
            repo.registerModeStart("survival", mode.mode, 0)
            val data = AchievementResult(party, cities, 3)
            val result = repo.complete("survival", 0, reward, 60, emptyMap(), Milestones(), mode, data)
            assertEquals(result, repo.complete("survival", 0, reward, 60, emptyMap(), Milestones(), mode, data))
            assertEquals(listOf("first_step", "survival_survivor"), result.newAchievementIds)
            assertEquals(reward, result.reward)
            assertEquals(result, repo.completedReward("survival"))
            val progress = repo.progress.first()
            assertEquals(xp, progress.totalXp)
            assertEquals(10_000L, progress.statisticsFor(mode.mode).points)
            val cards = progress.cards(levels.at(progress.totalXp).level)
            assertEquals(1L, progress.achievements.getValue("survival_flawless").amount)
            assertEquals(2, cards.count { it.state == AchievementState.Earned })
            assertEquals(listOf(2, 4, 5, 6, 10, 14, 18, 35, 36), cards.filter { it.state == AchievementState.Started }
                .map { it.definition.number }.sorted())
            assertEquals(46, cards.count { it.state == AchievementState.Hidden })
            assertEquals(1f / 15, cards.single { it.definition.number == 36 }.fraction)
            assertEquals(.3f, cards.single { it.definition.number == 6 }.fraction)
            assertEquals(5L, progress.achievements.getValue("survival_faster_than_lightning").amount)
        } finally { job.cancelAndJoin() }
    }

    @Test fun achievementsCommitOnceAndCannotReturnAfterReset() = runBlocking {
        val job = SupervisorJob()
        val file = folder.root.resolve("achievements.preferences_pb")
        try {
            val store = PreferenceDataStoreFactory.create(storage = testSettingsStorage(file),
                scope = CoroutineScope(job + Dispatchers.IO))
            val repo = StoredChains(store, 500, sessionXpTestRules)
            val mode = ModeSessionResult(Difficulty.Easy, 0, 100, 1, true, 0, 0, 0, 0, 0, 0, 0, 0)
            val reward = SessionReward(600, SessionOutcome.Victory, 100, emptyList(), null, 100)
            val data = AchievementResult(PartyAchievements(), AchievementCities().apply {
                add("123", XpAnswer("PL", true, 100000L, 'a', 'b', 5, true, null, false), emptyMap())
            }, null)
            repo.writeProgress(PlayerProgress(1000, achievements = mapOf("test_01" to AchievementProgress(1, true)),
                modeStatistics = mapOf(Difficulty.Easy to ModeStatistics(starts = 9, wins = 9))))
            store.updateData { p ->
                assertTrue(RemoveTestAchievements.shouldMigrate(p))
                RemoveTestAchievements.migrate(p)
            }
            assertEquals(1000L, repo.progress.first().totalXp)
            assertTrue(repo.progress.first().achievements.isEmpty())
            repo.registerModeStart("legacy", mode.mode, 0)
            repo.complete("legacy", 0, reward, 2, emptyMap(), Milestones(), mode)
            assertTrue(repo.progress.first().achievements.isEmpty())
            repo.registerModeStart("new", mode.mode, 0)
            val failing = object : DataStore<Preferences> by store {
                override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                    transform(store.data.first())
                    throw java.io.IOException("Interrupted before commit")
                }
            }
            assertTrue(runCatching {
                StoredChains(failing, 500).complete("new", 0, reward, 2, emptyMap(), Milestones(), mode, data)
            }.isFailure)
            assertTrue(repo.progress.first().achievements.isEmpty())
            assertNull(repo.completedReward("new"))
            assertFalse(lastAchievements in store.data.first())
            assertTrue(repo.progress.first().earnedOrder.isEmpty())
            val result = repo.complete("new", 0, reward, 2, emptyMap(), Milestones(), mode, data)
            assertTrue("first_step" in result.newAchievementIds)
            assertEquals(result, repo.complete("new", 0, reward, 2, emptyMap(), Milestones(), mode, data))
            assertEquals(result, repo.completedReward("new"))
            val saved = repo.progress.first()
            assertEquals(result.newAchievementIds, saved.earnedOrder)
            assertEquals(1200L, saved.totalXp)
            assertEquals(11L, saved.statisticsFor(Difficulty.Easy).wins)
            assertEquals(1L, saved.achievements.getValue("wins_10").amount)
            assertEquals(1L, saved.achievements.getValue("diplomat").amount)
            assertEquals(1L, saved.achievements.getValue("easy_on_my_own").amount)
            repo.registerModeStart("paused", mode.mode, 0)
            repo.reset(true)
            assertNull(repo.completedReward("new"))
            assertFalse(lastAchievements in store.data.first())
            assertFalse(earnedOrder in store.data.first())
            val stale = repo.complete("new", 0, reward, 2, emptyMap(), Milestones(), mode, data)
            assertTrue(stale.newAchievementIds.isEmpty())
            assertNull(stale.reward)
            repo.complete("paused", 1, reward, 2, emptyMap(), Milestones(), mode, data)
            assertTrue(repo.progress.first().achievements.isEmpty())
            assertTrue(repo.progress.first().earnedOrder.isEmpty())
            assertFalse(store.data.first().asMap().keys.any(AchievementLedger::owns))
            repo.registerModeStart("fresh", mode.mode, 1)
            val fresh = repo.complete("fresh", 1, reward, 2, emptyMap(), Milestones(), mode.copy(generation = 1), data)
            assertEquals(result.newAchievementIds, fresh.newAchievementIds)
            assertEquals(fresh.newAchievementIds, repo.progress.first().earnedOrder)
            assertEquals(1L, repo.progress.first().achievements.getValue("diplomat").amount)
        } finally { job.cancelAndJoin() }
    }

    @Test fun geographicSetsSurviveReopenAndLocalizedDuplicates() = runBlocking {
        val file = folder.root.resolve("geography.preferences_pb")
        suspend fun play(id: String, cities: AchievementCities): PlayerProgress {
            val job = SupervisorJob()
            try {
                val store = PreferenceDataStoreFactory.create(storage = testSettingsStorage(file),
                    scope = CoroutineScope(job + Dispatchers.IO))
                val repo = StoredChains(store, 500, sessionXpTestRules)
                val mode = ModeSessionResult(Difficulty.Easy, 0, 100, cities.count, true, 0, 0, 0, 0, 0, 0, 0, 0)
                repo.registerModeStart(id, mode.mode, 0)
                repo.complete(id, 0, SessionReward(0, SessionOutcome.Completed, 0, emptyList(), null, 0),
                    null, emptyMap(), Milestones(), mode, AchievementResult(PartyAchievements(), cities, null))
                assertEquals(id != "en", StartingReward.Skip in repo.rewardBaseline().startingRewards)
                return repo.progress.first()
            } finally { job.cancelAndJoin() }
        }
        val warsaw = XpAnswer("PL", true, 1_800_000L, 'w', 'w', 6, true, null, false)
        val first = play("en", AchievementCities().apply {
            add("756135", warsaw, emptyMap())
            repeat(99) { add("local$it", warsaw.copy(capital = false), emptyMap()) }
            repeat(48) { add("capital$it", warsaw.copy(country = "c$it"), emptyMap()) }
        })
        assertTrue(first.achievements.getValue("pathfinder").earned)
        assertEquals(49L, first.achievements.getValue("no_borders").amount)
        val second = play("ru", AchievementCities().apply {
            add("756135", warsaw.copy(firstLetter = 'в', lastLetter = 'а', nameLetters = 7), emptyMap())
            repeat(99) { add("local${it + 99}", warsaw.copy(capital = false), emptyMap()) }
            repeat(50) { add("capital${it + 48}", warsaw.copy(country = "c${it + 48}"), emptyMap()) }
        })
        assertEquals(199L, second.achievements.getValue("local_expert").amount)
        assertEquals(99L, second.achievements.getValue("diplomat").amount)
        assertTrue(second.achievements.getValue("no_borders").earned)
        val last = play("third", AchievementCities().apply {
            add("local199", warsaw.copy(capital = false), emptyMap())
            add("capital98", warsaw.copy(country = "c98"), emptyMap())
        })
        assertTrue(last.achievements.getValue("diplomat").earned)
        assertTrue(last.achievements.getValue("local_expert").earned)
    }

    @Test fun denseCountrySetsStayBounded() = runBlocking {
        val job = SupervisorJob()
        val file = folder.root.resolve("dense.preferences_pb")
        try {
            val store = PreferenceDataStoreFactory.create(storage = testSettingsStorage(file),
                scope = CoroutineScope(job + Dispatchers.IO))
            val repo = StoredChains(store, 500, sessionXpTestRules)
            val cities = AchievementCities()
            repeat(245) { i ->
                val code = "${'A' + i / 26}${'A' + i % 26}"
                repeat(48) { n -> cities.add((1000000 + i * 48 + n).toString(),
                    XpAnswer(code, false, 50000, 'a', 'z', 8, true, null, false), emptyMap()) }
            }
            val mode = ModeSessionResult(Difficulty.Easy, 0, 100, cities.count, true, 0, 0, 0, 0, 0, 0, 0, 0)
            repo.registerModeStart("dense", mode.mode, 0)
            val elapsed = kotlin.system.measureTimeMillis {
                repo.complete("dense", 0, SessionReward(0, SessionOutcome.Completed, 0, emptyList(), null, 0),
                    null, emptyMap(), Milestones(), mode, AchievementResult(PartyAchievements(), cities, null))
            }
            assertEquals(48L, repo.progress.first().achievements.getValue("local_expert").amount)
            println("11760 unique cities, ${file.length()} bytes, ${elapsed} ms")
            assertTrue(file.length() in 1L..500000L)
        } finally { job.cancelAndJoin() }
    }

    @Test fun modeTotalsFinalizeOnceByOriginalModeAndResetBlocksOldSessions() = runBlocking {
        val job = SupervisorJob()
        try {
            val store = PreferenceDataStoreFactory.create(
                storage = testSettingsStorage(folder.root.resolve("modes.preferences_pb")),
                scope = CoroutineScope(job + Dispatchers.IO))
            val repo = StoredChains(store, 500, sessionXpTestRules)
            repo.writeProgress(PlayerProgress(123, mapOf(Difficulty.Hard to 20L)))
            assertEquals(ModeStatistics(), repo.progress.first().statisticsFor(Difficulty.Hard))
            val award = SessionReward(600, SessionOutcome.Victory, 0, emptyList(), null, 0)
            val part = ModeSessionResult(Difficulty.Hard, 0, 100, 4, true, 500, 3, 2, 1, 1, 0, 50, 2)
            repo.registerModeStart("battle", Difficulty.Hard, 0)
            repo.registerModeStart("battle", Difficulty.Hard, 0)
            val achievements = AchievementResult(PartyAchievements(), AchievementCities(), 3)
            repeat(2) { repo.complete("battle", 0, award, null, emptyMap(), Milestones(), part, achievements) }
            val totals = repo.progress.first()
            assertEquals(123L, totals.totalXp)
            assertEquals(1L, totals.achievements.getValue("battle_shield_ending").amount)
            assertEquals(1L, totals.achievements.getValue("battle_shield_length").amount)
            assertEquals(2L, totals.achievements.getValue("battle_shields_20").amount)
            assertEquals(ModeStatistics(starts = 1, wins = 1, points = 600, activeNanos = 100, cities = 4,
                damage = 500, attacks = 3, matches = 2, endingShields = 1, lengthShields = 1,
                shieldRemovalNanos = 50, timedShieldCount = 2), totals.statisticsFor(Difficulty.Hard))
            assertEquals(ModeStatistics(), totals.statisticsFor(Difficulty.Easy))
            repo.reset(true)
            repo.registerModeStart("battle", Difficulty.Hard, 0)
            repo.complete("battle", 0, award, null, emptyMap(), Milestones(), part)
            assertEquals(PlayerProgress(), repo.progress.first())
            val nextGeneration = repo.rewardBaseline().generation
            repo.registerModeStart("fresh", Difficulty.Easy, nextGeneration)
            assertEquals(1L, repo.progress.first().statisticsFor(Difficulty.Easy).starts)
            store.edit {
                it[stringPreferencesKey("mode_statistics_v1_Hard")] = "2,1,600,100,4,0,500,3,2,1,1,0,50,-1,-1"
            }
            val legacy = repo.progress.first().statisticsFor(Difficulty.Hard)
            assertEquals(2L, legacy.starts)
            assertEquals(1L, legacy.endingShields)
            assertEquals(0L, legacy.timedShieldCount)
            assertNull(legacy.averageShieldRemovalNanos)
        } finally { job.cancelAndJoin() }
    }

    @Test fun shieldRemovalAverageWeightsEveryShieldAndSurvivalRequiresAnUnhurtWin() {
        val result = ModeSessionResult(Difficulty.Hard, 0, 100, 4, true, 500, 3, 2, 1, 1, 0, 50, 2)
        val win = SessionReward(600, SessionOutcome.Victory, 0, emptyList(), null, 0)
        val defeat = win.copy(outcome = SessionOutcome.Defeat)
        assertNull(ModeStatistics().averageShieldRemovalNanos)
        val battle = ModeStatistics().addFinalized(result, win)
            .addFinalized(result.copy(shieldRemovalNanos = 100, timedShieldCount = 1), defeat)
            .addFinalized(result.copy(shieldRemovalNanos = 0, timedShieldCount = 0), defeat)
        assertEquals(150L, battle.shieldRemovalNanos)
        assertEquals(3L, battle.timedShieldCount)
        assertEquals(50L, battle.averageShieldRemovalNanos)

        val survival = ModeSessionResult(Difficulty.Medium, 0, 100, 0, true, 0, 0, 0, 0, 0, 0, 0, 0)
        val timed = ModeStatistics().addFinalized(survival, win)
            .addFinalized(survival.copy(noLifeLost = false), win).addFinalized(survival, defeat)
        assertEquals(2L, timed.wins)
        assertEquals(1L, timed.noLifeLossWins)
    }

    @Test fun failedAtomicResetPreservesDataAndCanRetry() = runBlocking {
        val job = SupervisorJob()
        try {
            val store = PreferenceDataStoreFactory.create(
                storage = testSettingsStorage(folder.root.resolve("fail.preferences_pb")),
                scope = CoroutineScope(job + Dispatchers.IO))
            var failWrite = true
            val failing = object : DataStore<Preferences> by store {
                override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                    if (failWrite) throw java.io.IOException("Simulated write failure")
                    return store.updateData(transform)
                }
            }
            val repo = StoredChains(failing, 500)
            val reopened = StoredChains(store, 500)
            reopened.append("old", 3, emptyMap())
            val progress = PlayerProgress(1000, mapOf(Difficulty.Hard to 1L), mapOf("test_01" to AchievementProgress(2)))
            reopened.writeProgress(progress)
            assertTrue(runCatching { repo.reset(true) }.exceptionOrNull() is java.io.IOException)
            reopened.reset(false)
            assertEquals(listOf(3), reopened.history().first())
            assertEquals(progress, reopened.progress.first())
            failWrite = false
            repo.reset(true)
            assertTrue(reopened.history().first().isEmpty())
            assertEquals(PlayerProgress(), reopened.progress.first())
        } finally { job.cancelAndJoin() }
    }

    @Test fun interruptedResetResumesOnceAndPreservesUnrelatedKeys() = runBlocking {
        val file = folder.root.resolve("reset.preferences_pb")
        val keep = stringPreferencesKey("other")
        suspend fun open(block: suspend (StoredChains, DataStore<Preferences>) -> Unit) {
            val job = SupervisorJob()
            try {
                val store = PreferenceDataStoreFactory.create(storage = testSettingsStorage(file),
                    scope = CoroutineScope(job + Dispatchers.IO))
                block(StoredChains(store, 500), store)
            } finally { job.cancelAndJoin() }
        }
        open { repo, store ->
            store.edit { it[keep] = "keep"; it[stringPreferencesKey("lengths_ru")] = "[1]" }
            repo.append("old", 9, mapOf("US" to 2),
                Milestones(9, 100L, 1, LongestName("1","en","Rome",4), 12, 4.5))
            repo.writeProgress(PlayerProgress(3000, mapOf(Difficulty.Easy to 2L)))
            store.edit { it[booleanPreferencesKey("achievements_reset_pending")] = true }
            assertEquals(listOf(9), repo.history().first())
        }
        open { repo, store ->
            repo.reset(false)
            assertEquals(setOf(keep, longPreferencesKey("achievements_reset_generation")), store.data.first().asMap().keys)
            assertEquals("keep", store.data.first()[keep])
            assertEquals(Milestones(), repo.milestones.first())
            assertTrue(repo.countries.first().isEmpty())
            assertTrue(repo.history().first().isEmpty())
            assertEquals(PlayerProgress(), repo.progress.first())
            repo.append("old", 2, emptyMap())
        }
        open { repo, _ ->
            repo.reset(false)
            assertEquals(listOf(2), repo.history().first())
        }
    }

    @get:Rule val folder = TemporaryFolder()

    @Test fun rewardAndStatisticsCommitTogetherAndSurviveRetryAndReset() = runBlocking {
        val file = folder.root.resolve("reward.preferences_pb")
        val award = SessionReward(5_000, SessionOutcome.Victory, 1000, emptyList(), 100, 1100)
        val records = Milestones(chain = 11)
        suspend fun open(block: suspend (StoredChains, DataStore<Preferences>) -> Unit) {
            val job = SupervisorJob()
            try {
                val store = PreferenceDataStoreFactory.create(storage = testSettingsStorage(file),
                    scope = CoroutineScope(job + Dispatchers.IO))
                block(StoredChains(store, 500, sessionXpTestRules), store)
            } finally { job.cancelAndJoin() }
        }
        open { repo, store ->
            val failure = object : DataStore<Preferences> by store {
                override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                    throw java.io.IOException("Simulated atomic write failure")
            }
            val faulty = StoredChains(failure, 500, sessionXpTestRules)
            assertTrue(runCatching { faulty.complete("retry", 0, award, 11, mapOf("PL" to 4), records) }.isFailure)
            assertNull(repo.completedReward("retry"))
            assertEquals(0L, repo.progress.first().totalXp)
            val result = repo.complete("retry", 0, award, 11, mapOf("PL" to 4), records)
            assertEquals(SessionResults("retry", 5000, SessionOutcome.Victory, award, 0, 1100), result)
        }
        open { repo, _ ->
            val saved = repo.completedReward("retry")
            assertEquals(saved, repo.complete("retry", 0, award, 11, mapOf("PL" to 4), records))
            assertEquals(1100L, repo.progress.first().totalXp)
            assertEquals(listOf(11), repo.history().first())
            assertEquals(mapOf("PL" to 4L), repo.countries.first())
            repo.reset(true)
            assertNull(repo.completedReward("retry"))
            assertNull(repo.complete("retry", 0, award, 11, mapOf("PL" to 4), records).reward)
            assertEquals(0L, repo.progress.first().totalXp)
            val generation = repo.rewardBaseline().generation
            repo.complete("new", generation, award, null, emptyMap(), Milestones())
            assertEquals(1100L, repo.progress.first().totalXp)
            assertTrue(repo.history().first().isEmpty())
        }
    }

    @Test fun progressIsSharedAndIndependentOfExistingSessionWrites() = runBlocking {
        val file = folder.root.resolve("progress.preferences_pb")
        val snapshot = PlayerProgress(1234, mapOf(Difficulty.Easy to 5L, Difficulty.Hard to 2L),
            mapOf("test_01" to AchievementProgress(3), "test_02" to AchievementProgress(10, true)))
        suspend fun open(block: suspend (StoredChains) -> Unit) {
            val job = SupervisorJob()
            try {
                val store = PreferenceDataStoreFactory.create(storage = testSettingsStorage(file),
                    scope = CoroutineScope(job + Dispatchers.IO))
                block(StoredChains(store, 500))
            } finally { job.cancelAndJoin() }
        }
        open { repo ->
            repo.append("legacy", 7, mapOf("PL" to 2))
            assertEquals(PlayerProgress(), repo.progress.first())
            repo.writeProgress(snapshot)
        }
        open { repo ->
            assertEquals(snapshot, repo.progress.first())
            assertEquals(listOf(7), repo.history().first())
            assertEquals(mapOf("PL" to 2L), repo.countries.first())
            repo.append("next", 5, mapOf("GB" to 1))
            assertEquals(snapshot, repo.progress.first())
            repo.reset(true)
        }
        open { repo ->
            assertEquals(PlayerProgress(), repo.progress.first())
            assertTrue(repo.history().first().isEmpty())
        }
    }

    @Test fun migrationRetriesWithoutLosingOtherDataOrNewResults() = runBlocking {
        val file = folder.root.resolve("upgrade.preferences_pb")
        suspend fun open(vararg migrations: DataMigration<Preferences>, block: suspend (DataStore<Preferences>) -> Unit) {
            val job = SupervisorJob()
            try {
                block(PreferenceDataStoreFactory.create(
                    storage = testSettingsStorage(file),
                    migrations = migrations.toList(),
                    scope = CoroutineScope(job + Dispatchers.IO)
                ))
            } finally { job.cancelAndJoin() }
        }
        val keep = stringPreferencesKey("last_unrelated")
        open { store ->
            store.edit { prefs ->
                for (code in listOf("ru", "en", "uk", "es")) {
                    prefs[stringPreferencesKey("lengths_$code")] = if (code == "uk") "broken" else "[42]"
                    prefs[stringPreferencesKey("last_$code")] = "old"
                }
                prefs[longPreferencesKey("country_US")] = 9L
                prefs[keep] = "untouched"
            }
        }
        val interrupt = object : DataMigration<Preferences> {
            override suspend fun shouldMigrate(currentData: Preferences) = true
            override suspend fun migrate(currentData: Preferences): Preferences = throw java.io.IOException("interrupted")
            override suspend fun cleanUp() = Unit
        }
        open(RemoveLanguageQueues, interrupt) { store ->
            assertTrue(runCatching { store.data.first() }.exceptionOrNull() is java.io.IOException)
        }
        open { store ->
            assertEquals("[42]", store.data.first()[stringPreferencesKey("lengths_ru")])
            assertEquals("old", store.data.first()[stringPreferencesKey("last_uk")])
        }
        open(RemoveLanguageQueues) { store ->
            val repo = StoredChains(store, 500)
            assertEquals(Milestones(), repo.milestones.first())
            assertEquals(emptyList<Int>(), repo.history().first())
            assertEquals(mapOf("US" to 9L), repo.countries.first())
            assertEquals("untouched", store.data.first()[keep])
            assertFalse(RemoveLanguageQueues.shouldMigrate(store.data.first()))
            repo.append("old", 4, mapOf("US" to 1))
            store.edit { it[stringPreferencesKey("last_ru")] = "stale" }
        }
        open(RemoveLanguageQueues) { store ->
            val repo = StoredChains(store, 500)
            repo.append("old", 4, mapOf("US" to 1))
            assertEquals(listOf(4), repo.history().first())
            assertEquals(mapOf("US" to 10L), repo.countries.first())
        }
    }

    @Test fun overflowRollbackIsAtomic() = runBlocking {
        val job = SupervisorJob()
        try {
            val store = PreferenceDataStoreFactory.create(
                storage = testSettingsStorage(folder.root.resolve("legacy.preferences_pb")),
                scope = CoroutineScope(job + Dispatchers.IO))
            val repo = StoredChains(store, 500)
            repo.append("first", 7, emptyMap())
            assertTrue(repo.countries.first().isEmpty())
            val key = longPreferencesKey("country_US")
            store.edit { it[key] = Long.MAX_VALUE }
            suspend fun save() = repo.append("next", 2, linkedMapOf("RU" to 1, "US" to 1))
            assertTrue(runCatching { save() }.exceptionOrNull() is ArithmeticException)
            assertEquals(Milestones(chain = 7), repo.milestones.first())
            assertEquals(listOf(7), repo.history().first())
            assertEquals(mapOf("US" to Long.MAX_VALUE), repo.countries.first())
            store.edit { it[key] = 10L }
            save()
            assertEquals(listOf(7, 2), repo.history().first())
            assertEquals(mapOf("RU" to 1L, "US" to 11L), repo.countries.first())
        } finally { job.cancelAndJoin() }
    }

    @Test fun sharedQueueSurvivesReopenAndEvictsOldest() = runBlocking {
        val file = folder.root.resolve("chains.preferences_pb")
        suspend fun open(block: suspend (ChainStatistics) -> Unit) {
            val job = SupervisorJob()
            try {
                val store = PreferenceDataStoreFactory.create(storage = testSettingsStorage(file),
                    scope = CoroutineScope(job + Dispatchers.IO))
                block(StoredChains(store, 500))
            } finally { job.cancelAndJoin() }
        }
        open { repo ->
            assertTrue(repo.history().first().isEmpty())
            assertTrue(repo.countries.first().isEmpty())
            repo.append("first", 600, emptyMap(), Milestones(600, 800000000, 12, LongestName("1", "uk", "Київ", 4), 90, 55.55))
            repeat(501) { repo.append(it.toString(), 2 + it / 2,
                if (it == 0) mapOf("XK" to 1) else mapOf("RU" to 1)) }
        }
        open { repo ->
            repo.append("500", 252, mapOf("RU" to 1))
            assertEquals(mapOf("RU" to 500L, "XK" to 1L), repo.countries.first())
            assertEquals(Milestones(600, 800000000, 12, LongestName("1", "uk", "Київ", 4), 90, 55.55),
                repo.milestones.first())
            assertEquals((1..500).map { 2 + it / 2 }, repo.history().first())
        }
    }
}
