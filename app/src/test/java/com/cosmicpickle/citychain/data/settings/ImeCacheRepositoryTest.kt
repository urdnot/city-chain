package com.cosmicpickle.citychain.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import com.cosmicpickle.citychain.domain.model.Difficulty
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
        assertNull(SettingsPreferences.decodeScale(emptyPreferences()))
        assertNull(SettingsPreferences.decodeWindow(mutablePreferencesOf(SettingsPreferences.baseHeight to 1000)))
        assertNull(SettingsPreferences.decodeScale(mutablePreferencesOf(SettingsPreferences.portraitScale to Float.NaN)))
        val malformed = mutablePreferencesOf(stringPreferencesKey(SettingsPreferences.imeHeight.name) to "bad",
            SettingsPreferences.baseHeight to 900)
        assertEquals(ImeLayoutCache(null, 900), SettingsPreferences.decodeIme(malformed))
        assertEquals(ImeLayoutCache(), SettingsPreferences.decodeIme(mutablePreferencesOf(SettingsPreferences.imeHeight to -1)))
        val path = File(temp.newFolder(), "settings.preferences_pb")
        val job = SupervisorJob()
        val owner = testSettingsRepository(path, CoroutineScope(job + StandardTestDispatcher(testScheduler)))
        owner.read(); owner.setDifficulty(Difficulty.Hard)
        owner.observePortraitLayout(900, 900, 1.25f)
        val window = PortraitWindow(1100, 1800, 240)
        owner.observePortraitLayout(1100, 1000, 1.25f, window)
        owner.observePortraitLayout(null, null, 1.5f, window.copy(widthPx = 800))
        advanceUntilIdle()
        assertFalse(owner.imeCache.value.pending)
        owner.imeCache.value.error?.let { throw AssertionError("IME cache write failed", it) }
        job.cancelAndJoin()
        val nextJob = SupervisorJob()
        try {
            val fresh = testSettingsRepository(path, CoroutineScope(nextJob + StandardTestDispatcher(testScheduler)))
            assertEquals(Difficulty.Hard, fresh.read().difficulty)
            assertEquals(ImeLayoutCache(1100, 1000), fresh.imeCache.value.heights)
            assertEquals(1.5f, fresh.imeCache.first { it.ready }.portraitScale)
            val restored = fresh.imeCache.value
            assertEquals(1000, restored.baseFor(window))
            assertNull(restored.baseFor(null))
            assertNull(restored.baseFor(window.copy(widthPx = 800)))
            assertNull(restored.baseFor(window.copy(densityDpi = 320)))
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

    @Test fun previousLayoutVersionCannotRestoreShrunkenBase() = runTest {
        val store = FakeStore()
        val record = stringPreferencesKey("record")
        store.values.value = mutablePreferencesOf(intPreferencesKey("baseAvailableHeightPx") to 586,
            floatPreferencesKey("portraitGameScale") to 1f, intPreferencesKey("portraitClosedWidthPx") to 1116,
            intPreferencesKey("portraitClosedHeightPx") to 1794, intPreferencesKey("portraitDensityDpi") to 240,
            SettingsPreferences.difficulty to "hard", record to "saved")
        val owner = SharedSettingsRepository(store, backgroundScope)
        assertEquals(Difficulty.Hard, owner.read().difficulty)
        assertEquals(ImeLayoutCache(), owner.imeCache.value.heights)
        assertNull(owner.imeCache.value.portraitScale)
        assertNull(owner.imeCache.value.baseWindow)
        owner.observePortraitLayout(1314, 1000, 2f, PortraitWindow(1116, 1794, 240))
        runCurrent()
        assertEquals("saved", store.values.value[record])
        assertEquals(1000, SettingsPreferences.decodeIme(store.values.value).baseAvailableHeightPx)
    }

    @Test fun optimisticWritesAreOrderedDeduplicatedAndDoNotEmitGameSettings() = runTest {
        val fake = FakeStore(); val job = SupervisorJob()
        val owner = SharedSettingsRepository(fake, CoroutineScope(job + StandardTestDispatcher(testScheduler)))
        try {
            val settings = mutableListOf<LastGameSettings>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { owner.settings.toList(settings) }
            runCurrent(); assertEquals(1, fake.reads)
            fake.gate = CompletableDeferred()
            owner.observeImeHeight(900, 900); runCurrent()
            owner.observeImeHeight(600, null); owner.observeImeHeight(1000, 1000)
            repeat(10) { owner.observeImeHeight(1000, 1000) }
            assertEquals(ImeLayoutCache(1000, 1000), owner.imeCache.value.heights)
            assertEquals(1, settings.size)
            val difficulty = launch { owner.setDifficulty(Difficulty.Hard) }
            runCurrent()
            fake.gate!!.complete(Unit); advanceUntilIdle()
            difficulty.join(); runCurrent()
            assertEquals(ImeLayoutCache(1000, 1000), SettingsPreferences.decodeIme(fake.values.value))
            assertEquals(Difficulty.Hard, owner.read().difficulty)
            assertEquals(4, fake.writes); assertEquals(1, fake.reads)
            // A late old disk emission cannot roll back locally owned heights or selection.
            fake.values.value = emptyPreferences(); runCurrent()
            assertEquals(ImeLayoutCache(1000, 1000), owner.imeCache.value.heights)
            assertEquals(Difficulty.Hard, owner.read().difficulty)
        } finally { job.cancelAndJoin() }
    }

    @Test fun failureAndCancellationKeepMemoryWithoutRetryLoop() = runTest {
        val fake = FakeStore(); val job = SupervisorJob()
        val owner = SharedSettingsRepository(fake, CoroutineScope(job + StandardTestDispatcher(testScheduler)))
        owner.read(); fake.failure = true
        owner.observeImeHeight(900, 900); runCurrent()
        assertNotNull(owner.imeCache.value.error)
        assertEquals(ImeLayoutCache(900, 900), owner.imeCache.value.heights)
        repeat(10) { owner.observeImeHeight(900, 900) }; runCurrent(); assertEquals(1, fake.writes)
        owner.observeImeHeight(600, null); runCurrent()
        assertNull(owner.imeCache.value.error)
        assertEquals(ImeLayoutCache(600, 900), SettingsPreferences.decodeIme(fake.values.value))
        fake.gate = CompletableDeferred()
        owner.observeImeHeight(1000, 1000); runCurrent(); job.cancelAndJoin()
        assertEquals(ImeLayoutCache(1000, 1000), owner.imeCache.value.heights)
        assertEquals(ImeLayoutCache(600, 900), SettingsPreferences.decodeIme(fake.values.value))
    }

    @Test fun failedWritesKeepCurrentMemoryButFreshOwnerLoadsDurableSettingsAndHeights() = runTest {
        val fake = FakeStore()
        val job = SupervisorJob()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val owner = SharedSettingsRepository(fake, CoroutineScope(job + dispatcher))
        try {
            owner.read(); owner.setDifficulty(Difficulty.Medium)
            owner.observeImeHeight(900, 900); runCurrent()
            val durable = fake.values.value
            fake.failure = true
            try { owner.setDifficulty(Difficulty.Hard); fail("Write must fail") }
            catch (_: IOException) { }
            fake.failure = true
            owner.observeImeHeight(1000, 1000); runCurrent()
            assertEquals(ImeLayoutCache(1000, 1000), owner.imeCache.value.heights)
            assertNotNull(owner.imeCache.value.error); assertFalse(owner.imeCache.value.pending)
            assertEquals(durable, fake.values.value)
            val writes = fake.writes
            repeat(10) { owner.observeImeHeight(1000, 1000) }; runCurrent()
            assertEquals(writes, fake.writes)
            // New consumers in this process receive the same live state, not the old disk pair.
            val nextScreen: ImeLayoutCachePort = owner
            assertEquals(ImeLayoutCache(1000, 1000), nextScreen.imeCache.first().heights)
            assertEquals(1, fake.reads)
            job.cancelAndJoin()
            val nextJob = SupervisorJob()
            try {
                val fresh = SharedSettingsRepository(fake, CoroutineScope(nextJob + dispatcher))
                assertEquals(Difficulty.Medium, fresh.read().difficulty)
                assertEquals(ImeLayoutCache(900, 900), fresh.imeCache.value.heights)
                assertNull(fresh.imeCache.value.error)
                fresh.observeImeHeight(600, null); runCurrent()
                assertEquals(ImeLayoutCache(600, 900), SettingsPreferences.decodeIme(fake.values.value))
                assertEquals(Difficulty.Medium, fresh.read().difficulty)
            } finally { nextJob.cancelAndJoin() }
        } finally { job.cancelAndJoin() }
    }
}
