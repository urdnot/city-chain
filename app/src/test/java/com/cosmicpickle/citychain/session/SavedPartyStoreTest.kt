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
        bytes[3] = 3
        assertThrows(IllegalArgumentException::class.java) { PartyCodec.decode(bytes) }
    }

    @Test fun codecRestoresActionStateAndReadsVersionOne() {
        val party = SavedParty(snapshot.copy(actions = GameActions(
            stock = ActionStock(2, 1, 1, 0), earned = 5000, answers = 6,
            history = listOf(PlayedAction(GameAction.ChangeLetter, 3, 'м', 'в'),
                PlayedAction(GameAction.Joker, 3, 'в')),
            letters = listOf('а', 'б', 'к'), jokerActive = true,
            textHint = TextCityHint("17", "Вена", "Вина"),
        )), "Вина", correctedId = "17")
        assertEquals(party, PartyCodec.decode(PartyCodec.encode(party)))
        val oldParty = SavedParty(snapshot, "Минск")
        val encoded = PartyCodec.encode(oldParty)
        // Version 1 ended before the new stock, progress, counts and two state flags.
        val oldBytes = encoded.copyOf(encoded.size - (7 * Int.SIZE_BYTES + Long.SIZE_BYTES + 2))
        oldBytes[3] = 1
        assertEquals(oldParty, PartyCodec.decode(oldBytes))
    }
}
