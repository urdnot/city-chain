package com.example.citygame.data.settings

import androidx.datastore.core.*
import androidx.datastore.preferences.core.*
import com.example.citygame.domain.model.Difficulty
import com.example.citygame.domain.model.GameLanguage
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsRepositoryTest {
    @Test fun ukrainianPersistsAcrossOwners() = runTest {
        val path=file()
        val first=Owner(path,testScheduler,languages=listOf(GameLanguage.Russian,GameLanguage.Ukrainian))
        try { first.repository.setLanguage(GameLanguage.Ukrainian) } finally { first.close() }
        val reopened=Owner(path,testScheduler,languages=listOf(GameLanguage.Russian,GameLanguage.Ukrainian))
        try { assertEquals(GameLanguage.Ukrainian,reopened.repository.read().language) } finally { reopened.close() }
    }
    @get:Rule val temp = TemporaryFolder()
    private fun file() = File(temp.newFolder(), "settings.preferences_pb")

    private class Owner(file: File, scheduler: TestCoroutineScheduler, storage: Storage<Preferences>? = null,
        languages: List<GameLanguage> = listOf(GameLanguage.English, GameLanguage.Russian, GameLanguage.Ukrainian)) {
        val job = SupervisorJob()
        val scope = CoroutineScope(job + StandardTestDispatcher(scheduler))
        val store = PreferenceDataStoreFactory.create(storage = storage ?: testSettingsStorage(file), scope = scope)
        val repository = PreferencesLastGameSettingsRepository(store, languages)
        suspend fun close() = job.cancelAndJoin()
    }

    @Test fun explicitlyPreparedLanguagePersistsAndUnavailableReadDoesNotRewrite() = runTest {
        val path = file()
        val first = Owner(path, testScheduler, languages = listOf(GameLanguage.Russian, GameLanguage.English))
        try { first.repository.setLanguage(GameLanguage.English); first.repository.setDifficulty(Difficulty.Hard) }
        finally { first.close() }
        val bytes = path.readBytes()
        val unavailable = Owner(path, testScheduler, languages = listOf(GameLanguage.Russian))
        try {
            assertEquals(LastGameSettings(Difficulty.Hard, GameLanguage.Russian), unavailable.repository.read())
            assertArrayEquals(bytes, path.readBytes())
        } finally { unavailable.close() }
        val reopened = Owner(path, testScheduler, languages = listOf(GameLanguage.Russian, GameLanguage.English))
        try { assertEquals(LastGameSettings(Difficulty.Hard, GameLanguage.English), reopened.repository.read()) }
        finally { reopened.close() }
    }

    @Test fun allModesPersistAcrossIndependentOwners() = runTest {
        val path = file()
        for (difficulty in Difficulty.entries) {
            val owner = Owner(path, testScheduler)
            try {
                owner.repository.setDifficulty(difficulty)
                owner.repository.setLanguage(GameLanguage.Russian)
            } finally { owner.close() }
            val reopened = Owner(path, testScheduler)
            try { assertEquals(LastGameSettings(difficulty, GameLanguage.Russian), reopened.repository.read()) }
            finally { reopened.close() }
        }
    }

    @Test fun orderedWritesAndConcurrentFieldsDoNotOverwriteEachOther() = runTest {
        val path = file()
        val owner = Owner(path, testScheduler)
        try {
            assertEquals(LastGameSettings(Difficulty.Easy, GameLanguage.English), owner.repository.read())
            for (difficulty in listOf(Difficulty.Medium, Difficulty.Hard, Difficulty.Expert)) {
                owner.repository.setDifficulty(difficulty)
            }
            assertEquals(Difficulty.Expert, owner.repository.read().difficulty)
            coroutineScope {
                launch { owner.repository.setDifficulty(Difficulty.Hard) }
                launch { owner.repository.setLanguage(GameLanguage.Russian) }
            }
            assertEquals(LastGameSettings(Difficulty.Hard, GameLanguage.Russian), owner.repository.read())
        } finally { owner.close() }
        val reopened = Owner(path, testScheduler)
        try { assertEquals(LastGameSettings(Difficulty.Hard, GameLanguage.Russian), reopened.repository.read()) }
        finally { reopened.close() }
    }

    @Test fun twoObserversReceiveCommittedUpdates() = runTest {
        val owner = Owner(file(), testScheduler)
        try {
            val a = mutableListOf<LastGameSettings>()
            val b = mutableListOf<LastGameSettings>()
            val first = launch { owner.repository.settings.take(2).toList(a) }
            val second = launch { owner.repository.settings.take(2).toList(b) }
            runCurrent()
            assertEquals(listOf(LastGameSettings()), a)
            assertEquals(a, b)
            owner.repository.setDifficulty(Difficulty.Expert)
            first.join(); second.join()
            assertEquals(listOf(LastGameSettings(), LastGameSettings(Difficulty.Expert)), a)
            assertEquals(a, b)
            assertEquals(a.last(), owner.repository.read())
        } finally { owner.close() }
    }

    @Test fun unknownFieldsAreReadWithoutRewritingAndSettersTouchOnlyTheirKey() = runTest {
        val path = file()
        val writer = Owner(path, testScheduler)
        try { writer.store.edit {
            it[SettingsPreferences.difficulty] = "expert"
            it[SettingsPreferences.language] = "en"
            it[stringPreferencesKey("future")] = "keep"
        } } finally { writer.close() }
        val before = path.readBytes()
        val reader = Owner(path, testScheduler)
        try {
            assertEquals(LastGameSettings(Difficulty.Expert), reader.repository.read())
            assertArrayEquals(before, path.readBytes())
            reader.repository.setDifficulty(Difficulty.Hard)
            assertEquals("en", reader.store.data.first()[SettingsPreferences.language])
            assertEquals("keep", reader.store.data.first()[stringPreferencesKey("future")])
            reader.store.edit { it[intPreferencesKey("difficulty")] = 7 }
            assertEquals(Difficulty.Easy, reader.repository.read().difficulty)
            reader.repository.setDifficulty(Difficulty.Medium)
            assertEquals("medium", reader.store.data.first()[SettingsPreferences.difficulty])
        } finally { reader.close() }
    }

    @Test fun readAndFlowFailuresRemainErrorsAndCanBeRetried() = runTest {
        val path = file()
        val storage = FailingStorage(path)
        val owner = Owner(path, testScheduler, storage)
        try {
            storage.failRead = true
            expectFailure<IOException> { owner.repository.read() }
            storage.failRead = true
            expectFailure<IOException> { owner.repository.settings.first() }
            assertEquals(LastGameSettings(Difficulty.Easy, GameLanguage.English), owner.repository.read())
            owner.repository.setDifficulty(Difficulty.Hard)
            assertEquals(LastGameSettings(Difficulty.Hard, GameLanguage.English), owner.repository.read())
        } finally { owner.close() }
    }

    @Test fun failedWritePreservesFileAndStateAndAllowsRetry() = runTest {
        val path = file()
        val storage = FailingStorage(path)
        val owner = Owner(path, testScheduler, storage)
        try {
            owner.repository.setDifficulty(Difficulty.Medium)
            val before = path.readBytes()
            storage.failWrite = true
            expectFailure<IOException> { owner.repository.setDifficulty(Difficulty.Expert) }
            assertEquals(LastGameSettings(Difficulty.Medium), owner.repository.read())
            assertArrayEquals(before, path.readBytes())
            owner.repository.setDifficulty(Difficulty.Expert)
            assertEquals(LastGameSettings(Difficulty.Expert), owner.repository.read())
        } finally { owner.close() }
    }

    @Test fun corruptFileIsNotResetOrReportedAsDefaults() = runTest {
        val path = file().apply { writeBytes(byteArrayOf(-1, -1, -1)) }
        val before = path.readBytes()
        val owner = Owner(path, testScheduler)
        try {
            expectFailure<CorruptionException> { owner.repository.read() }
            expectFailure<CorruptionException> { owner.repository.settings.first() }
            assertArrayEquals(before, path.readBytes())
        } finally { owner.close() }
    }

    @Test fun cancellationBeforeCommitRemainsCancellationAndDoesNotChangeSettings() = runTest {
        val owner = Owner(file(), testScheduler)
        try {
            owner.repository.setDifficulty(Difficulty.Medium)
            var completed = false
            var cancelled = false
            val operation = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    currentCoroutineContext().cancel()
                    owner.repository.setDifficulty(Difficulty.Expert)
                    completed = true
                } catch (expected: CancellationException) { cancelled = true; throw expected }
            }
            operation.join()
            assertTrue(operation.isCancelled)
            assertTrue(cancelled)
            assertFalse(completed)
            assertEquals(LastGameSettings(Difficulty.Medium), owner.repository.read())
        } finally { owner.close() }
    }

    private suspend inline fun <reified T : Throwable> expectFailure(block: () -> Unit) {
        try { block(); fail("Expected ${T::class.java.simpleName}") }
        catch (failure: Throwable) { if (failure !is T) throw failure }
    }

    /** Fail inside a real file transaction; DataStore must not publish a failed write. */
    private class FailingStorage(file: File) : Storage<Preferences> {
        var failRead = false
        var failWrite = false
        private val actual = testSettingsStorage(file)
        override fun createConnection(): StorageConnection<Preferences> {
            val connection = actual.createConnection()
            return object : StorageConnection<Preferences> by connection {
                override suspend fun <R> readScope(block: suspend ReadScope<Preferences>.(Boolean) -> R): R =
                    connection.readScope { locked ->
                        if (failRead) { failRead = false; throw IOException("injected read") }
                        block(this, locked)
                    }

                override suspend fun writeScope(block: suspend WriteScope<Preferences>.() -> Unit) =
                    connection.writeScope {
                        val real = this
                        val faulting = object : WriteScope<Preferences> by real {
                            override suspend fun writeData(value: Preferences) {
                                real.writeData(value)
                                if (failWrite) { failWrite = false; throw IOException("injected pre-commit write") }
                            }
                        }
                        block(faulting)
                    }
            }
        }
    }
}
