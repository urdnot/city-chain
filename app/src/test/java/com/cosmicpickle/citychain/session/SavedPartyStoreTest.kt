package com.cosmicpickle.citychain.session

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.cosmicpickle.citychain.data.settings.testSettingsStorage
import com.cosmicpickle.citychain.domain.engine.SessionCheckpoint
import com.cosmicpickle.citychain.domain.model.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SavedPartyStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val snapshot = SessionCheckpoint.from(GameSession.newGame("first",
        SessionConfig(GameLanguage.Russian, Difficulty.Easy, "rules", "catalog")))

    @Test fun reopenReplaceAndRejectLateWriteAfterDelete() = runBlocking {
        val file = folder.root.resolve("session.preferences_pb")
        val saved = SavedParty(snapshot, "Москва", 1, 4, true, 780, 20, 100000L, 500L)
        suspend fun open(block: suspend (SavedPartyStore) -> Unit) {
            val job = SupervisorJob()
            try {
                block(SavedPartyStore(PreferenceDataStoreFactory.create(storage = testSettingsStorage(file),
                    scope = CoroutineScope(job + Dispatchers.IO))))
            } finally { job.cancelAndJoin() }
        }
        open { repo ->
            assertEquals(SavedPartyStore.Entry(0, null), repo.read())
            assertEquals(1L, repo.replace(0, saved))
        }
        open { repo ->
            assertEquals(SavedPartyStore.Entry(1, saved), repo.read())
            assertEquals(2L, repo.replace(1, null))
            assertTrue(runCatching { repo.replace(1, saved) }.isFailure)
            assertEquals(SavedPartyStore.Entry(2, null), repo.read())
        }
    }

    @Test fun incompatiblePayloadIsDistinctFromMissingGame() {
        val bytes = PartyCodec.encode(SavedParty(snapshot))
        bytes[3] = 2
        assertThrows(IllegalArgumentException::class.java) { PartyCodec.decode(bytes) }
    }
}
