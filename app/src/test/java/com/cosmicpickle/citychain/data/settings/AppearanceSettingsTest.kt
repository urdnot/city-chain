package com.cosmicpickle.citychain.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.domain.model.GameLanguage
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class AppearanceSettingsTest {
    @Test fun historyChoiceSurvivesReopeningAndGameSettingsChanges() = runTest {
        val file = File(temp.newFolder(), "links.preferences_pb")
        suspend fun open(block: suspend (SharedSettingsRepository) -> Unit) {
            val job = SupervisorJob()
            try {
                block(testSettingsRepository(file, CoroutineScope(job + StandardTestDispatcher(testScheduler))))
            } finally { job.cancelAndJoin() }
        }
        open { settings ->
            assertFalse(settings.skipsHistoryConfirmation())
            settings.rememberHistoryConfirmation()
            settings.setLanguage(GameLanguage.Russian)
            settings.setDifficulty(Difficulty.Hard)
        }
        open { assertTrue(it.skipsHistoryConfirmation()) }
    }

    @get:Rule val temp = TemporaryFolder()

    @Test fun missingUnknownAndWrongTypeDefaultToNotebook() {
        for (prefs in listOf(emptyPreferences(), preferencesOf(SettingsPreferences.themeMode to "system"),
            preferencesOf(intPreferencesKey("theme_mode") to 42))) {
            assertEquals(AppThemeMode.Notebook, SettingsPreferences.decodeTheme(prefs))
        }
        assertEquals(AppThemeMode.Dark, SettingsPreferences.decodeTheme(preferencesOf(SettingsPreferences.themeMode to "dark")))
        assertEquals(AppThemeMode.Light, SettingsPreferences.decodeTheme(preferencesOf(SettingsPreferences.themeMode to "light")))
        assertEquals(AppThemeMode.Notebook, SettingsPreferences.decodeTheme(preferencesOf(SettingsPreferences.themeMode to "notebook")))
    }

    @Test fun memoryCyclesThroughAllThreeThemes() {
        val port = MemoryAppearanceSettings()
        assertEquals(AppThemeMode.Notebook, port.theme.value)
        for (expected in listOf(AppThemeMode.Light, AppThemeMode.Dark, AppThemeMode.Notebook)) {
            port.toggleTheme(); assertEquals(expected, port.theme.value)
        }
    }

    @Test fun realStoreReopensThemeWithoutLosingGameOrHeightKeys() = runTest {
        for ((index, expected) in listOf(AppThemeMode.Light, AppThemeMode.Dark, AppThemeMode.Notebook).withIndex()) {
            verifyReopenedTheme(index + 1, expected)
        }
    }

    private suspend fun TestScope.verifyReopenedTheme(toggles: Int, expected: AppThemeMode) {
        val file = File(temp.newFolder(), "appearance.preferences_pb")
        val firstJob = SupervisorJob()
        val owner = testSettingsRepository(file, CoroutineScope(firstJob + StandardTestDispatcher(testScheduler)))
        owner.read()
        owner.setDifficulty(Difficulty.Hard); owner.setLanguage(GameLanguage.English)
        owner.observeImeHeight(600, 900)
        assertEquals(AppThemeMode.Notebook, owner.theme.value)
        repeat(toggles) { owner.toggleTheme() }
        advanceUntilIdle(); firstJob.cancelAndJoin()
        val nextJob = SupervisorJob()
        try {
            val reopened = testSettingsRepository(file, CoroutineScope(nextJob + StandardTestDispatcher(testScheduler)))
            assertEquals(LastGameSettings(Difficulty.Hard, GameLanguage.English), reopened.read())
            assertEquals(expected, reopened.theme.value)
            assertEquals(ImeLayoutCache(600, 900), reopened.imeCache.value.heights)
        } finally { nextJob.cancelAndJoin() }
    }

    private class Store : DataStore<Preferences> {
        val values = MutableStateFlow<Preferences>(emptyPreferences())
        var gate: CompletableDeferred<Unit>? = null
        var fail = false
        val written = mutableListOf<String>()
        private val mutex = Mutex()
        override val data = values
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences) = mutex.withLock {
            gate?.await()
            if (fail) { fail = false; throw IOException("injected") }
            transform(values.value).also { values.value = it; it[SettingsPreferences.themeMode]?.let(written::add) }
        }
    }

    @Test fun toggleBeforeInitialReadStartsFromNotebookAndKeepsTheChoice() = runTest {
        val store = Store()
        val repo = SharedSettingsRepository(store, backgroundScope)
        assertNull(repo.theme.value)
        repo.toggleTheme()
        assertEquals(AppThemeMode.Light, repo.theme.value)
        runCurrent()
        assertEquals(AppThemeMode.Light, repo.theme.value)
        assertEquals(listOf("light"), store.written)
    }

    @Test fun rapidSelectionIsImmediateOrderedAndImmuneToOldReads() = runTest {
        val store = Store(); val job = SupervisorJob()
        val repo = SharedSettingsRepository(store, CoroutineScope(job + StandardTestDispatcher(testScheduler)))
        try {
            repo.read()
            val initial = repo.settings.first()
            store.gate = CompletableDeferred()
            repeat(4) { repo.toggleTheme() }
            assertEquals(AppThemeMode.Light, repo.theme.value)
            runCurrent(); assertTrue(store.written.isEmpty())
            store.gate!!.complete(Unit); advanceUntilIdle()
            assertEquals(listOf("light", "dark", "notebook", "light"), store.written)
            assertEquals("light", store.values.value[SettingsPreferences.themeMode])
            store.values.value = preferencesOf(SettingsPreferences.themeMode to "dark"); runCurrent()
            assertEquals(AppThemeMode.Light, repo.theme.value)
            assertEquals(initial, repo.settings.first())
        } finally { job.cancelAndJoin() }
    }

    @Test fun failedWriteKeepsLiveChoiceAndNextChoiceWritesAgain() = runTest {
        val store = Store(); val job = SupervisorJob()
        val repo = SharedSettingsRepository(store, CoroutineScope(job + StandardTestDispatcher(testScheduler)))
        try {
            repo.read(); store.fail = true
            repo.toggleTheme(); runCurrent()
            assertEquals(AppThemeMode.Light, repo.theme.value)
            assertNull(store.values.value[SettingsPreferences.themeMode])
            // New screens share the live owner, not the durable value.
            val nextScreen: AppearanceSettingsPort = repo
            assertEquals(AppThemeMode.Light, nextScreen.theme.value)
            repo.toggleTheme(); advanceUntilIdle()
            assertEquals(AppThemeMode.Dark, repo.theme.value)
            assertEquals("dark", store.values.value[SettingsPreferences.themeMode])
        } finally { job.cancelAndJoin() }
    }

    @Test fun readFailureUnblocksAppearanceWithNotebookAndToggleStillWorks() = runTest {
        val store = object : DataStore<Preferences> {
            override val data = flow<Preferences> { throw IOException("read failure") }
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences = throw IOException("write failure")
        }
        val job = SupervisorJob()
        val repo = SharedSettingsRepository(store, CoroutineScope(job + StandardTestDispatcher(testScheduler)))
        try {
            assertNull(repo.theme.value); runCurrent()
            assertEquals(AppThemeMode.Notebook, repo.theme.value)
            repo.toggleTheme(); runCurrent()
            assertEquals(AppThemeMode.Light, repo.theme.value)
        } finally { job.cancelAndJoin() }
    }
}
