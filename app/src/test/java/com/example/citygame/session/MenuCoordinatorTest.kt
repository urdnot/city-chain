package com.example.citygame.session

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
    private class Settings : LastGameSettingsRepository {
        val values = MutableStateFlow(Result.success(LastGameSettings()))
        override val settings = values.map { it.getOrThrow() }
        override suspend fun read() = settings.first()
        val writes = mutableListOf<Difficulty>()
        var write: suspend (Difficulty) -> Unit = { values.value = Result.success(LastGameSettings(it)) }
        override suspend fun setDifficulty(difficulty: Difficulty) { writes.add(difficulty); write(difficulty) }
        override suspend fun setLanguage(language: GameLanguage): Unit = error("No other languages")
    }
    private class Scores : HighScoresRepository {
        val values = MutableStateFlow(Result.success(emptyList<HighScore>()))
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
    private class Fixture(val test: TestScope) {
        val settings = Settings()
        val scores = Scores()
        val worker = Worker()
        var opens = 0
        val owner = SupervisorJob(test.coroutineContext[Job])
        val coordinator = GameCoordinator(CoroutineScope(test.coroutineContext + owner), settings, scores,
            GameRuntimeFactory { _, _ -> opens++; error("Not needed by control tests") }, worker)
        val state get() = coordinator.state.value
        fun tick() = test.testScheduler.runCurrent()
        fun close() { coordinator.close(); owner.cancel(); while (worker.queue.isNotEmpty()) worker.queue.removeFirst()() }
    }

    @Test fun navigationDoesNotCreateGameAndRejectsOldMenuEvents() = runTest {
        val f = Fixture(this)
        try {
            f.tick()
            val menu = f.state.actionToken
            f.coordinator.openScores(menu); f.coordinator.start(menu); f.tick()
            assertEquals(SessionRoute.Scores, f.state.route)
            assertFalse(f.state.canStart); assertEquals(0, f.opens); assertTrue(f.worker.queue.isEmpty())
            f.coordinator.backToMenu(menu); f.tick()
            assertEquals(SessionRoute.Scores, f.state.route)
            f.coordinator.backToMenu(f.state.actionToken); f.tick()
            assertTrue(f.state.canStart)
            f.coordinator.openScores(menu); f.tick()
            assertEquals(SessionRoute.Menu, f.state.route)
        } finally { f.close() }
    }

    @Test fun acceptedStartBlocksNavigationAndDuplicateStart() = runTest {
        val f = Fixture(this)
        try {
            f.tick(); val token = f.state.actionToken
            f.coordinator.start(token); f.coordinator.openScores(token); f.coordinator.start(token); f.tick()
            assertEquals(OperationPhase.Starting, f.state.operation)
            assertEquals(SessionRoute.Menu, f.state.route)
            assertFalse(f.state.canOpenScores); assertEquals(1, f.worker.queue.size)
        } finally { f.close() }
    }

    @Test fun selectorsAreBoundedAndPinOnlyConfirmedSettings() = runTest {
        val f = Fixture(this)
        try {
            f.tick()
            f.coordinator.changeDifficulty(-1, f.state.actionToken)
            f.coordinator.changeLanguage(1, f.state.actionToken); f.tick()
            assertTrue(f.settings.writes.isEmpty()); assertFalse(f.state.canPreviousDifficulty)
            for (mode in listOf(Difficulty.Medium, Difficulty.Hard, Difficulty.Expert)) {
                val token = f.state.actionToken
                f.coordinator.changeDifficulty(1, token); f.coordinator.changeDifficulty(1, token)
                f.coordinator.start(token); f.tick()
                assertEquals(mode, f.state.displayedSettings!!.difficulty)
                assertTrue(f.state.canStart); assertNull(f.state.session); assertTrue(f.worker.queue.isEmpty())
            }
            assertFalse(f.state.canNextDifficulty)
            f.coordinator.changeDifficulty(1, f.state.actionToken); f.tick()
            assertEquals(3, f.settings.writes.size)
            for (mode in listOf(Difficulty.Hard, Difficulty.Medium, Difficulty.Easy)) {
                f.coordinator.changeDifficulty(-1, f.state.actionToken); f.tick()
                assertEquals(mode, f.state.displayedSettings!!.difficulty)
            }
        } finally { f.close() }
    }

    @Test fun startWaitsForSetterAndFlowInEitherOrder() = runTest {
        for (flowFirst in listOf(true, false)) {
            val f = Fixture(this)
            try {
                val release = CompletableDeferred<Unit>()
                f.settings.write = { release.await() }; f.tick()
                f.coordinator.changeDifficulty(1, f.state.actionToken); f.tick()
                assertTrue(f.state.settingsChange is SettingsChange.Saving)
                assertFalse(f.state.canStart); assertFalse(f.state.canChangeDifficulty)
                if (flowFirst) f.settings.values.value = Result.success(LastGameSettings(Difficulty.Medium)) else release.complete(Unit)
                f.tick(); f.coordinator.start(f.state.actionToken); f.tick()
                assertFalse(f.state.canStart); assertTrue(f.worker.queue.isEmpty())
                if (flowFirst) release.complete(Unit) else f.settings.values.value = Result.success(LastGameSettings(Difficulty.Medium))
                f.tick(); assertTrue(f.state.canStart)
                assertEquals(SettingsChange.Idle, f.state.settingsChange)
            } finally { f.close() }
        }
    }

    @Test fun failedWritesRetrySameTargetAndCancelWithoutRollbackWrite() = runTest {
        val f = Fixture(this)
        try {
            f.settings.write = { throw IOException("disk") }; f.tick()
            f.coordinator.changeDifficulty(1, f.state.actionToken); f.tick()
            val failure = f.state.settingsChange as SettingsChange.Failed
            assertFalse(f.state.canStart); assertEquals(Difficulty.Easy, f.state.displayedSettings!!.difficulty)
            f.settings.write = { throw CancellationException("interrupted") }
            f.coordinator.retrySettingsChange(failure.id); f.tick()
            val cancelled = f.state.settingsChange as SettingsChange.Failed
            assertTrue(cancelled.cause is CancellationException); assertNotEquals(failure.id, cancelled.id)
            f.coordinator.cancelSettingsChange(failure.id); f.tick()
            assertEquals(cancelled, f.state.settingsChange)
            f.coordinator.cancelSettingsChange(cancelled.id); f.tick()
            assertTrue(f.state.canStart); assertEquals(listOf(Difficulty.Medium, Difficulty.Medium), f.settings.writes)
            f.settings.write = { f.settings.values.value = Result.success(LastGameSettings(it)) }
            f.coordinator.changeDifficulty(1, f.state.actionToken); f.tick()
            assertEquals(Difficulty.Medium, f.state.displayedSettings!!.difficulty)
        } finally { f.close() }
    }

    @Test fun readRetryAndNavigationDoNotResolveFailedWrite() = runTest {
        val f = Fixture(this)
        try {
            f.settings.write = { throw IOException("write") }; f.tick()
            f.coordinator.changeDifficulty(1, f.state.actionToken); f.tick()
            val failed = f.state.settingsChange
            f.settings.values.value = Result.failure(IOException("read")); f.tick()
            f.coordinator.openScores(f.state.actionToken); f.tick()
            f.settings.values.value = Result.success(LastGameSettings())
            f.coordinator.retrySettings(); f.tick()
            f.coordinator.backToMenu(f.state.actionToken); f.tick()
            assertEquals(failed, f.state.settingsChange); assertFalse(f.state.canStart)
            f.coordinator.cancelSettingsChange((failed as SettingsChange.Failed).id); f.tick()
            assertTrue(f.state.canStart)
        } finally { f.close() }
    }

    @Test fun clearDuringWriteSuppressesEvenNonCancellableLateCompletion() = runTest {
        val f = Fixture(this)
        val release = CompletableDeferred<Unit>()
        f.settings.write = { withContext(NonCancellable) { release.await() } }
        f.tick(); f.coordinator.changeDifficulty(1, f.state.actionToken); f.tick()
        val before = f.state
        f.close(); release.complete(Unit); f.tick()
        assertSame(before, f.state); assertEquals(1, f.settings.writes.size)
    }

    @Test fun scoresRoundTripWorksWithBothReadErrors() = runTest {
        val f = Fixture(this)
        try {
            f.settings.values.value = Result.failure(IOException("settings"))
            f.scores.values.value = Result.failure(IOException("scores")); f.tick()
            assertTrue(f.state.settings is SourceState.Error); assertFalse(f.state.canStart)
            f.coordinator.openScores(f.state.actionToken); f.tick()
            assertEquals(SessionRoute.Scores, f.state.route)
            assertTrue(f.state.highScores is SourceState.Error)
            f.coordinator.backToMenu(f.state.actionToken); f.tick()
            assertEquals(SessionRoute.Menu, f.state.route); assertNull(f.state.session)
        } finally { f.close() }
    }
}
