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
            repeat(2) { repo.complete("battle", 0, award, null, emptyMap(), Milestones(), part) }
            val totals = repo.progress.first()
            assertEquals(123L, totals.totalXp)
            assertEquals(ModeStatistics(starts = 1, wins = 1, points = 600, activeNanos = 100, cities = 4,
                damage = 500, attacks = 3, matches = 2, endingShields = 1, lengthShields = 1,
                shieldRemovalNanos = 50, timedShieldCount = 2), totals.statisticsFor(Difficulty.Hard))
            assertEquals(ModeStatistics(), totals.statisticsFor(Difficulty.Easy))
            repo.reset(true)
            repo.registerModeStart("battle", Difficulty.Hard, 0)
            repo.complete("battle", 0, award, null, emptyMap(), Milestones(), part)
            assertEquals(PlayerProgress(), repo.progress.first())
            val nextGeneration = repo.rewardBaseline().first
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
            val generation = repo.rewardBaseline().first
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
