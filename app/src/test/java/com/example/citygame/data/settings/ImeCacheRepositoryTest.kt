package com.example.citygame.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import com.example.citygame.domain.model.Difficulty
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException
import org.junit.Rule
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class ImeCacheRepositoryTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun decodeIsIndependentAndRealStoreReopensTwoValues() = runTest {
        assertEquals(ImeLayoutCache(), SettingsPreferences.decodeIme(emptyPreferences()))
        val malformed = mutablePreferencesOf(stringPreferencesKey("imeAvailableHeightPx") to "bad",
            SettingsPreferences.baseHeight to 900)
        assertEquals(ImeLayoutCache(null, 900), SettingsPreferences.decodeIme(malformed))
        assertEquals(ImeLayoutCache(), SettingsPreferences.decodeIme(mutablePreferencesOf(SettingsPreferences.imeHeight to -1)))
        val path = File(temp.newFolder(), "settings.preferences_pb")
        val job = SupervisorJob()
        val owner = SettingsStorage.create(path, CoroutineScope(job + StandardTestDispatcher(testScheduler)))
        owner.read(); owner.setDifficulty(Difficulty.Hard)
        owner.observeImeHeight(900, true); owner.observeImeHeight(600, false)
        advanceUntilIdle()
        assertFalse(owner.imeCache.value.pending)
        job.cancelAndJoin()
        val nextJob = SupervisorJob()
        try {
            val fresh = SettingsStorage.create(path, CoroutineScope(nextJob + StandardTestDispatcher(testScheduler)))
            assertEquals(Difficulty.Hard, fresh.read().difficulty)
            assertEquals(ImeLayoutCache(600, 900), fresh.imeCache.value.heights)
        } finally { nextJob.cancelAndJoin() }
    }

    private class FakeStore : DataStore<Preferences> {
        val values = MutableStateFlow<Preferences>(emptyPreferences())
        var reads = 0; var writes = 0
        var gate: CompletableDeferred<Unit>? = null
        var failure = false
        private val mutex = Mutex()
        override val data = flow { reads++; emitAll(values) }
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences = mutex.withLock {
            writes++; gate?.await()
            if (failure) { failure = false; throw IOException("injected") }
            transform(values.value).also { values.value = it }
        }
    }

    @Test fun optimisticWritesAreOrderedDeduplicatedAndDoNotEmitGameSettings() = runTest {
        val fake = FakeStore(); val job = SupervisorJob()
        val owner = SharedSettingsRepository(fake, CoroutineScope(job + StandardTestDispatcher(testScheduler)))
        try {
            val settings = mutableListOf<LastGameSettings>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { owner.settings.toList(settings) }
            runCurrent(); assertEquals(1, fake.reads)
            fake.gate = CompletableDeferred()
            owner.observeImeHeight(900, true); runCurrent()
            owner.observeImeHeight(600, false); owner.observeImeHeight(1000, true)
            repeat(10) { owner.observeImeHeight(1000, true) }
            assertEquals(ImeLayoutCache(1000, 1000), owner.imeCache.value.heights)
            assertEquals(1, settings.size)
            val difficulty = launch { owner.setDifficulty(Difficulty.Expert) }
            runCurrent()
            fake.gate!!.complete(Unit); advanceUntilIdle()
            difficulty.join(); runCurrent()
            assertEquals(ImeLayoutCache(1000, 1000), SettingsPreferences.decodeIme(fake.values.value))
            assertEquals(Difficulty.Expert, owner.read().difficulty)
            assertEquals(4, fake.writes); assertEquals(1, fake.reads)
            // A late old disk emission cannot roll back locally owned heights or selection.
            fake.values.value = emptyPreferences(); runCurrent()
            assertEquals(ImeLayoutCache(1000, 1000), owner.imeCache.value.heights)
            assertEquals(Difficulty.Expert, owner.read().difficulty)
        } finally { job.cancelAndJoin() }
    }

    @Test fun failureAndCancellationKeepMemoryWithoutRetryLoop() = runTest {
        val fake = FakeStore(); val job = SupervisorJob()
        val owner = SharedSettingsRepository(fake, CoroutineScope(job + StandardTestDispatcher(testScheduler)))
        owner.read(); fake.failure = true
        owner.observeImeHeight(900, true); runCurrent()
        assertNotNull(owner.imeCache.value.error)
        assertEquals(ImeLayoutCache(900, 900), owner.imeCache.value.heights)
        repeat(10) { owner.observeImeHeight(900, true) }; runCurrent(); assertEquals(1, fake.writes)
        owner.observeImeHeight(600, false); runCurrent()
        assertNull(owner.imeCache.value.error)
        assertEquals(ImeLayoutCache(600, 900), SettingsPreferences.decodeIme(fake.values.value))
        fake.gate = CompletableDeferred()
        owner.observeImeHeight(1000, true); runCurrent(); job.cancelAndJoin()
        assertEquals(ImeLayoutCache(1000, 1000), owner.imeCache.value.heights)
        assertEquals(ImeLayoutCache(600, 900), SettingsPreferences.decodeIme(fake.values.value))
    }
}
