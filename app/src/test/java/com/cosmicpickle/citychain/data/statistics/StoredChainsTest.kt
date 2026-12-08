package com.cosmicpickle.citychain.data.statistics

import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import com.cosmicpickle.citychain.data.settings.testSettingsStorage
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StoredChainsTest {
    @Test fun failedMarkerDoesNotTouchBoardsAndFailedFinalWriteCanResume() = runBlocking {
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
            var deletes = 0
            assertTrue(runCatching { repo.reset(true) { deletes++ } }.exceptionOrNull() is java.io.IOException)
            reopened.reset(false) { deletes++ }
            assertEquals(0, deletes)
            failWrite = false
            assertTrue(runCatching {
                repo.reset(true) { deletes++; failWrite = true }
            }.exceptionOrNull() is java.io.IOException)
            assertEquals(1, deletes)
            assertEquals(listOf(3), reopened.history().first())
            reopened.reset(false) { deletes++ }
            assertEquals(2, deletes)
            assertTrue(reopened.history().first().isEmpty())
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
            repeat(2) { attempt ->
                val result = runCatching { repo.reset(attempt == 0) { throw java.io.IOException() } }
                assertTrue(result.exceptionOrNull() is java.io.IOException)
                assertEquals(listOf(9), repo.history().first())
            }
        }
        open { repo, store ->
            repo.reset(false) {}
            assertEquals(setOf(keep), store.data.first().asMap().keys)
            assertEquals("keep", store.data.first()[keep])
            assertEquals(Milestones(), repo.milestones.first())
            assertTrue(repo.countries.first().isEmpty())
            assertTrue(repo.history().first().isEmpty())
            repo.append("old", 2, emptyMap())
        }
        open { repo, _ ->
            repo.reset(false) { error("Completed reset replayed") }
            assertEquals(listOf(2), repo.history().first())
        }
    }

    @get:Rule val folder = TemporaryFolder()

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
