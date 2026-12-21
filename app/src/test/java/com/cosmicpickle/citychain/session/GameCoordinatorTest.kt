package com.cosmicpickle.citychain.session

import com.cosmicpickle.citychain.data.statistics.Milestones

import com.cosmicpickle.citychain.data.scores.*
import com.cosmicpickle.citychain.data.settings.*
import com.cosmicpickle.citychain.domain.ai.RandomSource
import com.cosmicpickle.citychain.domain.catalog.*
import com.cosmicpickle.citychain.domain.engine.*
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.search.InMemoryPlayerCitiesLookup
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class GameCoordinatorTest {
    private class Settings(mode: Difficulty) : LastGameSettingsRepository {
        val values = MutableStateFlow(Result.success(LastGameSettings(mode, GameLanguage.Russian)))
        var custom: Flow<LastGameSettings>? = null
        override val settings get() = custom ?: values.map { it.getOrThrow() }
        override suspend fun read() = settings.first()
        override suspend fun setDifficulty(difficulty: Difficulty): Unit = error("Read-only boundary")
        override suspend fun setLanguage(language: GameLanguage): Unit = error("Read-only boundary")
    }
    private class Scores : HighScoresRepository {
        val saves = mutableListOf<HighScore>()
        var result: SaveScoreResult = SaveScoreResult.Saved
        var failure: Exception? = null
        var pause: CompletableDeferred<Unit>? = null
        val values = MutableStateFlow(Result.success(emptyList<HighScore>()))
        override val personalTopTen = flowOf(emptyList<HighScore>())
        override val topTen = values.map { it.getOrThrow() }
        override suspend fun readTopTen() = topTen.first()
        override suspend fun qualifies(score: Long): Boolean = error("No eligibility in stage 10")
        override suspend fun save(playerName: String, score: Long): SaveScoreResult {
            saves.add(HighScore(playerName, score)); pause?.await(); failure?.let { throw it }; return result
        }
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
        var hintCostPoints = 0
        var replaySubmit = false
        var closeFailure: Exception? = null
        var closeAttempts = 0
        var before: (EngineCommand) -> Unit = {}
        var after: (EngineCommand, OperationCancellation) -> Unit = { _, _ -> }
        var inside = false
        val commands = mutableListOf<EngineCommand>()
        val humanNames = (0..20).map { "А${('б'.code + it).toChar()}ва" }

        override fun open(settings: LastGameSettings, cancellation: OperationCancellation): GameRuntime {
            opens++
            cancellation.throwIfCancelled()
            if (failOpen) throw IOException("open")
            fun city(id: String, name: String) = City(id, mapOf(GameLanguage.Russian to CityNames(name)), "RU")
            val cities = if (threshold) listOf(city("app-start", "Аба")) +
                (0..25).map { city("app-$it", "А${('б'.code + it).toChar()}ба") } +
                humanNames.mapIndexed { index, name -> city("human-$index", name) }
            else listOf(city("app-start", "Москва"), city("af", "Афины"), city("app-n", "Нью-Йорк"),
                city("k", "Казань"), city("one", "Анапа"), city("two", "Анапа"))
            val candidates = cities.map {
                val human = threshold && it.id.startsWith("human")
                AICandidate(it, CityGameplayData(it.id, GameLanguage.Russian, if (human) 3 else 1, if (human) 0.0 else 0.8))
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
            // Two ordinary moves reach the Easy target in the short completion fixture.
            val targets = if (threshold) testScoreTargets else com.cosmicpickle.citychain.domain.scoring.ScoreTargets(60, 5000, 16500)
            val engine = GameEngine(targets, InMemoryPlayerCitiesLookup(cities, "fixture"), memory, ai, RandomSource { 0.99999 }, "rules", com.cosmicpickle.citychain.domain.language.GameLanguageProfiles.russian.copy(rulesVersion = "rules"))
            return object : GameRuntime {
                override fun restore(saved: SessionCheckpoint, cancellation: OperationCancellation) = engine.restore(saved)
                override val config = SessionConfig(settings.language, settings.difficulty, "rules", "fixture",
                    hintCostPoints = hintCostPoints)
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
                override fun close() { check(!inside); closeAttempts++; closeFailure?.let { throw it }; closes++ }
            }
        }
    }
    private class Fixture(val test: TestScope, mode: Difficulty = Difficulty.Hard, threshold: Boolean = false,
        deliver: ((() -> Unit) -> Unit) = { it() }, languages: List<GameLanguage> = listOf(GameLanguage.Russian),
        aiDelay: AiReplyDelay = AiReplyDelay {}) {
        val settings = Settings(mode)
        val scores = Scores()
        val worker = ManualWorker()
        val factory = RuntimeFactory(threshold)
        var id = 0
        val parent = SupervisorJob(test.coroutineContext[Job])
        var now = 0L
        val recorded = mutableListOf<Milestones>()
        val lengths = mutableListOf<Int>()
        val contributions = mutableListOf<Map<String, Int>>()
        var failStatistics = false
        val statistics = object : com.cosmicpickle.citychain.data.statistics.ChainStatistics {
            override fun history() = flowOf(lengths.toList())
            override val countries = flowOf(emptyMap<String, Long>())
            override val milestones = flowOf(Milestones())
            override suspend fun append(sessionId: String, length: Int, countries: Map<String, Int>, records: Milestones) {
                if (failStatistics) throw IOException()
                contributions.add(countries)
                recorded.add(records)
                lengths.add(length)
            }
        }
        val coordinator = GameCoordinator(CoroutineScope(test.coroutineContext + parent), settings, scores, factory,
            worker, { "id-${++id}" }, deliver, StandardTestDispatcher(test.testScheduler), languages, aiDelay, nanoTime = { now }, statistics = statistics,
            // Android ICU is exercised by HighScoresStorageTest. Supply the session fixtures here.
            prepareNickname = { draft, _ ->
                val name = java.text.Normalizer.normalize(draft.trim(), java.text.Normalizer.Form.NFC)
                name to if (name.isEmpty()) ScoreInputIssue.EmptyName else null
            })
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

    private class Checkpoints : androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences> {
        override val data = MutableStateFlow(androidx.datastore.preferences.core.emptyPreferences())
        var writesBeforeFailure = -1
        override suspend fun updateData(transform: suspend (androidx.datastore.preferences.core.Preferences) ->
            androidx.datastore.preferences.core.Preferences): androidx.datastore.preferences.core.Preferences {
            if (writesBeforeFailure >= 0 && writesBeforeFailure-- == 0) throw IOException("checkpoint unavailable")
            return transform(data.value).also { data.value = it }
        }
    }

    @Test fun savedBeforeAiAndRetriedWithoutResubmittingOrLosingWinDecision() = runTest {
        val disk = Checkpoints()
        val store = SavedPartyStore(disk)
        val f = Fixture(this, Difficulty.Easy, aiDelay = AiReplyDelay { delay(1000) })
        try {
            f.coordinator.attachSavedGames(store)
            f.start()
            disk.writesBeforeFailure = 1
            f.submit("Афины")
            assertEquals(OperationPhase.Failed, f.state.operation)
            assertEquals(1, store.read().party!!.engine.moves.size)
            f.coordinator.retryOperation(f.state.operationId!!)
            f.pump()
            assertEquals(GameStatus.AppTurn, store.read().party!!.engine.status)
            val score = f.state.session!!.humanScore
            f.coordinator.pauseGame(); f.pump()
            testScheduler.advanceTimeBy(2000); f.pump()
            assertTrue(f.state.paused)
            assertEquals(0, f.factory.commands.count { it is EngineCommand.MakeAiMove })
            f.coordinator.resumeGame(); f.coordinator.resumeGame(); f.pump()
            testScheduler.advanceTimeBy(1000); f.pump()
            assertEquals(score, f.state.session!!.humanScore)
            assertEquals(1, f.factory.commands.count { it is EngineCommand.Submit })
            assertEquals(1, f.factory.commands.count { it is EngineCommand.MakeAiMove })
            f.submit("Казань")
            f.coordinator.pauseGame(); f.pump()
            f.coordinator.resumeGame(); f.pump()
            testScheduler.advanceTimeBy(1000); f.pump()
            assertEquals(CompletionKind.LevelWin, f.state.completion?.kind)
        } finally { f.close() }
    }

    @Test fun restoredMenuShowsAcceptedSpellingInSavedLanguage() = runTest {
        val disk = SavedPartyStore(Checkpoints())
        val original = Fixture(this)
        try {
            original.coordinator.attachSavedGames(disk)
            original.start()
            original.coordinator.pauseGame(); original.pump()
            val entry = disk.read()
            val party = requireNotNull(entry.party)
            val snapshot = party.engine
            val move = snapshot.moves.single().copy(spelling = "Moskva")
            disk.replace(entry.version, party.copy(engine = snapshot.copy(
                config = snapshot.config.copy(language = GameLanguage.English), moves = listOf(move))))
        } finally { original.close() }
        val fresh = Fixture(this)
        try {
            fresh.coordinator.attachSavedGames(disk); fresh.pump()
            assertEquals(GameLanguage.Russian, fresh.state.displayedSettings!!.language)
            assertEquals("EN - Moskva", fresh.state.savedGameSummary?.subtitle)
        } finally { fresh.close() }
    }

    @Test fun interruptionDuringOpeningRestoresExactlyOneFirstCity() = runTest {
        val disk = SavedPartyStore(Checkpoints())
        val f = Fixture(this)
        try {
            f.factory.hintCostPoints = 500
            f.coordinator.attachSavedGames(disk); f.control()
            f.coordinator.start(f.state.menuContext); f.control()
            f.worker.next(); f.control()
            val opening = disk.read().party!!
            assertTrue(opening.engine.moves.isEmpty())
            assertEquals(500, opening.engine.config.hintCostPoints)
            f.coordinator.background(); f.pump()
            assertEquals(SessionRoute.Menu, f.state.route)
            assertTrue(f.state.hasSavedGame)
            assertNull(f.state.savedGameSummary?.subtitle)
            f.factory.hintCostPoints = 200
            f.coordinator.setForeground(true)
            f.coordinator.resumeGame(); f.pump()
            assertEquals(opening.engine.sessionId, f.state.session!!.sessionId)
            assertEquals(1, f.state.session!!.history.moves.size)
            assertEquals(1, f.factory.commands.count { it is EngineCommand.Start })
            assertEquals(200, f.state.session!!.config.hintCostPoints)
            assertEquals(200, disk.read().party!!.engine.config.hintCostPoints)
        } finally { f.close() }
    }

    @Test fun resumeUsesNewHintPriceAndKeepsPreviousPurchase() = runTest {
        val disk = SavedPartyStore(Checkpoints())
        val original = Fixture(this, threshold = true)
        val previous = try {
            original.factory.hintCostPoints = 500
            original.coordinator.attachSavedGames(disk)
            original.start()
            original.submit(original.factory.humanNames.first())
            original.coordinator.requestCityHint(original.state.inputContext!!)
            original.pump()
            requireNotNull(disk.read().party)
        } finally { original.close() }
        val previousHint = requireNotNull(previous.engine.hint)
        val oldCheckpoint = previous.engine.copy(
            // Give the saved player enough points to exercise both full prices.
            moves = previous.engine.moves.map { if (it.player == Player.Human) it.copy(points = 1200) else it },
            hintSpend = 500,
        )
        disk.replace(disk.read().version, previous.copy(engine = oldCheckpoint))

        val fresh = Fixture(this, threshold = true)
        try {
            fresh.factory.hintCostPoints = 200
            fresh.coordinator.attachSavedGames(disk); fresh.pump()
            fresh.coordinator.resumeGame(); fresh.pump()
            val restored = requireNotNull(fresh.state.session)
            assertEquals(200, restored.config.hintCostPoints)
            assertEquals(oldCheckpoint.revision, restored.revision)
            assertEquals(700L, restored.humanScore)
            assertEquals(previousHint, restored.paidHint)
            assertEquals(oldCheckpoint.copy(config = oldCheckpoint.config.copy(hintCostPoints = 200)),
                disk.read().party!!.engine)

            fresh.coordinator.requestCityHint(fresh.state.inputContext!!); fresh.pump()
            assertEquals(previousHint.name, fresh.state.draft)
            assertEquals(500L, fresh.state.session!!.hintSpend)
            fresh.submit(previousHint.name)
            fresh.coordinator.requestCityHint(fresh.state.inputContext!!); fresh.pump()
            assertNotNull(fresh.state.session!!.paidHint)
            assertEquals(700L, fresh.state.session!!.hintSpend)
            assertEquals(500L, fresh.state.session!!.humanScore)
        } finally { fresh.close() }
    }

    @Test fun ignoreOldAiResultAndRetainOriginalOnFailedReplacement() = runTest {
        var late: (() -> Unit)? = null
        var hold = false
        val f = Fixture(this, deliver = { if (hold) late = it else it() })
        try {
            f.coordinator.attachSavedGames(SavedPartyStore(Checkpoints()))
            f.start()
            f.coordinator.changeDraft("Афины"); f.control()
            f.coordinator.submit(f.state.inputContext!!); f.control()
            f.worker.next(); f.control()
            hold = true
            f.worker.next()
            f.coordinator.pauseGame(); f.pump()
            f.coordinator.requestExit(); f.pump()
            val sessionId = f.factory.commands.first().header.sessionId
            f.coordinator.start(f.state.menuContext); f.control()
            f.factory.failOpen = true
            hold = false
            f.coordinator.start(f.state.menuContext, replace = true); f.pump()
            assertTrue(f.state.hasSavedGame)
            f.factory.failOpen = false
            f.coordinator.resumeGame(); f.pump()
            late!!(); f.pump()
            assertEquals(sessionId, f.state.session!!.sessionId)
            assertEquals(3, f.state.session!!.history.moves.size)
            assertTrue(f.lengths.isEmpty())
        } finally { f.close() }
    }

    @Test fun backgroundKeepsCorrectionSelectionAndActiveTimeAcrossFreshOwner() = runTest {
        val disk = SavedPartyStore(Checkpoints())
        val first = Fixture(this)
        try {
            first.coordinator.attachSavedGames(disk)
            first.start()
            first.submit("Афины")
            first.now += 400_000_000L
            first.submit("Казаньь")
            first.coordinator.editorPosition(1, 3, true)
            first.coordinator.background()
            first.pump()
            val stored = disk.read().party!!
            assertNotNull(stored.correctedId)
            assertEquals(400_000_000L, stored.answerNanos)
            val resumed = Fixture(this)
            try {
                resumed.now = 900_000_000_000L
                resumed.coordinator.attachSavedGames(disk)
                resumed.pump()
                assertEquals(SessionRoute.Menu, resumed.state.route)
                resumed.coordinator.resumeGame(); resumed.pump()
                assertEquals(first.state.draft, resumed.state.draft)
                assertEquals(first.state.game.hint?.cityId, resumed.state.game.hint?.cityId)
                val editor = resumed.state.resumeEditor!!
                assertEquals(1, editor.start)
                assertEquals(3, editor.end)
                assertTrue(editor.openIme)
                assertEquals(stored.boosterUnits, resumed.state.booster!!.remaining(resumed.now).units)
                resumed.coordinator.pauseGame(); resumed.pump()
                assertEquals(stored.answerNanos, disk.read().party!!.answerNanos)
            } finally { resumed.close() }
        } finally { first.close() }
    }

    @Test fun correctionUsesFinalChoiceTimeAndNeverChargesAnError() = runTest {
        val f = Fixture(this)
        try {
            f.start()
            f.submit("Афины")
            val first = f.state.session!!.humanScore
            f.submit("Казаньь")
            val choice = requireNotNull(f.state.session!!.pendingChoice)
            assertEquals(2, f.state.booster!!.level(f.now))
            f.now += 11_000_000_000L
            f.coordinator.confirm(f.state.inputContext!!, choice.token, choice.candidates.first().cityId)
            f.pump()
            assertEquals(1, f.factory.commands.filterIsInstance<EngineCommand.Confirm>().last().multiplier)
            assertEquals(first * 2, f.state.session!!.humanScore)
            assertEquals(f.state.session!!.history.moves.size, f.state.session!!.completedChainLength)
            assertEquals(112, f.state.booster!!.value(f.now))
        } finally { f.close() }
    }

    @Test fun dismissingHistoryQuestionDuringAiTurnDoesNotStartBooster() = runTest {
        val f = Fixture(this, aiDelay = AiReplyDelay { delay(1000) })
        try {
            f.start()
            f.submit("Афины")
            assertEquals(GameStep.WaitingForAi, f.state.game.step)
            val links = f.coordinator.historyLinks
            links.select("https://www.geonames.org/123/")
            f.control()
            links.dismiss(requireNotNull(links.request.value).id)
            f.control()
            val before = f.state.booster!!.value(f.now)
            f.now += 10_000_000_000L
            assertEquals(before, f.state.booster!!.value(f.now))
            testScheduler.advanceTimeBy(1000)
            f.pump()
            assertTrue(f.state.canSubmit)
            assertEquals(before, f.state.booster!!.value(f.now))
        } finally { f.close() }
    }

    @Test fun historyQuestionFreezesBoosterUntilLastPauseEnds() = runTest {
        val f = Fixture(this)
        try {
            f.start()
            f.submit("Афины")
            val links = f.coordinator.historyLinks
            val before = f.state.booster!!.value(f.now)
            links.select("https://www.geonames.org/123/")
            f.control()
            val question = requireNotNull(links.request.value)
            f.now += 30_000_000_000L
            assertEquals(before, f.state.booster!!.value(f.now))
            f.coordinator.setForeground(false)
            links.dismiss(question.id)
            f.control()
            f.now += 30_000_000_000L
            assertEquals(before, f.state.booster!!.value(f.now))
            f.coordinator.setForeground(true)
            f.control()
            assertTrue(f.state.booster!!.value(f.now + 1_000_000_000L) < before)
        } finally { f.close() }
    }

    @Test fun boosterUsesPressTimeAcrossValidationAndOverlappingPauses() = runTest {
        val f = Fixture(this, threshold = true)
        val second = 1_000_000_000L
        try {
            f.start()
            f.submit(f.factory.humanNames[0])
            f.now = 3 * second
            f.coordinator.requestExit(); f.control()
            f.coordinator.setForeground(false); f.control()
            f.now += 40 * second
            f.coordinator.cancelExit(); f.control()
            f.now += 40 * second
            f.coordinator.setForeground(true); f.control()
            f.now += 4 * second
            assertEquals(50, f.state.booster!!.value(f.now))
            f.coordinator.changeDraft(f.factory.humanNames[1]); f.control()
            f.coordinator.submit(f.state.inputContext!!)
            f.now += 30 * second
            f.pump()
            assertEquals(300L, f.state.session!!.humanScore)
            assertEquals(120, f.state.booster!!.value(f.now))
            f.submit("Не существует")
            assertEquals(120, f.state.booster!!.value(f.now))
            f.coordinator.requestCityHint(f.state.inputContext!!); f.pump()
            assertEquals(70, f.state.booster!!.value(f.now))
            f.coordinator.requestCityHint(f.state.inputContext!!); f.pump()
            assertEquals(70, f.state.booster!!.value(f.now))
            f.submit(f.state.draft)
            assertEquals(300L, f.state.session!!.humanScore)
            assertEquals(70, f.state.booster!!.value(f.now))
        } finally { f.close() }
    }

    @Test fun acceptedMovesPublishBeforeOneDelayIncludingAutoConfirmAndFuzzyConfirm() = runTest {
        for (millis in listOf(1000L, 2000L)) {
            for (input in listOf("Афины", "Анапа", "Афиныы")) {
                var waits = 0
                val deliveries = mutableListOf<() -> Unit>()
                val f = Fixture(this, deliver = { deliveries.add(it); it() },
                    aiDelay = AiReplyDelay { waits++; delay(millis) })
                try {
                    f.start()
                    assertEquals(0, waits)
                    val host = Any()
                    f.coordinator.startScoreGainHost(host, f.state.session!!.sessionId); f.control()
                    f.coordinator.changeDraft(input); f.control()
                    val context = f.state.inputContext!!
                    f.coordinator.submit(context); f.coordinator.submit(context); f.pump()
                    if (input == "Афиныы") {
                        assertEquals(0, waits) // A fuzzy hint alone is not a move.
                        val choice = f.state.session!!.pendingChoice!!
                        f.coordinator.confirm(f.state.inputContext!!, choice.token, choice.candidates.first().cityId)
                        f.pump()
                    }
                    assertEquals(1, waits)
                    assertEquals(GameStep.WaitingForAi, f.state.game.step)
                    assertEquals(OperationPhase.Executing, f.state.operation)
                    assertEquals(2, f.state.session!!.history.moves.size)
                    val score = f.state.session!!.humanScore
                    assertTrue(score > 0)
                    assertEquals(score, f.state.scoreGains.single().points)
                    assertFalse(f.state.canEdit); assertFalse(f.state.canSubmit)
                    assertTrue(f.state.awaitingAiReply)
                    assertEquals('а', f.state.game.lastPlayerLetter)
                    assertEquals('а', f.state.playerInputLetter)
                    assertTrue(f.worker.tasks.isEmpty())
                    assertFalse(f.factory.commands.any { it is EngineCommand.MakeAiMove })
                    // Duplicate the acceptance delivery while a different work is reserved.
                    deliveries.last().invoke()
                    f.coordinator.submit(context); f.pump()
                    assertEquals(1, waits)
                    testScheduler.advanceTimeBy(millis - 1); f.pump()
                    assertEquals(GameStep.WaitingForAi, f.state.game.step)
                    testScheduler.advanceTimeBy(1); f.pump()
                    assertEquals(1, f.factory.commands.count { it is EngineCommand.MakeAiMove })
                    assertEquals(score, f.state.session!!.humanScore)
                    assertEquals(OperationPhase.Idle, f.state.operation)
                    assertFalse(f.state.awaitingAiReply)
                    assertEquals(f.state.session!!.requiredFirstLetter, f.state.playerInputLetter)
                    testScheduler.advanceTimeBy(2000); f.pump()
                    assertEquals(1, waits)
                    assertEquals(1, f.factory.commands.count { it is EngineCommand.MakeAiMove })
                } finally { f.close() }
            }
        }
    }

    @Test fun playerLetterStaysFrozenWhileAiCommandExecutes() = runTest {
        val f = Fixture(this, aiDelay = AiReplyDelay { delay(1000) })
        try {
            f.start(); f.submit("Афины")
            assertEquals('н', f.state.session!!.requiredFirstLetter)
            assertEquals('а', f.state.playerInputLetter)
            testScheduler.advanceTimeBy(1000); f.control()
            assertEquals(1, f.worker.tasks.size)
            assertTrue(f.state.awaitingAiReply)
            assertEquals('а', f.state.playerInputLetter)
            f.coordinator.changeDraft("Новый"); f.coordinator.submit(f.state.inputContext!!); f.control()
            assertEquals("", f.state.draft)
            f.pump()
            assertTrue(f.state.canEdit)
            assertEquals('к', f.state.playerInputLetter)
            assertEquals(1, f.factory.commands.count { it is EngineCommand.MakeAiMove })
        } finally { f.close() }
    }

    @Test fun invalidInputAndUnconfirmedHintDoNotStartTimers() = runTest {
        var waits = 0
        val f = Fixture(this, aiDelay = AiReplyDelay { waits++; delay(1000) })
        try {
            f.start(); f.submit("Не существует")
            assertTrue(f.state.problem is SessionProblem.Rejected)
            f.submit("Афиныы")
            assertNotNull(f.state.game.hint)
            testScheduler.advanceTimeBy(3000); f.pump()
            assertEquals(0, waits)
            assertEquals(1, f.state.session!!.history.moves.size)
        } finally { f.close() }
    }

    @Test fun waitingIsCancelledByReleaseOrOwnerCloseWithoutHoldingWorker() = runTest {
        for (release in listOf(true, false)) {
            var cancelled = 0
            val f = Fixture(this, aiDelay = AiReplyDelay {
                try { delay(2000) } finally { if (!currentCoroutineContext().isActive) cancelled++ }
            })
            try {
                f.start(); f.submit("Афины")
                assertEquals(GameStep.WaitingForAi, f.state.game.step)
                if (release) f.coordinator.releaseSession() else f.parent.cancel()
                f.pump()
                assertEquals(1, cancelled)
                assertEquals(1, f.factory.closes) // Cleanup did not wait for the deadline.
                if (release) f.start()
                if (release) assertNull(f.state.game.lastPlayerLetter)
                val fresh = f.state.session
                testScheduler.advanceTimeBy(3000); f.pump()
                assertSame(fresh, f.state.session)
                assertFalse(f.factory.commands.any { it is EngineCommand.MakeAiMove })
            } finally { f.close() }
        }
    }

    @Test fun queuedTimerCallbackCannotLaunchAfterReleaseAndNewSession() = runTest {
        lateinit var f: Fixture
        f = Fixture(this, aiDelay = AiReplyDelay {
            delay(1000)
            // The actor receives release before the timer's already completed continuation.
            f.coordinator.releaseSession()
        })
        try {
            f.start(); f.submit("Афины")
            testScheduler.advanceTimeBy(1000); f.pump()
            assertEquals(SessionRoute.Menu, f.state.route)
            assertEquals(1, f.factory.closes)
            f.start()
            val fresh = f.state.session
            testScheduler.advanceTimeBy(3000); f.pump()
            assertSame(fresh, f.state.session)
            assertEquals(1, fresh!!.history.moves.size)
            assertFalse(f.factory.commands.any { it is EngineCommand.MakeAiMove })
        } finally { f.close() }
    }

    @Test fun exitDuringWaitStaysResponsiveAndRetryDoesNotWaitAgain() = runTest {
        for (cancelExit in listOf(false, true)) {
            var waits = 0
            val f = Fixture(this, aiDelay = AiReplyDelay { waits++; delay(2000) })
            try {
                f.start()
                f.factory.before = { if (it is EngineCommand.MakeAiMove) throw IOException("AI") }
                f.submit("Афины")
                f.coordinator.requestExit(); f.control()
                assertFalse(f.state.exitRequest!!.ready)
                assertNull(f.state.completion)
                if (cancelExit) {
                    f.coordinator.cancelExit(); f.control()
                    assertNull(f.state.exitRequest)
                }
                testScheduler.advanceTimeBy(1999); f.pump()
                assertEquals(GameStep.WaitingForAi, f.state.game.step)
                testScheduler.advanceTimeBy(1); f.pump()
                assertEquals(OperationPhase.Failed, f.state.operation)
                assertTrue(f.state.awaitingAiReply)
                assertEquals('а', f.state.playerInputLetter)
                val command = f.factory.commands.last()
                val score = f.state.session!!.humanScore
                f.factory.before = {}
                f.coordinator.retryOperation(f.state.operationId!!); f.pump()
                assertEquals(command, f.factory.commands.last())
                assertEquals(1, waits)
                assertEquals(score, f.state.session!!.humanScore)
                assertEquals(3, f.state.session!!.history.moves.size)
                if (cancelExit) assertNull(f.state.completion)
                else {
                    assertTrue(f.state.exitRequest!!.ready)
                }
            } finally { f.close() }
        }
    }

    @Test fun scoreVictoryAndExhaustionWaitButContinueDoesNot() = runTest {
        for (mode in listOf(Difficulty.Easy, Difficulty.Hard)) {
            var waits = 0
            val f = Fixture(this, mode, aiDelay = AiReplyDelay { waits++; delay(1000) })
            try {
                f.start()
                f.submit("Афины"); testScheduler.advanceTimeBy(1000); f.pump()
                f.submit("Казань")
                assertEquals(GameStep.WaitingForAi, f.state.game.step)
                assertNull(f.state.completion)
                testScheduler.advanceTimeBy(1000); f.pump()
                assertEquals(2, waits)
                if (mode == Difficulty.Easy) {
                    assertEquals(CompletionKind.LevelWin, f.state.completion!!.kind)
                    f.coordinator.continueGame(f.state.inputContext!!); f.pump()
                    assertEquals(2, waits)
                    assertTrue(f.factory.commands.last() is EngineCommand.Continue)
                }
                assertEquals(CompletionKind.FullWin, f.state.completion!!.kind)
            } finally { f.close() }
        }
    }

    @Test fun replacingStateSubscriberWithSameOwnerDoesNotRestartWait() = runTest {
        var waits = 0
        val f = Fixture(this, aiDelay = AiReplyDelay { waits++; delay(2000) })
        var subscription: Job? = null
        try {
            f.start(); f.submit("Афины")
            val operationId = f.state.operationId
            subscription = launch { f.coordinator.state.collect {} }; f.control()
            testScheduler.advanceTimeBy(1000)
            subscription.cancel()
            subscription = launch { f.coordinator.state.collect {} }; f.control()
            assertEquals(operationId, f.state.operationId)
            assertEquals('а', f.state.playerInputLetter)
            testScheduler.advanceTimeBy(1000); f.pump()
            assertEquals(1, waits)
            assertEquals(1, f.factory.commands.count { it is EngineCommand.MakeAiMove })
        } finally { subscription?.cancel(); f.close() }
    }

    @Test fun scoreGainQueueKeepsBurstsClaimsOnceAndDropsHiddenHostAwards() = runTest {
        val f = Fixture(this, threshold = true)
        try {
            f.start()
            assertTrue(f.state.scoreGains.isEmpty())
            val host = Any()
            f.coordinator.startScoreGainHost(host, f.state.session!!.sessionId); f.control()
            f.factory.replaySubmit = true // AlreadyApplied can deliver a previously unseen accepted move.
            f.factory.humanNames.take(3).forEach(f::submit)
            val gains = f.state.scoreGains
            assertEquals(3, gains.size)
            assertEquals(3, gains.map { it.id }.distinct().size)
            assertTrue(gains.all { it.points > 0 })
            assertEquals(listOf(100L, 200L, 300L), gains.map { it.points })
            assertEquals(listOf(0L, 100L, 300L), gains.map { it.before })
            assertEquals(listOf(100L, 300L, 600L), gains.map { it.after })
            assertEquals(f.state.session!!.humanScore, gains.sumOf { it.points })
            val receipt = async { f.coordinator.claimScoreGains(host) }; f.control()
            assertEquals(gains, receipt.await())
            val duplicate = async { f.coordinator.claimScoreGains(host) }; f.control()
            assertTrue(duplicate.await().isEmpty())
            f.submit("Не существует")
            assertTrue(f.state.scoreGains.isEmpty())
            f.coordinator.stopScoreGainHost(host); f.control()
            f.submit(f.factory.humanNames[3])
            assertTrue(f.state.scoreGains.isEmpty())
            val restored = Any()
            f.coordinator.startScoreGainHost(restored, f.state.session!!.sessionId); f.control()
            val stale = async { f.coordinator.claimScoreGains(host) }; f.control()
            assertTrue(stale.await().isEmpty())
            f.submit(f.factory.humanNames[4])
            assertEquals(1, f.state.scoreGains.size)
            f.coordinator.requestExit(); f.pump()
            assertTrue(f.state.scoreGains.isEmpty())
        } finally { f.close() }
    }

    @Test fun scoreGainsIgnoreBaselineSameSnapshotAiAndZeroAndPreserveLongPoints() = runTest {
        val f = Fixture(this)
        try {
            f.start()
            val baseline = f.state.session!!
            val appMove = baseline.history.moves.single()
            val humanCity = City("human", mapOf(GameLanguage.Russian to CityNames("Аба")))
            val human = Move(Player.Human, humanCity, GameLanguage.Russian, 'а', LetterRange(2, 3), 0)
            assertTrue(newScoreGains(null, baseline).isEmpty())
            assertTrue(newScoreGains(baseline, baseline).isEmpty())
            val zero = baseline.withAcceptedHistory(listOf(appMove, human))
            assertTrue(newScoreGains(baseline, zero).isEmpty())
            val full = baseline.withAcceptedHistory(listOf(appMove, human.copy(points = Long.MAX_VALUE)))
            assertEquals(Long.MAX_VALUE, newScoreGains(baseline, full).single().points)
            assertTrue(newScoreGains(full, full).isEmpty())
        } finally { f.close() }
    }

    @Test fun lateLanguageSelectorEventCannotChangeLiveSessionOrWritePreferences() = runTest {
        val f=Fixture(this,languages=listOf(GameLanguage.Russian,GameLanguage.English))
        try {
            f.start()
            val session=f.state.session
            val selected=f.state.selectedSettings
            f.coordinator.changeLanguage(1,f.state.menuContext);f.pump()
            assertSame(session,f.state.session);assertEquals(selected,f.state.selectedSettings)
            assertEquals(SettingsChange.Idle,f.state.settingsChange)
            assertEquals(GameLanguage.Russian,f.settings.read().language)
            f.coordinator.requestExit();f.pump()
            f.coordinator.changeLanguage(1,f.state.menuContext);f.pump()
            assertEquals(GameLanguage.Russian,f.state.session!!.config.language)
            assertEquals(selected,f.state.selectedSettings)
        } finally { f.close() }
    }

    private fun Fixture.reach(kind: CompletionKind) {
        start()
        if (kind == CompletionKind.Exit) { coordinator.requestExit(); pump() }
        else { submit("Афины"); submit("Казань") }
        assertEquals(kind, state.completion!!.kind)
    }

    @Test fun fastestCountsErrorsButExcludesBackgroundAndValidationLatency() = runTest {
        val f = Fixture(this)
        try {
            f.start()
            f.now = 2_000_000_000
            f.submit("Нетгорода")
            f.coordinator.setForeground(false)
            f.pump()
            f.now += 10_000_000_000
            f.coordinator.setForeground(true)
            f.pump()
            f.now += 3_240_000_000
            f.factory.replaySubmit = true
            f.factory.before = { f.now += 1_000_000_000 }
            f.submit("Афины")
            f.coordinator.requestExit()
            f.pump()
            f.coordinator.confirmCompletion(f.state.completion!!.id)
            f.pump()
            val records = f.recorded.single()
            assertEquals(5_240_000_000L, records.fastestNanos)
            assertEquals("Афины", records.name!!.spelling)
            assertEquals(1, records.countries)
        } finally { f.close() }
    }

    @Test fun explicitChoiceUsesFinalPressAndRetainsBestAcrossTurns() = runTest {
        val f = Fixture(this)
        try {
            f.start()
            f.now = 9_000_000_000
            f.submit("Афины")
            f.now += 1_000_000_000
            f.submit("Казаньь")
            val choice = requireNotNull(f.state.session!!.pendingChoice)
            f.now += 2_000_000_000
            f.coordinator.confirm(f.state.inputContext!!, choice.token, choice.candidates.first().cityId)
            f.pump()
            f.coordinator.requestExit()
            f.pump()
            f.coordinator.confirmCompletion(f.state.completion!!.id)
            f.pump()
            assertEquals(3_000_000_000L, f.recorded.single().fastestNanos)
            assertEquals(1, f.recorded.single().countries)
        } finally { f.close() }
    }

    @Test fun hintedOnlyExitRecordsFullHistoryWithoutCountryCredit() = runTest {
        val f = Fixture(this)
        try {
            f.start()
            f.coordinator.requestCityHint(f.state.inputContext!!)
            f.pump()
            f.submit(requireNotNull(f.state.session!!.paidHint).name)
            val length = f.state.session!!.history.moves.size
            assertTrue(length >= 2)
            f.coordinator.requestExit()
            f.pump()
            f.coordinator.confirmCompletion(f.state.completion!!.id)
            f.pump()
            assertEquals(listOf(length), f.lengths)
            assertTrue(f.contributions.single().isEmpty())
            assertEquals(Milestones(chain = length), f.recorded.single())
        } finally { f.close() }
    }

    @Test fun cancelledExitDoesNotRecordAndConfirmedExitRecordsWithoutName() = runTest {
        val f = Fixture(this)
        try {
            f.start()
            f.submit("Афины")
            val length = f.state.session!!.history.moves.size
            f.coordinator.requestExit()
            f.pump()
            f.coordinator.dismissCompletion(f.state.completion!!.id)
            f.pump()
            assertTrue(f.lengths.isEmpty())
            f.coordinator.requestExit()
            f.pump()
            f.coordinator.confirmCompletion(f.state.completion!!.id)
            f.pump()
            assertEquals(listOf(length), f.lengths)
            assertEquals(listOf(mapOf("RU" to 1)), f.contributions)
            assertTrue(f.scores.saves.isEmpty())
        } finally { f.close() }
    }

    @Test fun retryStatisticsDoesNotRepeatScoreOrClose() = runTest {
        val f = Fixture(this, Difficulty.Easy)
        try {
            f.reach(CompletionKind.LevelWin)
            val id = f.state.completion!!.id
            val length = f.state.session!!.history.moves.size
            f.failStatistics = true
            f.coordinator.changeRecordName(id, "ACE")
            f.coordinator.confirmCompletion(id)
            f.pump()
            assertEquals(CompletionError.Statistics, f.state.completion!!.error)
            f.failStatistics = false
            f.coordinator.retryCompletion(id)
            f.pump()
            assertEquals(listOf(length), f.lengths)
            assertEquals(length, f.recorded.single().chain)
            assertEquals(listOf(mapOf("RU" to 2)), f.contributions)
            assertEquals(1, f.scores.saves.size)
            assertEquals(1, f.factory.closes)
        } finally { f.close() }
    }

    @Test fun completionMatrixOptionalNameAndQualification() = runTest {
        for (kind in CompletionKind.entries) for (name in listOf("", "ACE"))
            for (saved in listOf(true, false)) {
                val f = Fixture(this, if (kind == CompletionKind.LevelWin) Difficulty.Easy else Difficulty.Hard)
                try {
                    f.scores.result = if (saved) SaveScoreResult.Saved else SaveScoreResult.NotQualified
                    f.reach(kind)
                    val modal = f.state.completion!!
                    assertEquals("", modal.name); assertTrue(modal.canDecide)
                    val session = f.state.session!!
                    val expected = if (session.humanCorrectMoves > 0) listOf(session.history.moves.size) else emptyList()
                    val score = f.state.session!!.humanScore
                    f.coordinator.changeRecordName(modal.id, name); f.control()
                    f.coordinator.confirmCompletion(modal.id); f.coordinator.confirmCompletion(modal.id); f.pump()
                    assertEquals(expected, f.lengths)
                    assertEquals(expected, f.recorded.map { it.chain })
                    assertEquals(expected.map { score.takeIf { it > 0 } }, f.recorded.map { it.score })
                    assertEquals(expected.map { mapOf("RU" to session.humanCorrectMoves) }, f.contributions)
                    assertNull(f.state.session); assertNull(f.state.completion)
                    assertEquals(if (name.isEmpty()) emptyList<HighScore>() else listOf(HighScore(name, score)), f.scores.saves)
                    assertEquals(1, f.factory.closes)
                    assertTrue(f.state.canStart)
                } finally { f.close() }
            }
    }

    @Test fun dismissLevelContinuesHardAndFullWinDismissUsesName() = runTest {
        val f = Fixture(this, Difficulty.Easy)
        try {
            f.reach(CompletionKind.LevelWin)
            val modal = f.state.completion!!
            f.coordinator.changeRecordName(modal.id, "ACE"); f.control()
            f.coordinator.dismissCompletion(modal.id); f.coordinator.dismissCompletion(modal.id); f.pump()
            assertEquals(1, f.factory.commands.count { it is EngineCommand.Continue })
            assertTrue(f.lengths.isEmpty())
            assertEquals(Difficulty.Easy, f.state.selectedSettings!!.difficulty)
            assertEquals(Difficulty.Hard, f.state.session!!.effectiveAiDifficulty)
            assertEquals(CompletionKind.FullWin, f.state.completion!!.kind)
            assertEquals("", f.state.completion!!.name)
            assertTrue(f.scores.saves.isEmpty())
            val full = f.state.completion!!
            f.coordinator.changeRecordName(full.id, "WIN"); f.control()
            f.coordinator.dismissCompletion(full.id); f.pump()
            assertEquals(listOf(mapOf("RU" to 2)), f.contributions)
            assertEquals(0L, f.recorded.single().fastestNanos)
            assertEquals("WIN", f.scores.saves.single().playerName)
            assertNull(f.state.session)
        } finally { f.close() }
    }

    @Test fun namesAreEditableAndCancelKeepsOrdinaryGameAndStaleEventsAreIgnored() = runTest {
        val f = Fixture(this)
        try {
            f.start(); f.coordinator.changeDraft("draft"); f.control()
            val snapshot = f.state.session; val staleInput = f.state.inputContext!!
            f.coordinator.requestExit(); f.control()
            val modal = f.state.completion!!
            f.coordinator.changeRecordName(modal.id, "ÉABCDEFGHIJK"); f.control()
            assertEquals(12, f.state.completion!!.name.codePointCount(0, f.state.completion!!.name.length))
            for (draft in listOf("ABCDEFGHIJKLM", "Ася", "A B", "A1", "A!", "😀", "e\u0301")) {
                f.coordinator.changeRecordName(modal.id, draft); f.control()
                assertEquals(draft, f.state.completion!!.name)
            }
            f.coordinator.submit(staleInput); f.control(); assertSame(snapshot, f.state.session)
            f.coordinator.changeRecordName(modal.id, ""); f.control(); assertEquals("", f.state.completion!!.name)
            f.coordinator.dismissCompletion(modal.id); f.control()
            assertSame(snapshot, f.state.session); assertEquals("draft", f.state.draft)
            f.coordinator.requestExit(); f.control()
            f.coordinator.confirmCompletion(modal.id); f.coordinator.changeRecordName(modal.id, "OLD"); f.pump()
            assertEquals("", f.state.completion!!.name); assertTrue(f.scores.saves.isEmpty())
        } finally { f.close() }
    }

    @Test fun explicitFailureExitSkipsSaveAndCommandsDespitePersistentCleanupFailure() = runTest {
        for (kind in CompletionKind.entries) for (phase in listOf(CompletionPhase.SaveFailed, CompletionPhase.FinalizeFailed)) {
                val f = Fixture(this, if (kind == CompletionKind.LevelWin) Difficulty.Easy else Difficulty.Hard)
                try {
                    f.reach(kind)
                    val modal = f.state.completion!!
                    f.coordinator.changeRecordName(modal.id, "Alex"); f.control()
                    if (phase == CompletionPhase.SaveFailed) f.scores.failure = IOException("permanent save failure")
                    else f.factory.closeFailure = IOException("permanent cleanup failure")
                    f.coordinator.confirmCompletion(modal.id); f.pump()
                    assertEquals(phase, f.state.completion!!.phase)
                    assertEquals(phase == CompletionPhase.FinalizeFailed, f.state.completion!!.recordSaved)
                    f.factory.closeFailure = IOException("permanent cleanup failure")
                    val commands = f.factory.commands.size
                    val saveCalls = f.scores.saves.size
                    val closeAttempts = f.factory.closeAttempts
                    f.coordinator.exitAfterCompletionFailure("stale"); f.control()
                    assertNotNull(f.state.completion)
                    f.coordinator.exitAfterCompletionFailure(modal.id)
                    f.coordinator.exitAfterCompletionFailure(modal.id)
                    f.coordinator.retryCompletion(modal.id)
                    f.pump()
                    assertNull(f.state.session); assertNull(f.state.completion)
                    assertEquals(SessionRoute.Menu, f.state.route)
                    assertEquals(saveCalls, f.scores.saves.size)
                    assertEquals(if (kind == CompletionKind.Exit) emptyList() else listOf(mapOf("RU" to 2)), f.contributions)
                    assertEquals(commands, f.factory.commands.size)
                    assertEquals(closeAttempts + 1, f.factory.closeAttempts)
                    assertEquals("", f.state.draft)
                    f.factory.closeFailure = null
                    f.coordinator.start(f.state.menuContext); f.pump()
                    assertEquals(SessionRoute.Game, f.state.route)
                    assertNotNull(f.state.session)
                    f.coordinator.exitAfterCompletionFailure(modal.id); f.pump()
                    assertNotNull(f.state.session)
                } finally { f.factory.closeFailure = null; f.close() }
            }
    }

    @Test fun failureExitCannotInterruptReadyOrAnInFlightSave() = runTest {
        val f = Fixture(this)
        try {
            f.reach(CompletionKind.Exit)
            val modal = f.state.completion!!
            f.coordinator.exitAfterCompletionFailure(modal.id); f.pump()
            assertEquals(CompletionPhase.Ready, f.state.completion!!.phase)
            f.coordinator.changeRecordName(modal.id, "Alex"); f.control()
            val gate = CompletableDeferred<Unit>(); f.scores.pause = gate
            f.coordinator.confirmCompletion(modal.id); f.control()
            f.coordinator.exitAfterCompletionFailure(modal.id); f.control()
            assertEquals(CompletionPhase.Saving, f.state.completion!!.phase)
            assertEquals(1, f.scores.saves.size)
            gate.complete(Unit); f.pump()
            assertNull(f.state.session)
            assertEquals(1, f.scores.saves.size)
        } finally { f.close() }
    }
    @Test fun saveBarrierFailureCancelAndFinalizationReceiptRetry() = runTest {
        val f = Fixture(this)
        try {
            f.reach(CompletionKind.Exit)
            val modal = f.state.completion!!
            f.coordinator.changeRecordName(modal.id, "ACE"); f.control()
            val gate = CompletableDeferred<Unit>(); f.scores.pause = gate
            f.scores.failure = IOException("save")
            f.coordinator.confirmCompletion(modal.id); f.control()
            f.coordinator.dismissCompletion(modal.id); f.coordinator.confirmCompletion(modal.id)
            f.coordinator.changeRecordName(modal.id, "OTHER"); f.control()
            assertEquals(CompletionPhase.Saving, f.state.completion!!.phase)
            assertEquals("ACE", f.state.completion!!.name)
            gate.complete(Unit); f.pump()
            assertEquals(CompletionPhase.SaveFailed, f.state.completion!!.phase)
            assertFalse(f.state.session!!.status is GameStatus.Finished)
            f.coordinator.dismissCompletion(modal.id); f.control(); assertNull(f.state.completion)
            f.scores.failure = null; f.scores.pause = null; f.scores.saves.clear()
            f.coordinator.requestExit(); f.control()
            val next = f.state.completion!!
            f.coordinator.changeRecordName(next.id, "ACE"); f.control()
            f.factory.before = { if (it is EngineCommand.Surrender) throw IOException("finish") }
            f.coordinator.confirmCompletion(next.id); f.pump()
            assertTrue(f.state.completion!!.recordSaved)
            assertEquals(CompletionPhase.FinalizeFailed, f.state.completion!!.phase)
            f.coordinator.dismissCompletion(next.id); f.control(); assertNotNull(f.state.completion)
            f.factory.before = {}; f.factory.closeFailure = IOException("cleanup")
            f.coordinator.retryCompletion(next.id); f.pump()
            assertEquals(CompletionPhase.FinalizeFailed, f.state.completion!!.phase)
            f.factory.closeFailure = null
            f.coordinator.retryCompletion(next.id); f.pump()
            assertNull(f.state.session); assertEquals(1, f.scores.saves.size)
            val commands = f.factory.commands.filterIsInstance<EngineCommand.Surrender>()
            assertEquals(2, commands.size); assertEquals(commands[0].header, commands[1].header)
        } finally { f.close() }
    }

    @Test fun invalidDraftCanBeCorrectedBeforeSingleSave() = runTest {
        val f = Fixture(this)
        try {
            f.reach(CompletionKind.FullWin)
            val id = f.state.completion!!.id
            f.coordinator.changeRecordName(id, "   "); f.control()
            f.coordinator.dismissCompletion(id); f.pump()
            assertEquals(ScoreInputIssue.EmptyName, f.state.completion!!.nameIssue)
            assertTrue(f.scores.saves.isEmpty())
            f.coordinator.changeRecordName(id, "  E\u0301ля 🌻  "); f.control()
            assertNull(f.state.completion!!.nameIssue)
            f.coordinator.confirmCompletion(id); f.pump()
            assertEquals("Éля 🌻", f.scores.saves.single().playerName)
        } finally { f.close() }
    }

    @Test fun repositoryValidationFailureCanBeClearedAndOldSaveCannotNavigateNewGame() = runTest {
        val f = Fixture(this)
        try {
            f.reach(CompletionKind.Exit)
            val modal = f.state.completion!!
            f.scores.result = SaveScoreResult.InvalidInput(ScoreInputIssue.InvalidName)
            f.coordinator.changeRecordName(modal.id, "ACE"); f.control()
            f.coordinator.confirmCompletion(modal.id); f.pump()
            assertEquals(ScoreInputIssue.InvalidName, f.state.completion!!.nameIssue)
            f.scores.values.value = Result.failure(IOException("board offline")); f.control()
            f.coordinator.changeRecordName(modal.id, ""); f.control()
            f.coordinator.confirmCompletion(modal.id); f.pump()
            assertTrue(f.state.canStart); assertEquals(1, f.scores.saves.size)
            f.start(); f.coordinator.requestExit(); f.control()
            val next = f.state.completion!!
            val gate = CompletableDeferred<Unit>(); f.scores.pause = gate; f.scores.result = SaveScoreResult.Saved
            f.coordinator.changeRecordName(next.id, "ACE"); f.control()
            f.coordinator.confirmCompletion(next.id); f.control()
            f.coordinator.releaseSession(); f.pump(); f.start()
            val fresh = f.state.session
            gate.complete(Unit); f.pump()
            assertSame(fresh, f.state.session); assertNull(f.state.completion)
        } finally { f.close() }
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
            f.settings.custom = flowOf(LastGameSettings(Difficulty.Hard))
            f.coordinator.retrySettings(); f.control()
            gate.complete(Unit); f.control()
            assertEquals(Difficulty.Hard, (f.state.settings as SourceState.Ready).value.difficulty)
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
            f.coordinator.requestExit(); f.control()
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
        val f = Fixture(this)
        try {
            f.control(); f.coordinator.start(f.state.menuContext); f.control()
            f.coordinator.requestExit(); f.coordinator.requestExit(); f.control()
            assertFalse(f.state.exitRequest!!.ready)
            f.pump(); assertTrue(f.state.exitRequest!!.ready)
            val start = f.state.session
            f.coordinator.cancelExit(); f.control(); assertSame(start, f.state.session)
            f.coordinator.changeDraft("Афины"); f.control()
            f.coordinator.submit(f.state.inputContext!!); f.control()
            f.coordinator.requestExit(); f.control(); f.pump()
            assertEquals(3, f.state.session!!.history.moves.size); assertTrue(f.state.exitRequest!!.ready)
            assertFalse(f.state.canSubmit)
            assertFalse(f.factory.commands.any { it is EngineCommand.Finish || it is EngineCommand.Surrender || it is EngineCommand.Abandon })
            val game = f.state.session
            f.coordinator.cancelExit(); f.control(); assertSame(game, f.state.session)
        } finally { f.close() }
    }

    @Test fun victoryContinueAndFinishPreserveEnginePhasesAndDoNotMakeExtraAiMove() = runTest {
        val f = Fixture(this, Difficulty.Easy, threshold = true)
        try {
            f.start()
            for (name in f.factory.humanNames) {
                f.submit(name)
                if (f.state.canContinue) break
            }
            assertTrue(f.state.canContinue); assertFalse(f.state.canSubmit)
            assertEquals(GameStatus.AwaitingFinishOrContinue, f.state.session!!.status)
            val victory = f.state.session!!.humanVictory
            val historySize = f.state.session!!.history.moves.size
            val aiCalls = f.factory.commands.count { it is EngineCommand.MakeAiMove }
            f.coordinator.continueGame(f.state.inputContext!!); f.pump()
            assertEquals(historySize + 1, f.state.session!!.history.moves.size)
            assertEquals(aiCalls, f.factory.commands.count { it is EngineCommand.MakeAiMove })
            assertEquals(victory, f.state.session!!.humanVictory); assertTrue(f.state.canFinish)
            f.coordinator.finishGame(f.state.inputContext!!); f.pump()
            assertTrue(f.state.session!!.status is GameStatus.Finished)
            assertFalse(f.state.canStart); assertFalse(f.state.canSubmit)
            assertEquals(CompletionKind.FullWin, f.state.completion!!.kind)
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
