package com.example.citygame.session

import com.example.citygame.data.settings.*
import com.example.citygame.data.scores.*
import com.example.citygame.domain.ai.RandomSource
import com.example.citygame.domain.catalog.*
import com.example.citygame.domain.engine.*
import com.example.citygame.domain.model.*
import com.example.citygame.domain.search.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class GameInputTest {
    private class Worker : GameWorker {
        val queue = ArrayDeque<() -> Unit>()
        var closes = 0
        override fun execute(action: () -> Unit) { queue.addLast(action) }
        override fun close() { closes++ }
        fun next() = queue.removeFirst()()
    }
    private class Factory : GameRuntimeFactory {
        var startId = "start"
        var rankFailure = false
        var rankReads = 0
        var closes = 0
        var failCommand: (EngineCommand) -> Boolean = { false }
        var replay = false
        val commands = mutableListOf<EngineCommand>()
        val ranks = mutableMapOf("start" to 0.8, "one" to 0.6, "two" to 0.9, "reply" to 0.7, "alias" to 0.7, "n" to 0.7, "k" to 0.7)
        override fun open(settings: LastGameSettings, cancellation: OperationCancellation): GameRuntime {
            fun city(id: String, name: String, aliases: List<String> = emptyList()) = City(id, mapOf(GameLanguage.Russian to CityNames(name, aliases)))
            val cities = listOf(city("start", "Москва"), city("one", "Анапа"), city("two", "Анапа"),
                city("reply", "Афины"), city("alias", "Астрахань", listOf("Астрахан")), city("n", "Нью-Йорк"), city("k", "Казань"))
            val data = cities.map { AICandidate(it, CityGameplayData(it.id, settings.language, 1, ranks.getValue(it.id))) }
            val memory = InMemoryAICitiesStore(data, "fixture")
            val ai = object : AICitiesStore by memory {
                override fun visitCandidates(query: AICandidateQuery, consume: (AICandidate) -> Unit) {
                    memory.visitCandidates(query) { if (query.requiredFirstLetter != null || it.cityId == startId) consume(it) }
                }
            }
            val engine = GameEngine(InMemoryPlayerCitiesLookup(cities, "fixture"), memory, ai, RandomSource { 0.99 }, "rules", com.example.citygame.domain.language.GameLanguageProfiles.russian.copy(rulesVersion = "rules"))
            return object : GameRuntime {
                override val config = SessionConfig(settings.language, settings.difficulty, "rules", "fixture")
                override fun execute(command: EngineCommand, cancellation: OperationCancellation): EngineResult {
                    commands.add(command)
                    if (failCommand(command)) throw IOException("command fixture")
                    val result = engine.execute(command)
                    return if (replay) engine.execute(command) else result
                }
                override fun readGameplay(cityIds: List<String>, cancellation: OperationCancellation): List<CityGameplayData> {
                    rankReads++
                    if (rankFailure) throw IOException("rank fixture")
                    return cityIds.map { CityGameplayData(it, settings.language, 1, ranks.getValue(it)) }
                }
                override fun close() { closes++ }
            }
        }
    }
    private class Fixture(val test: TestScope, val factory: Factory = Factory(), deliver: ((() -> Unit) -> Unit) = { it() }) {
        val worker = Worker()
        val parent = SupervisorJob(test.coroutineContext[Job])
        val settings = object : LastGameSettingsRepository {
            override val settings = flowOf(LastGameSettings(Difficulty.Expert, GameLanguage.Russian))
            override suspend fun read() = LastGameSettings(Difficulty.Expert, GameLanguage.Russian)
            override suspend fun setDifficulty(difficulty: Difficulty): Unit = error("No settings writes")
            override suspend fun setLanguage(language: GameLanguage): Unit = error("No language writes")
        }
        val scores = object : HighScoresRepository {
            override val topTen = flowOf(emptyList<HighScore>())
            override suspend fun readTopTen() = emptyList<HighScore>()
            override suspend fun qualifies(score: Long): Boolean = error("No qualifies")
            override suspend fun save(playerName: String, score: Long): SaveScoreResult = error("No save")
        }
        var id = 0
        val coordinator = GameCoordinator(CoroutineScope(test.coroutineContext + parent), settings, scores, factory, worker, { "i-${++id}" }, deliver,
            aiReplyDelay = AiReplyDelay {})
        val state get() = coordinator.state.value
        fun tick() = test.testScheduler.runCurrent()
        fun pump() { repeat(100) { tick(); if (worker.queue.isEmpty()) return; worker.next() }; error("Work loop") }
        fun start() { tick(); coordinator.start(state.menuContext); pump() }
        fun submit(text: String) { coordinator.changeDraft(text); pump(); coordinator.submit(state.inputContext!!); pump() }
        fun close() { coordinator.close(); pump(); parent.cancel() }
    }

    @Test fun rankPolicyPreservesFullExactAndFuzzyOrderAndUnavailableLeader() = runTest {
        for (input in listOf("Анапа", "Анапо")) {
            val factory = Factory()
            val runtime = factory.open(LastGameSettings(Difficulty.Expert, GameLanguage.Russian), OperationCancellation())
            try {
                runtime.execute(EngineCommand.Start(CommandHeader("s", "s", 0), runtime.config), OperationCancellation())
                val result = runtime.execute(EngineCommand.Submit(CommandHeader("m", "s", 1), input), OperationCancellation())
                val choice = result.snapshot!!.pendingChoice!!
                val order = choice.candidates.map { it.cityId }
                val data = runtime.readGameplay(order, OperationCancellation())
                assertEquals("two", CandidatePolicy.choose(choice, data, GameLanguage.Russian).cityId)
                val equal = data.map { it.copy(familiarityRank = 0.8) }
                assertEquals(order.first(), CandidatePolicy.choose(choice, equal, GameLanguage.Russian).cityId)
                assertEquals(order, choice.candidates.map { it.cityId })
                try { CandidatePolicy.choose(choice, data.drop(1), GameLanguage.Russian); fail("Missing rank accepted") }
                catch (_: IllegalStateException) { }
            } finally { runtime.close() }
        }
        val f = Fixture(this, Factory().apply { startId = "two" })
        try { f.start(); f.submit("Анапа"); assertEquals(1, f.state.session!!.history.moves.size)
            assertTrue((f.state.game.message as GameMessage.Rejected).reason is EngineRejection.InvalidMove)
            assertEquals("two", (f.factory.commands.last() as EngineCommand.Confirm).cityId)
        } finally { f.close() }
    }

    @Test fun exactChoiceAutoConfirmsOnceAndRankFailureOnlyRetriesRead() = runTest {
        val f = Fixture(this)
        try {
            f.start(); f.factory.rankFailure = true; f.submit("Анапа")
            val choice = f.state.session!!.pendingChoice!!
            assertEquals(0L, f.state.session!!.humanScore); assertEquals(GameStep.Ranking, f.state.game.step)
            assertEquals(OperationPhase.Failed, f.state.operation)
            f.factory.rankFailure = false; f.coordinator.retryOperation(f.state.operationId!!); f.pump()
            assertEquals(2, f.factory.rankReads)
            assertEquals(1, f.factory.commands.count { it is EngineCommand.Submit })
            assertEquals(1, f.factory.commands.count { it is EngineCommand.Confirm })
            assertEquals("two", f.state.session!!.history.moves[1].cityId)
            assertEquals(3, f.state.session!!.history.moves.size)
            assertEquals(GameMessage.Praise, f.state.game.message); assertEquals("", f.state.draft)
            assertEquals(2, choice.candidates.size)
        } finally { f.close() }
    }

    @Test fun fuzzyTapOnlyFillsAndSeparateSubmitAcceptsWithFreshContext() = runTest {
        val f = Fixture(this)
        try {
            f.start(); f.submit("Анапо")
            val hint = f.state.game.hint!!
            assertEquals("two", hint.cityId); assertEquals(1, f.state.session!!.history.moves.size)
            f.coordinator.tapHint(hint); f.pump()
            assertEquals("Анапа", f.state.draft); assertNull(f.state.game.hint)
            assertEquals(GameStatus.HumanTurn, f.state.session!!.status)
            assertEquals(0, f.factory.commands.count { it is EngineCommand.Confirm })
            val context = f.state.inputContext!!
            f.coordinator.submit(context); f.coordinator.submit(context); f.pump()
            f.coordinator.submit(context); f.coordinator.tapHint(hint); f.pump()
            assertEquals(3, f.state.session!!.history.moves.size)
            assertEquals(1, f.factory.commands.count { it is EngineCommand.MakeAiMove })
            assertEquals("", f.state.draft)
        } finally { f.close() }
    }

    @Test fun cursorRequestsFollowOnlyAcceptedHintsAndRepeatedTargetHasNewId() = runTest {
        val f = Fixture(this)
        try {
            f.start(); f.submit("Анапо")
            val firstHint = f.state.game.hint!!
            f.coordinator.requestExit(ExitTarget.Menu); f.pump()
            f.coordinator.tapHint(firstHint); f.pump()
            assertNull(f.state.game.cursorRequest); assertEquals("Анапо", f.state.draft)
            f.coordinator.dismissCompletion(f.state.completion!!.id); f.pump()
            f.coordinator.tapHint(firstHint.copy(draftVersion = firstHint.draftVersion - 1)); f.pump()
            assertNull(f.state.game.cursorRequest)
            f.coordinator.tapHint(firstHint); f.pump()
            val first = f.state.game.cursorRequest!!
            assertEquals("Анапа", first.text); assertEquals(f.state.session!!.sessionId, first.sessionId)
            assertEquals(f.state.draftVersion, first.draftVersion)
            f.coordinator.tapHint(firstHint); f.pump()
            assertEquals(first, f.state.game.cursorRequest)
            f.submit("Анапо"); f.coordinator.tapHint(f.state.game.hint!!); f.pump()
            val second = f.state.game.cursorRequest!!
            assertEquals(first.text, second.text); assertTrue(second.id > first.id)
            assertEquals(1, f.state.session!!.history.moves.size)
            assertEquals(0, f.factory.commands.count { it is EngineCommand.Confirm })
        } finally { f.close() }
    }

    @Test fun autoConfirmFailureRetriesSameHeaderAndReplayDoesNotDuplicateAi() = runTest {
        val f = Fixture(this)
        try {
            f.start(); f.factory.replay = true
            f.factory.failCommand = { it is EngineCommand.Confirm }; f.submit("Анапа")
            assertEquals(GameStep.AutoConfirm, f.state.game.step)
            val header = f.factory.commands.last().header
            assertEquals(1, f.state.session!!.history.moves.size)
            f.factory.failCommand = { false }; f.coordinator.retryOperation(f.state.operationId!!); f.pump()
            assertEquals(listOf(header, header), f.factory.commands.filterIsInstance<EngineCommand.Confirm>().map { it.header })
            assertEquals(1, f.factory.rankReads); assertEquals(3, f.state.session!!.history.moves.size)
            assertEquals(1, f.factory.commands.count { it is EngineCommand.MakeAiMove })
        } finally { f.close() }
    }

    @Test fun delayedRankCompletionCannotPublishHintIntoNewGeneration() = runTest {
        var hold = false
        val delayed = mutableListOf<() -> Unit>()
        val f = Fixture(this, deliver = { if (hold) delayed.add(it) else it() })
        try {
            f.start(); f.coordinator.changeDraft("Анапо"); f.tick()
            f.coordinator.submit(f.state.inputContext!!); f.tick(); f.worker.next(); f.tick()
            assertEquals(GameStep.Ranking, f.state.game.step)
            hold = true; f.worker.next(); f.tick()
            f.coordinator.releaseSession(); f.pump()
            hold = false; f.start(); val fresh = f.state
            delayed.single()(); f.tick()
            assertSame(fresh, f.state); assertNull(f.state.game.hint)
            assertEquals(1, f.factory.closes)
        } finally { f.close() }
    }

    @Test fun unchangedTypoResubmitsButEditInvalidatesQueuedContinuationAndCancelRetry() = runTest {
        val f = Fixture(this)
        try {
            f.start(); f.submit("Анапо")
            f.coordinator.submit(f.state.inputContext!!); f.pump()
            assertNotNull(f.state.game.hint); assertEquals(1, f.state.session!!.history.moves.size)
            assertEquals(0, f.factory.commands.count { it is EngineCommand.Confirm })
            f.factory.failCommand = { it is EngineCommand.CancelChoice }
            f.coordinator.submit(f.state.inputContext!!); f.pump()
            assertEquals(OperationPhase.Failed, f.state.operation)
            f.coordinator.changeDraft("Астрахан"); f.tick()
            f.factory.failCommand = { false }
            f.coordinator.retryOperation(f.state.operationId!!); f.pump()
            assertEquals("Астрахан", f.state.draft); assertEquals(GameStatus.HumanTurn, f.state.session!!.status)
            assertEquals(2, f.factory.commands.count { it is EngineCommand.Submit })
            f.coordinator.submit(f.state.inputContext!!); f.pump()
            assertEquals("Астрахан", f.state.session!!.history.moves[1].playedName)
            assertEquals(7, f.state.session!!.history.moves[1].letterRange.startInclusive)
        } finally { f.close() }
    }

    @Test fun acceptedReplayPraiseAndAiOnlyRetryPreservePointsAndDraft() = runTest {
        val f = Fixture(this)
        try {
            f.start(); f.factory.replay = true; f.factory.failCommand = { it is EngineCommand.MakeAiMove }
            f.submit("Астрахан")
            val points = f.state.session!!.humanScore
            assertTrue(points > 0); assertEquals(2, f.state.session!!.history.moves.size)
            assertEquals(GameMessage.Praise, f.state.game.message); assertEquals("", f.state.draft)
            val header = f.factory.commands.last().header
            f.factory.failCommand = { false }; f.coordinator.retryOperation(f.state.operationId!!); f.pump()
            assertEquals(header, f.factory.commands.last().header)
            assertEquals(points, f.state.session!!.humanScore); assertEquals(3, f.state.session!!.history.moves.size)
            assertEquals(1, f.factory.commands.count { it is EngineCommand.Submit })
        } finally { f.close() }
    }

    @Test fun rejectionKindsAndClearDoNotChangeAcceptedHistory() = runTest {
        val f = Fixture(this)
        try {
            f.start(); val snapshot = f.state.session
            for (text in listOf("", "123", "а".repeat(101), "Абракадабра", "Казань", "Москва")) {
                f.submit(text); assertSame(snapshot, f.state.session); assertNotNull(f.state.game.message)
                assertEquals(text, f.state.draft)
            }
            f.submit("Анапо"); val old = f.state.game.hint!!
            f.coordinator.changeDraft(""); f.tick(); f.coordinator.changeDraft("Афины"); f.tick(); f.pump()
            f.coordinator.tapHint(old); f.pump()
            assertEquals("Афины", f.state.draft); assertNull(f.state.game.hint)
            assertEquals(1, f.state.session!!.history.moves.size)
        } finally { f.close() }
    }
}
