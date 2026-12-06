package com.example.citygame.data.statistics

import androidx.datastore.preferences.core.*
import com.example.citygame.data.settings.testSettingsStorage
import com.example.citygame.domain.model.GameLanguage.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StoredChainsTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun legacyQueueAndOverflowRollbackAreAtomic() = runBlocking {
        val job = SupervisorJob()
        try {
            val store = PreferenceDataStoreFactory.create(
                storage = testSettingsStorage(folder.root.resolve("legacy.preferences_pb")),
                scope = CoroutineScope(job + Dispatchers.IO))
            store.edit { it[stringPreferencesKey("lengths_ru")] = "[7]" }
            val repo = StoredChains(store, 500)
            assertTrue(repo.countries.first().isEmpty())
            val key = longPreferencesKey("country_US")
            store.edit { it[key] = Long.MAX_VALUE }
            suspend fun save() = repo.append(Russian, "next", 2, linkedMapOf("RU" to 1, "US" to 1))
            assertTrue(runCatching { save() }.exceptionOrNull() is ArithmeticException)
            assertEquals(listOf(7), repo.history(Russian).first())
            assertEquals(mapOf("US" to Long.MAX_VALUE), repo.countries.first())
            store.edit { it[key] = 10L }
            save()
            assertEquals(listOf(7, 2), repo.history(Russian).first())
            assertEquals(mapOf("RU" to 1L, "US" to 11L), repo.countries.first())
        } finally { job.cancelAndJoin() }
    }

    @Test fun queuesSurviveReopenAndEvictOnlyTheirOwnOldestEntry() = runBlocking {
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
            assertTrue(repo.history(Russian).first().isEmpty())
            assertTrue(repo.countries.first().isEmpty())
            repo.append(English, "zero", 0, emptyMap())
            repo.append(English, "one", 2, mapOf("RU" to 1, "XK" to 1))
            repeat(501) { repo.append(Russian, it.toString(), it / 2,
                if (it < 2) emptyMap() else mapOf("RU" to 1)) }
        }
        open { repo ->
            repo.append(Russian, "500", 250, mapOf("RU" to 1))
            assertEquals(mapOf("RU" to 500L, "XK" to 1L), repo.countries.first())
            assertEquals((1..500).map { it / 2 }, repo.history(Russian).first())
            assertEquals(listOf(0, 2), repo.history(English).first())
        }
    }
}
