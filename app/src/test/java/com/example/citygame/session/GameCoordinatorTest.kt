package com.example.citygame.session

import com.example.citygame.data.scores.*
import com.example.citygame.data.settings.*
import com.example.citygame.domain.ai.RandomSource
import com.example.citygame.domain.catalog.*
import com.example.citygame.domain.engine.*
import com.example.citygame.domain.model.*
import com.example.citygame.domain.search.InMemoryPlayerCitiesLookup
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class GameCoordinatorTest {
    private class Settings(mode: Difficulty) : LastGameSettingsRepository {
        val values = MutableStateFlow(Result.success(LastGameSettings(mode)))
        var custom: Flow<LastGameSettings>? = null
        override val settings get() = custom ?: values.map { it.getOrThrow() }
        override suspend fun read() = settings.first()
        override suspend fun setDifficulty(difficulty: Difficulty): Unit = error("Read-only boundary")
        override suspend fun setLanguage(language: GameLanguage): Unit = error("Read-only boundary")
    }
    private class Scores : HighScoresRepository {
        val values = MutableStateFlow(Result.success(emptyList<HighScore>()))
        override val topTen = values.map { it.getOrThrow() }
        override suspend fun readTopTen() = topTen.first()
        override suspend fun qualifies(score: Long): Boolean = error("No eligibility in stage 10")
        override suspend fun save(playerName: String, score: Long): SaveScoreResult = error("No saves in stage 10")
    }
    private class ManualWorker : GameWorker {
        val tasks = ArrayDeque<() -> Unit>()
        var closes = 0
        override fun execute(action: () -> Unit) { check(closes == 0); tasks.addLast(action) }
        override fun close() { closes++ }
        fun next() { tasks.removeFirst()() }
    }
    private class RuntimeFactory(val threshold: Boolean = false) : GameRuntimeFactory {
        var opens = 0
        var closes = 0
        var failOpen = false
        var replaySubmit = false
        var before: (EngineCommand) -> Unit = {}
        var after: (EngineCommand, OperationCancellation) -> Unit = { _, _ -> }
        var inside = false
        val commands = mutableListOf<EngineCommand>()
        val humanNames = (0..20).map { "А${('б'.code + it).toChar()}ва" }

        override fun open(settings: LastGameSettings, cancellation: OperationCancellation): GameRuntime {
            opens++
            cancellation.throwIfCancelled()
            if (failOpen) throw IOException("open")
            fun city(id: String, name: String) = City(id, mapOf(GameLanguage.Russian to CityNames(name)))
            val cities = if (threshold) listOf(city("app-start", "Аба")) +
                (0..25).map { city("app-$it", "А${('б'.code + it).toChar()}ба") } +
                humanNames.mapIndexed { index, name -> city("human-$index", name) }
            else listOf(city("app-start", "Москва"), city("af", "Афины"), city("app-n", "Нью-Йорк"),
                city("k", "Казань"), city("one", "Анапа"), city("two", "Анапа"))
            val candidates = cities.map {
                val human = threshold && it.id.startsWith("human")
                AICandidate(it, CityGameplayData(it.id, GameLanguage.Russian, if (human) 4 else 1, if (human) 0.0 else 0.8))
            }
            val memory = InMemoryAICitiesStore(candidates, "fixture")
            val ai = object : AICitiesStore by memory {
                override fun visitCandidates(query: AICandidateQuery, consume: (AICandidate) -> Unit) {
                    memory.visitCandidates(query) { candidate ->
                        if (query.requiredFirstLetter == null) {
                            if (candidate.cityId == "app-start") consume(candidate)
                        } else if (!threshold || candidate.cityId.startsWith("app")) consume(candidate)
                    }
                }
            }
            val engine = GameEngine(InMemoryPlayerCitiesLookup(cities, "fixture"), memory, ai, RandomSource { 0.99999 }, "rules")
            return object : GameRuntime {
                override val config = SessionConfig(settings.language, settings.difficulty, "rules", "fixture")
                override fun readGameplay(cityIds: List<String>, cancellation: OperationCancellation) = cityIds.map { id ->
                    cancellation.throwIfCancelled(); candidates.single { it.cityId == id }.data
                }
                override fun execute(command: EngineCommand, cancellation: OperationCancellation): EngineResult {
                    check(!inside); inside = true
                    try {
                        cancellation.throwIfCancelled()
                        commands.add(command); before(command)
                        val result = engine.execute(command)
                        after(command, cancellation)
                        return if (replaySubmit && command is EngineCommand.Submit) engine.execute(command) else result
                    } finally { inside = false }
                }
                override fun close() { check(!inside); closes++ }
            }
        }
    }
    private class Fixture(val test: TestScope, mode: Difficulty = Difficulty.Expert, threshold: Boolean = false,
        deliver: ((() -> Unit) -> Unit) = { it() }) {
        val settings = Settings(mode)
        val scores = Scores()
        val worker = ManualWorker()
        val factory = RuntimeFactory(threshold)
        var id = 0
        val parent = SupervisorJob(test.coroutineContext[Job])
        val coordinator = GameCoordinator(CoroutineScope(test.coroutineContext + parent), settings, scores, factory,
            worker, { "id-${++id}" }, deliver)
        val state get() = coordinator.state.value
        fun control() = test.testScheduler.runCurrent()
        fun pump() {
            repeat(100) {
                control()
                if (worker.tasks.isEmpty()) return
                worker.next()
            }
            error("Unexpected work loop")
        }
        fun start() { control(); coordinator.start(state.menuContext); pump() }
        fun submit(text: String) { coordinator.changeDraft(text); control(); coordinator.submit(state.inputContext!!); pump() }
        fun close() { coordinator.close(); pump(); parent.cancel() }
    }

    @Test fun initialStateAndAllModesPinSettingsAndStartExactlyOnce() = runTest {
        for (mode in Difficulty.entries) {
            val f = Fixture(this, mode)
            try {
                assertEquals(SessionRoute.Menu, f.state.route); assertNull(f.state.session); assertFalse(f.state.canStart)
                f.control()
                val token = f.state.menuContext
                f.coordinator.start(token); f.coordinator.start(token); f.control()
                assertEquals(OperationPhase.Starting, f.state.operation)
                assertFalse(f.state.canSubmit); assertEquals(0, f.factory.opens)
                f.pump()
                assertEquals(1, f.factory.opens)
                assertEquals(1, f.state.session!!.history.moves.size)
                assertEquals(mode, f.state.session!!.config.difficulty)
                assertTrue(f.state.canSubmit)
                f.settings.values.value = Result.success(LastGameSettings(Difficulty.Hard))
                f.control(); assertEquals(mode, f.state.session!!.config.difficulty)
                f.coordinator.start(f.state.menuContext); f.pump(); assertEquals(1, f.factory.opens)
            } finally { f.close() }
        }
    }

    @Test fun readOnlySourceFailuresRetryAndLateOldSubscriptionDoNotResetGame() = runTest {
        val f = Fixture(this)
        try {
            f.settings.values.value = Result.failure(IOException("settings"))
            f.control(); f.coordinator.start(f.state.menuContext); f.pump()
            assertEquals(0, f.factory.opens); assertTrue(f.state.settings is SourceState.Error)
            f.settings.values.value = Result.success(LastGameSettings())
            f.coordinator.retrySettings(); f.start()
            val session = f.state.session
            val context = f.state.inputContext
            f.scores.values.value = Result.failure(IOException("scores")); f.control()
            assertTrue(f.state.highScores is SourceState.Error)
            assertSame(session, f.state.session); assertEquals(context, f.state.inputContext)
            f.scores.values.value = Result.success(listOf(HighScore("ACE", 3500)))
            f.coordinator.retryScores(); f.control()
            assertTrue(f.state.highScores is SourceState.Ready)
            val gate = CompletableDeferred<Unit>()
            f.settings.custom = flow {
                withContext(NonCancellable) { gate.await() }
                emit(LastGameSettings(Difficulty.Medium))
            }
            f.coordinator.retrySettings(); f.control()
            f.settings.custom = flowOf(LastGameSettings(Difficulty.Expert))
            f.coordinator.retrySettings(); f.control()
            gate.complete(Unit); f.control()
            assertEquals(Difficulty.Expert, (f.state.settings as SourceState.Ready).value.difficulty)
            assertSame(session, f.state.session)
        } finally { f.close() }
    }

    @Test fun duplicateButtonImeStaleContextAndAlreadyAppliedNeverDuplicateAiOrPoints() = runTest {
        val f = Fixture(this)
        try {
            f.start(); f.factory.replaySubmit = true
            f.coordinator.changeDraft("Афины"); f.control()
            val context = f.state.inputContext!!
            f.coordinator.submit(context); f.coordinator.submit(context); f.control()
            assertFalse(f.state.canSubmit)
            f.pump()
            val snapshot = f.state.session!!
            assertEquals(3, snapshot.history.moves.size); assertEquals(30L, snapshot.humanScore)
            assertEquals(1, f.factory.commands.count { it is EngineCommand.Submit })
            assertEquals(1, f.factory.commands.count { it is EngineCommand.MakeAiMove })
            f.coordinator.submit(context); f.pump(); assertSame(snapshot, f.state.session)
            f.submit("Афины") // wrong current first letter: accepted data must not change.
            assertSame(snapshot, f.state.session); assertTrue(f.state.problem is SessionProblem.Rejected)
        } finally { f.close() }
    }

    @Test fun fuzzyChoiceRetainsFullListAndOldChoiceCannotConfirm() = runTest {
        val f = Fixture(this)
        try {
            f.start(); f.submit("Анапо")
            assertTrue(f.state.canConfirm); assertTrue(f.state.canSubmit)
            val snapshot = f.state.session!!
            val choice = snapshot.pendingChoice!!
            assertEquals(2, choice.candidates.size)
            val old = f.state.inputContext!!
            f.coordinator.cancelChoice(old, choice.token); f.pump()
            f.coordinator.confirm(old, choice.token, choice.candidates.first().cityId); f.pump()
            assertEquals(GameStatus.HumanTurn, f.state.session!!.status)
            assertEquals(1, f.state.session!!.history.moves.size)
            f.submit("Афиныы")
            assertTrue(f.state.canConfirm); assertEquals(0L, f.state.session!!.humanScore)
            val fuzzy = f.state.session!!.pendingChoice!!
            f.coordinator.confirm(f.state.inputContext!!, fuzzy.token, fuzzy.candidates.first().cityId); f.pump()
            assertEquals(3, f.state.session!!.history.moves.size)
        } finally { f.close() }
    }

    @Test fun startFailureClosesRuntimeAndExplicitRetryCreatesOnlyOneSuccessfulStart() = runTest {
        val f = Fixture(this)
        try {
            f.factory.before = { if (it is EngineCommand.Start) throw IOException("start") }
            f.start(); assertNull(f.state.session); assertEquals(OperationPhase.Failed, f.state.operation)
            assertEquals(1, f.factory.closes)
            f.factory.before = {}
            f.coordinator.retryOperation(f.state.operationId!!); f.pump()
            assertEquals(2, f.factory.opens); assertEquals(1, f.state.session!!.history.moves.size)
        } finally { f.close() }
    }

    @Test fun failedAiRetriesOnlySameAiCommandAndRetainsHumanPoints() = runTest {
        val f = Fixture(this)
        try {
            f.start()
            f.factory.before = { if (it is EngineCommand.MakeAiMove) throw IOException("AI") }
            f.submit("Афины")
            assertEquals(OperationPhase.Failed, f.state.operation)
            assertEquals(2, f.state.session!!.history.moves.size); assertEquals(30L, f.state.session!!.humanScore)
            val first = f.factory.commands.last().header
            f.coordinator.requestExit(ExitTarget.CloseApp); f.control()
            assertFalse(f.state.exitRequest!!.ready)
            f.factory.before = {}
            f.coordinator.retryOperation(f.state.operationId!!); f.pump()
            assertEquals(first, f.factory.commands.last().header)
            assertEquals(3, f.state.session!!.history.moves.size); assertEquals(30L, f.state.session!!.humanScore)
            assertTrue(f.state.exitRequest!!.ready)
            assertEquals(1, f.factory.commands.count { it is EngineCommand.Submit })
        } finally { f.close() }
    }

    @Test fun exitWaitsForStartAndHumanThenAiAndCoalescesWithoutFinishing() = runTest {
        for (target in ExitTarget.entries) {
            val f = Fixture(this)
            try {
                f.control(); f.coordinator.start(f.state.menuContext); f.control()
                f.coordinator.requestExit(target); f.coordinator.requestExit(ExitTarget.CloseApp); f.control()
                assertFalse(f.state.exitRequest!!.ready)
                f.pump(); assertTrue(f.state.exitRequest!!.ready); assertEquals(target, f.state.exitRequest!!.target)
                val start = f.state.session
                f.coordinator.cancelExit(); f.control(); assertSame(start, f.state.session)
                f.coordinator.changeDraft("Афины"); f.control()
                f.coordinator.submit(f.state.inputContext!!); f.control()
                f.coordinator.requestExit(target); f.control(); f.pump()
                assertEquals(3, f.state.session!!.history.moves.size); assertTrue(f.state.exitRequest!!.ready)
                assertFalse(f.state.canSubmit)
                assertFalse(f.factory.commands.any { it is EngineCommand.Finish || it is EngineCommand.Surrender || it is EngineCommand.Abandon })
                val game = f.state.session
                f.coordinator.cancelExit(); f.control(); assertSame(game, f.state.session)
            } finally { f.close() }
        }
    }

    @Test fun victoryContinueAndFinishPreserveEnginePhasesAndDoNotMakeExtraAiMove() = runTest {
        val f = Fixture(this, Difficulty.Easy, threshold = true)
        try {
            f.start()
            repeat(17) { f.submit(f.factory.humanNames[it]) }
            assertTrue(f.state.canContinue); assertFalse(f.state.canSubmit)
            assertEquals(GameStatus.AwaitingFinishOrContinue, f.state.session!!.status)
            val victory = f.state.session!!.humanVictory
            val historySize = f.state.session!!.history.moves.size
            val aiCalls = f.factory.commands.count { it is EngineCommand.MakeAiMove }
            f.coordinator.requestExit(ExitTarget.Menu); f.control(); f.coordinator.cancelExit(); f.control()
            assertTrue(f.state.canContinue)
            f.coordinator.continueGame(f.state.inputContext!!); f.pump()
            assertEquals(historySize + 1, f.state.session!!.history.moves.size)
            assertEquals(aiCalls, f.factory.commands.count { it is EngineCommand.MakeAiMove })
            assertEquals(victory, f.state.session!!.humanVictory); assertTrue(f.state.canFinish)
            f.coordinator.finishGame(f.state.inputContext!!); f.pump()
            assertTrue(f.state.session!!.status is GameStatus.Finished)
            assertFalse(f.state.canStart); assertFalse(f.state.canSubmit)
            f.coordinator.requestExit(ExitTarget.CloseApp); f.control(); f.coordinator.cancelExit(); f.control()
            assertTrue(f.state.session!!.status is GameStatus.Finished)
        } finally { f.close() }
    }

    @Test fun delayedCommittedCompletionCannotOverwriteNewSessionAndClosesOnce() = runTest {
        val held = mutableListOf<() -> Unit>()
        var hold = true
        val f = Fixture(this, deliver = { if (hold) held.add(it) else it() })
        try {
            f.start(); assertNull(f.state.session) // engine committed, delivery held.
            f.coordinator.releaseSession(); f.pump()
            assertEquals(1, f.factory.closes)
            hold = false; f.start()
            val fresh = f.state.session
            held.forEach { it() }; f.control()
            assertSame(fresh, f.state.session); assertEquals(2, f.factory.opens)
        } finally { f.close() }
        assertEquals(2, f.factory.closes); assertEquals(1, f.worker.closes)
    }

    @Test fun parentCancellationAndReleaseBeforeWorkStillCleanupWithoutPublishing() = runTest {
        val f = Fixture(this)
        f.control(); f.coordinator.start(f.state.menuContext); f.control()
        f.coordinator.releaseSession(); f.control(); f.pump()
        assertEquals(0, f.factory.opens)
        f.start()
        val snapshot = f.state.session
        f.parent.cancel(); f.pump(); f.coordinator.close(); f.pump()
        assertSame(snapshot, f.state.session)
        assertEquals(1, f.factory.closes); assertEquals(1, f.worker.closes)
    }

    @Test fun openFailureAndSpontaneousCancellationRemainDistinctAndRetryable() = runTest {
        val f = Fixture(this)
        try {
            f.factory.failOpen = true; f.start()
            assertEquals(OperationPhase.Failed, f.state.operation); assertNull(f.state.session)
            f.factory.failOpen = false
            f.coordinator.retryOperation(f.state.operationId!!); f.pump()
            val before = f.state.session
            f.factory.before = { if (it is EngineCommand.Submit) throw CancellationException("cancel") }
            f.submit("Афины")
            assertEquals(OperationPhase.Cancelled, f.state.operation)
            assertNull(f.state.problem); assertSame(before, f.state.session)
            f.factory.before = {}
            f.coordinator.retryOperation(f.state.operationId!!); f.pump()
            assertEquals(30L, f.state.session!!.humanScore)
        } finally { f.close() }
    }

    @Test fun cancellationSignalAfterCommitDoesNotDiscardAppliedInCurrentGeneration() = runTest {
        val f = Fixture(this)
        try {
            f.start()
            f.factory.after = { command, cancellation -> if (command is EngineCommand.Submit) cancellation.cancel() }
            f.submit("Афины")
            assertEquals(OperationPhase.Idle, f.state.operation)
            assertEquals(30L, f.state.session!!.humanScore)
            assertEquals(3, f.state.session!!.history.moves.size)
        } finally { f.close() }
    }

    @Test fun closeDuringWorkerCallDoesNotPublishItsCommitAndCleanupIsQueuedAfterCall() = runTest {
        val f = Fixture(this)
        f.start()
        val before = f.state.session
        f.factory.before = { if (it is EngineCommand.Submit) f.coordinator.close() }
        f.coordinator.changeDraft("Афины"); f.control()
        f.coordinator.submit(f.state.inputContext!!); f.control(); f.pump()
        assertSame(before, f.state.session)
        assertEquals(1, f.factory.closes); assertEquals(1, f.worker.closes)
        f.close()
    }
}
