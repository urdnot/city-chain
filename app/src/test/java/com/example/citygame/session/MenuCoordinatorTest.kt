package com.example.citygame.session

import com.example.citygame.data.scores.testStarters
import com.example.citygame.data.settings.*
import com.example.citygame.data.scores.*
import com.example.citygame.domain.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class MenuCoordinatorTest {
    @Test fun aboutNavigationPreservesSelectionAndRejectsStaleAndStartingActions() = runTest {
        val f = Fixture(this, listOf(GameLanguage.English, GameLanguage.Russian, GameLanguage.Ukrainian))
        try {
            f.tick()
            f.coordinator.changeLanguage(1, f.state.menuContext)
            f.coordinator.changeDifficulty(1, f.state.menuContext); f.tick()
            val selected = f.state.displayedSettings
            val menu = f.state.menuContext
            f.coordinator.openAbout(menu); f.coordinator.start(menu); f.tick()
            assertEquals(SessionRoute.About, f.state.route)
            assertTrue(f.state.canReturnToMenu); assertFalse(f.state.canOpenAbout)
            assertTrue(f.worker.queue.isEmpty()); assertNull(f.state.session)
            f.coordinator.backToMenu(menu); f.tick()
            assertEquals(SessionRoute.About, f.state.route)
            f.coordinator.backToMenu(f.state.menuContext); f.tick()
            assertEquals(selected, f.state.displayedSettings)
            f.coordinator.openAbout(menu); f.tick()
            assertEquals(SessionRoute.Menu, f.state.route)
            val fresh = f.state.menuContext
            f.coordinator.start(fresh); f.coordinator.openAbout(fresh); f.tick()
            assertEquals(OperationPhase.Starting, f.state.operation)
            assertEquals(SessionRoute.Menu, f.state.route)
            assertEquals(1, f.worker.queue.size)
            assertFalse(f.state.canOpenAbout)
            assertFalse(AppSessionState(route = SessionRoute.Game).canOpenAbout)
        } finally { f.close() }
    }
    @Test fun ukrainianSelectionStartsImmediatelyBeforeSaveAndSurvivesWriteFailure() = runTest {
        val f = Fixture(this, listOf(GameLanguage.English,GameLanguage.Russian,GameLanguage.Ukrainian))
        val release=CompletableDeferred<Unit>()
        try {
            f.settings.writeLanguage = { release.await(); throw IOException("disk") }
            f.tick(); val context=f.state.menuContext
            f.coordinator.changeLanguage(1,context); f.coordinator.changeLanguage(1,context)
            f.coordinator.start(context); f.tick()
            assertEquals(GameLanguage.Ukrainian,f.state.displayedSettings!!.language)
            f.worker.queue.removeFirst()(); f.tick()
            assertEquals(GameLanguage.Ukrainian,f.opened.single().language)
            release.complete(Unit); f.tick()
            assertEquals(GameLanguage.Ukrainian,f.state.displayedSettings!!.language)
            assertEquals(GameLanguage.English,f.settings.read().language)
        } finally { release.complete(Unit); f.close() }
    }
    private class Settings : LastGameSettingsRepository {
        val values = MutableStateFlow(Result.success(LastGameSettings()))
        override val settings = values.map { it.getOrThrow() }
        override suspend fun read() = settings.first()
        val writes = mutableListOf<Difficulty>()
        var inFlight = 0; var maximum = 0
        var write: suspend (Difficulty) -> Unit = { values.value = Result.success(LastGameSettings(it)) }
        val languageWrites = mutableListOf<GameLanguage>()
        var writeLanguage: suspend (GameLanguage) -> Unit = {
            values.value = Result.success(values.value.getOrThrow().copy(language = it))
        }
        override suspend fun setDifficulty(difficulty: Difficulty) {
            writes.add(difficulty); inFlight++; maximum = maxOf(maximum, inFlight)
            try { write(difficulty) } finally { inFlight-- }
        }
        override suspend fun setLanguage(language: GameLanguage) {
            languageWrites.add(language); inFlight++; maximum = maxOf(maximum, inFlight)
            try { writeLanguage(language) } finally { inFlight-- }
        }
    }
    private class Scores : HighScoresRepository {
        val values = MutableStateFlow(Result.success(emptyList<HighScore>()))
        val personal = MutableStateFlow(Result.success(emptyList<HighScore>()))
        override var personalTopTen: Flow<List<HighScore>> = personal.map { it.getOrThrow() }
        override val topTen = values.map { it.getOrThrow() }
        override suspend fun readTopTen() = topTen.first()
        override suspend fun qualifies(score: Long): Boolean = error("No eligibility")
        override suspend fun save(playerName: String, score: Long): SaveScoreResult = error("No saves")
    }
    private class Worker : GameWorker {
        val queue = ArrayDeque<() -> Unit>()
        override fun execute(action: () -> Unit) { queue.addLast(action) }
        override fun close() {}
    }
    private class Fixture(val test: TestScope, languages: List<GameLanguage> = listOf(GameLanguage.Russian)) {
        val settings = Settings(); val scores = Scores(); val worker = Worker()
        val opened = mutableListOf<LastGameSettings>()
        val owner = SupervisorJob(test.coroutineContext[Job])
        val coordinator = GameCoordinator(CoroutineScope(test.coroutineContext + owner), settings, scores,
            GameRuntimeFactory { selection, _ -> opened.add(selection); throw IOException("Open checkpoint") }, worker,
            availableLanguages = languages, aiReplyDelay = AiReplyDelay {})
        val state get() = coordinator.state.value
        fun tick() = test.testScheduler.runCurrent()
        fun close() { coordinator.close(); owner.cancel(); while (worker.queue.isNotEmpty()) worker.queue.removeFirst()() }
    }

    @Test fun lateFailureFromCancelledPersonalReadCannotReplaceNewSnapshot() = runTest {
        val f = Fixture(this)
        val release = CompletableDeferred<Unit>()
        try {
            f.scores.personalTopTen = flow {
                try {
                    emit(emptyList())
                    awaitCancellation()
                } finally {
                    withContext(NonCancellable) { release.await() }
                    throw IOException("obsolete read")
                }
            }
            f.tick()
            assertTrue(f.state.personalScores is SourceState.Ready)
            val fresh = listOf(HighScore("New", 1))
            f.scores.personalTopTen = flowOf(fresh)
            f.coordinator.retryPersonalScores()
            f.tick()
            assertEquals(fresh, (f.state.personalScores as SourceState.Ready).value)
            release.complete(Unit)
            f.tick()
            assertEquals(fresh, (f.state.personalScores as SourceState.Ready).value)
        } finally { release.complete(Unit); f.close() }
    }

    @Test fun personalFailureAndRetryPreserveGeneralSnapshot() = runTest {
        val f = Fixture(this)
        try {
            f.scores.values.value = Result.success(testStarters)
            f.scores.personal.value = Result.failure(IllegalStateException("personal"))
            f.tick()
            val general = f.state.highScores
            assertTrue(general is SourceState.Ready)
            assertTrue(f.state.personalScores is SourceState.Error)
            val rows = listOf(HighScore("Alex", 1))
            f.scores.personal.value = Result.success(rows)
            f.coordinator.retryPersonalScores()
            f.coordinator.retryPersonalScores()
            f.tick()
            assertSame(general, f.state.highScores)
            assertEquals(rows, (f.state.personalScores as SourceState.Ready).value)
            f.scores.values.value = Result.failure(IllegalStateException("general"))
            f.tick()
            assertTrue(f.state.highScores is SourceState.Error)
            assertEquals(rows, (f.state.personalScores as SourceState.Ready).value)
        } finally { f.close() }
    }

    @Test fun rapidLanguageChangesUseLatestForStartAndSerializeWrites() = runTest {
        val f = Fixture(this, listOf(GameLanguage.English, GameLanguage.Russian))
        val release = CompletableDeferred<Unit>()
        try {
            f.settings.writeLanguage = { release.await(); f.settings.values.value =
                Result.success(f.settings.values.value.getOrThrow().copy(language = it)) }
            f.tick(); val context = f.state.menuContext
            assertFalse(f.state.canPreviousLanguage); assertTrue(f.state.canNextLanguage)
            f.coordinator.changeLanguage(1, context); f.coordinator.changeLanguage(-1, context)
            f.coordinator.changeLanguage(1, context); f.coordinator.changeLanguage(1, context)
            f.coordinator.start(context); f.tick()
            assertEquals(GameLanguage.Russian, f.state.displayedSettings!!.language)
            assertEquals(listOf(GameLanguage.Russian), f.settings.languageWrites)
            f.worker.queue.removeFirst()(); f.tick()
            assertEquals(GameLanguage.Russian, f.opened.single().language)
            release.complete(Unit); f.tick()
            assertEquals(listOf(GameLanguage.Russian, GameLanguage.English, GameLanguage.Russian), f.settings.languageWrites)
            assertEquals(1, f.settings.maximum)
            assertEquals(GameLanguage.Russian, f.settings.read().language)
            f.settings.values.value = Result.success(LastGameSettings()); f.tick()
            assertEquals(GameLanguage.Russian, f.state.displayedSettings!!.language)
        } finally { release.complete(Unit); f.close() }
    }

    @Test fun languageWriteFailureRetainsRamChoiceAcrossMenuButNewOwnerReadsStorage() = runTest {
        val f = Fixture(this, listOf(GameLanguage.English, GameLanguage.Russian))
        try {
            f.settings.writeLanguage = { throw IOException("disk") }; f.tick()
            f.coordinator.changeLanguage(1, f.state.menuContext); f.tick()
            assertTrue(f.state.settingsChange is SettingsChange.Failed)
            f.coordinator.openScores(f.state.menuContext); f.tick()
            f.coordinator.backToMenu(f.state.menuContext); f.tick()
            assertEquals(GameLanguage.Russian, f.state.displayedSettings!!.language)
            assertTrue(f.state.canStart); assertFalse(f.state.canNextLanguage)
            assertEquals(GameLanguage.English, f.settings.read().language)
            val restored = Fixture(this, listOf(GameLanguage.English, GameLanguage.Russian))
            try { restored.tick(); assertEquals(GameLanguage.English, restored.state.displayedSettings!!.language) }
            finally { restored.close() }
        } finally { f.close() }
    }

    @Test fun navigationAndStaleMenuContextsDoNotCreateHiddenGame() = runTest {
        val f = Fixture(this)
        try {
            f.tick(); val menu = f.state.menuContext
            f.coordinator.openScores(menu); f.coordinator.start(menu); f.tick()
            assertEquals(SessionRoute.Scores, f.state.route); assertTrue(f.worker.queue.isEmpty())
            f.coordinator.backToMenu(menu); f.tick(); assertEquals(SessionRoute.Scores, f.state.route)
            f.coordinator.backToMenu(f.state.menuContext); f.tick()
            f.coordinator.changeDifficulty(1, menu); f.coordinator.start(menu); f.tick()
            assertEquals(Difficulty.Easy, f.state.displayedSettings!!.difficulty); assertTrue(f.worker.queue.isEmpty())
            val token = f.state.menuContext
            f.coordinator.start(token); f.coordinator.openScores(token); f.coordinator.start(token); f.tick()
            assertEquals(1, f.worker.queue.size); assertEquals(OperationPhase.Starting, f.state.operation)
        } finally { f.close() }
    }

    @Test fun rapidClicksAndImmediateStartUseLatestSelectionBeforeAnySaveOrRender() = runTest {
        val f = Fixture(this); val release = CompletableDeferred<Unit>()
        try {
            f.settings.write = { release.await(); f.settings.values.value = Result.success(LastGameSettings(it)) }
            f.tick(); val context = f.state.menuContext
            repeat(3) { f.coordinator.changeDifficulty(1, context) }
            f.coordinator.start(context); f.coordinator.start(context); f.tick()
            assertEquals(Difficulty.Expert, f.state.displayedSettings!!.difficulty)
            assertEquals(listOf(Difficulty.Medium), f.settings.writes)
            assertEquals(1, f.worker.queue.size)
            f.worker.queue.removeFirst()(); f.tick()
            assertEquals(Difficulty.Expert, f.opened.single().difficulty)
            release.complete(Unit); f.tick()
            assertEquals(listOf(Difficulty.Medium, Difficulty.Hard, Difficulty.Expert), f.settings.writes)
            assertEquals(1, f.settings.maximum); assertEquals(SettingsChange.Idle, f.state.settingsChange)
            assertEquals(Difficulty.Expert, f.settings.read().difficulty)
            assertEquals(Difficulty.Expert, f.state.displayedSettings!!.difficulty)
        } finally { release.complete(Unit); f.close() }
    }

    @Test fun directionChangesAreBoundedAndSavingDoesNotDisableControls() = runTest {
        val f = Fixture(this); val release = CompletableDeferred<Unit>()
        try {
            f.settings.write = { release.await() }; f.tick(); val token = f.state.menuContext
            f.coordinator.changeDifficulty(-1, token); f.coordinator.changeLanguage(1, token)
            f.coordinator.changeDifficulty(1, token); f.coordinator.changeDifficulty(1, token); f.coordinator.changeDifficulty(-1, token)
            f.tick(); assertEquals(Difficulty.Medium, f.state.displayedSettings!!.difficulty)
            assertTrue(f.state.canStart); assertTrue(f.state.canPreviousDifficulty); assertTrue(f.state.canNextDifficulty)
            repeat(4) { f.coordinator.changeDifficulty(1, token) }; f.tick()
            assertEquals(Difficulty.Expert, f.state.displayedSettings!!.difficulty); assertFalse(f.state.canNextDifficulty)
            repeat(4) { f.coordinator.changeDifficulty(-1, token) }; f.tick()
            assertEquals(Difficulty.Easy, f.state.displayedSettings!!.difficulty); assertFalse(f.state.canPreviousDifficulty)
        } finally { release.complete(Unit); f.tick(); f.close() }
    }

    @Test fun latestErrorRetainsSelectionAndAllowsStartAndRetryOnlyLatestVersion() = runTest {
        val f = Fixture(this)
        try {
            f.settings.write = { throw IOException("disk") }; f.tick()
            f.coordinator.changeDifficulty(1, f.state.menuContext); f.tick()
            val old = f.state.settingsChange as SettingsChange.Failed
            assertEquals(Difficulty.Medium, f.state.displayedSettings!!.difficulty); assertTrue(f.state.canStart)
            f.coordinator.changeDifficulty(1, f.state.menuContext); f.tick()
            val latest = f.state.settingsChange as SettingsChange.Failed
            f.coordinator.retrySettingsChange(old.id); f.tick()
            assertEquals(2, f.settings.writes.size)
            f.settings.write = { throw CancellationException("interrupted") }
            f.coordinator.retrySettingsChange(latest.id); f.tick()
            assertTrue((f.state.settingsChange as SettingsChange.Failed).cause is CancellationException)
            assertTrue(f.state.canStart); assertEquals(Difficulty.Hard, f.state.displayedSettings!!.difficulty)
            f.coordinator.start(f.state.menuContext); f.tick(); f.worker.queue.removeFirst()(); f.tick()
            assertEquals(Difficulty.Hard, f.opened.single().difficulty)
            f.settings.write = { f.settings.values.value = Result.success(LastGameSettings(it)) }
            f.coordinator.retrySettingsChange((f.state.settingsChange as SettingsChange.Failed).id); f.tick()
            assertEquals(SettingsChange.Idle, f.state.settingsChange)
            assertEquals(Difficulty.Hard, f.settings.read().difficulty)
        } finally { f.close() }
    }

    @Test fun oldWriteFailureDoesNotStopNewerWritesAndLateEmissionsCannotRollback() = runTest {
        val f = Fixture(this); val release = CompletableDeferred<Unit>()
        try {
            f.settings.write = { if (it == Difficulty.Medium) { release.await(); throw IOException("old") }
                f.settings.values.value = Result.success(LastGameSettings(it)) }
            f.tick(); val token = f.state.menuContext
            repeat(3) { f.coordinator.changeDifficulty(1, token) }; f.tick()
            f.settings.values.value = Result.success(LastGameSettings(Difficulty.Easy)); f.tick()
            assertEquals(Difficulty.Expert, f.state.displayedSettings!!.difficulty)
            release.complete(Unit); f.tick()
            assertEquals(SettingsChange.Idle, f.state.settingsChange)
            assertEquals(Difficulty.Expert, f.settings.read().difficulty)
            f.settings.values.value = Result.success(LastGameSettings(Difficulty.Medium)); f.tick()
            assertEquals(Difficulty.Expert, f.state.displayedSettings!!.difficulty)
        } finally { release.complete(Unit); f.close() }
    }

    @Test fun errorReadingAfterLocalChoiceDoesNotDiscardItAndInitialErrorStillBlocksStart() = runTest {
        val f = Fixture(this)
        try {
            f.settings.values.value = Result.failure(IOException("initial")); f.tick()
            assertFalse(f.state.canStart)
            f.coordinator.openScores(f.state.menuContext); f.tick()
            f.coordinator.backToMenu(f.state.menuContext); f.tick()
            f.settings.values.value = Result.success(LastGameSettings()); f.coordinator.retrySettings(); f.tick()
            f.coordinator.changeDifficulty(1, f.state.menuContext); f.tick()
            f.settings.values.value = Result.failure(IOException("later")); f.tick()
            assertTrue(f.state.canStart); assertEquals(Difficulty.Medium, f.state.displayedSettings!!.difficulty)
        } finally { f.close() }
    }

    @Test fun clearDuringWriteSuppressesNonCancellableCompletionAndQueuedWrites() = runTest {
        val f = Fixture(this); val release = CompletableDeferred<Unit>()
        f.settings.write = { withContext(NonCancellable) { release.await() } }
        f.tick(); repeat(3) { f.coordinator.changeDifficulty(1, f.state.menuContext) }; f.tick()
        val before = f.state
        f.close(); release.complete(Unit); f.tick()
        assertSame(before, f.state); assertEquals(1, f.settings.writes.size)
    }
}
