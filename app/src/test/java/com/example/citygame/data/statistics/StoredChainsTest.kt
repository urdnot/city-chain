package com.example.citygame.data.statistics

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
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
            repo.append(English, "one", 0)
            repeat(501) { repo.append(Russian, it.toString(), it / 2) }
        }
        open { repo ->
            repo.append(Russian, "500", 250)
            assertEquals((1..500).map { it / 2 }, repo.history(Russian).first())
            assertEquals(listOf(0), repo.history(English).first())
        }
    }
}
