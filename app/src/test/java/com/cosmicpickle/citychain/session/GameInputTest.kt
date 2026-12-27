package com.cosmicpickle.citychain.session

import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.domain.language.NameIssue
import com.cosmicpickle.citychain.domain.validation.RejectionReason
import com.cosmicpickle.citychain.data.settings.*
import com.cosmicpickle.citychain.data.statistics.ChainStatistics
import com.cosmicpickle.citychain.data.statistics.StoredChains
import com.cosmicpickle.citychain.data.statistics.XpBonus
import com.cosmicpickle.citychain.data.statistics.sessionXpTestRules
import com.cosmicpickle.citychain.domain.ai.RandomSource
import com.cosmicpickle.citychain.domain.catalog.*
import com.cosmicpickle.citychain.domain.engine.*
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.search.*
import com.cosmicpickle.citychain.ui.game.toPlayedCity
import com.cosmicpickle.citychain.ui.game.toHistoryEntries
import com.cosmicpickle.citychain.ui.game.PlayedCity
import com.cosmicpickle.citychain.ui.game.PlayedHistoryAction
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class GameInputTest {
    @Test fun restoredPartyMarksIndependentAnswersIncludingAcceptedSpelling() {
        val cancellation = OperationCancellation()
        val settings = LastGameSettings(Difficulty.Hard, GameLanguage.Russian)
        val runtime = Factory().open(settings, cancellation)
        try {
            val checkpoint = SessionCheckpoint.from(GameSession.newGame("marker", runtime.config)).copy(
                status = GameStatus.AppTurn,
                moves = listOf(
                    SessionCheckpoint.AcceptedMove(Player.App, "start", "Москва", 0, false),
                    SessionCheckpoint.AcceptedMove(Player.Human, "one", "Анапа", 10, false),
                    SessionCheckpoint.AcceptedMove(Player.App, "reply", "Афины", 0, false),
                    SessionCheckpoint.AcceptedMove(Player.Human, "alias", "Астрахан", 10, false),
                    SessionCheckpoint.AcceptedMove(Player.App, "n", "Нью-Йорк", 0, false),
                    SessionCheckpoint.AcceptedMove(Player.Human, "k", "Казань", 0, true),
                ),
                actions = GameActions(history = listOf(PlayedAction(GameAction.ChangeLetter, 3, 'н', 'а'),
                    PlayedAction(GameAction.Joker, 3, 'а'))),
            )
            val saved = PartyCodec.decode(PartyCodec.encode(SavedParty(checkpoint)))
            val restored = runtime.restore(saved.engine, cancellation)
            val history = restored.history.moves.map { it.toPlayedCity() }
            assertEquals(listOf("Анапа", "Астрахан"),
                history.filter { it.independentAnswer }.map { it.playedName })
            val carousel = restored.toHistoryEntries()
            assertEquals(checkpoint.actions.history, carousel.subList(3, 5).filterIsInstance<PlayedHistoryAction>().map { it.event })
            assertEquals(6, restored.completedChainLength)
            assertEquals("Казань", (carousel.last() as PlayedCity).playedName)
            assertEquals("Казань", saved.menuSummary.lastCity)
        } finally {
            runtime.close()
        }
    }

    private class Worker : GameWorker {
        val queue = ArrayDeque<() -> Unit>()
        var closes = 0
        override fun execute(action: () -> Unit) { queue.addLast(action) }
        override fun close() { closes++ }
        fun next() = queue.removeFirst()()
    }
    private class Factory(private val hintCost: Int = 0, private val actionRewards: ActionRewards? = null) : GameRuntimeFactory {
        var startId = "start"
        var rankFailure = false
        var noCandidates = false
        var onlyCandidate: String? = null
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
                    if (noCandidates) return
                    memory.visitCandidates(query) {
                        val eligible = query.requiredFirstLetter != null || it.cityId == startId
                        if (eligible && (onlyCandidate == null || it.cityId == onlyCandidate)) consume(it)
                    }
                }
            }
            val engine = GameEngine(testScoreTargets, InMemoryPlayerCitiesLookup(cities, "fixture"), memory, ai,
                RandomSource { 0.99 }, "rules", com.cosmicpickle.citychain.domain.language.GameLanguageProfiles.russian.copy(rulesVersion = "rules"),
                actionRewards)
            return object : GameRuntime {
                override fun restore(saved: SessionCheckpoint, cancellation: OperationCancellation) = engine.restore(saved)
                override val config = SessionConfig(settings.language, settings.difficulty, "rules", "fixture", hintCostPoints = hintCost)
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
    private class Fixture(val test: TestScope, val factory: Factory = Factory(), choose: (Int) -> Int = { 0 },
        deliver: ((() -> Unit) -> Unit) = { it() },
        statistics: ChainStatistics? = null,
    ) {
        val worker = Worker()
        val parent = SupervisorJob(test.coroutineContext[Job])
        val settings = object : LastGameSettingsRepository {
            override val settings = flowOf(LastGameSettings(Difficulty.Hard, GameLanguage.Russian))
            override suspend fun read() = LastGameSettings(Difficulty.Hard, GameLanguage.Russian)
            override suspend fun setDifficulty(difficulty: Difficulty): Unit = error("No settings writes")
            override suspend fun setLanguage(language: GameLanguage): Unit = error("No language writes")
        }
        var id = 0
        val coordinator = GameCoordinator(CoroutineScope(test.coroutineContext + parent), settings, factory, worker, { "i-${++id}" }, deliver,
            saveDispatcher = StandardTestDispatcher(test.testScheduler), aiReplyDelay = AiReplyDelay {},
            chooseMessage = choose, statistics = statistics)
        val state get() = coordinator.state.value
        fun tick() = test.testScheduler.runCurrent()
        fun pump() { repeat(100) { tick(); if (worker.queue.isEmpty()) return; worker.next() }; error("Work loop") }
        fun start() { tick(); coordinator.start(state.menuContext); pump() }
        fun submit(text: String) { coordinator.changeDraft(text); pump(); coordinator.submit(state.inputContext!!); pump() }
        fun close() { coordinator.close(); pump(); parent.cancel() }
    }

    @Test fun eachOutcomeUsesExactlyItsOwnVariants() {
        fun checkGroup(vararg expected: Int, select: (GameMessages) -> Int) {
            expected.forEachIndexed { index, id ->
                assertEquals(id, select(GameMessages { size -> assertEquals(expected.size, size); index }))
            }
        }
        fun GameMessages.reject(reason: RejectionReason) = rejected(EngineRejection.InvalidMove(reason)).text
        checkGroup(R.string.praise, R.string.praise_excellent, R.string.praise_keep_going, R.string.praise_correct) { it.accepted().text }
        checkGroup(R.string.no_city, R.string.no_city_database, R.string.no_city_unknown) { it.reject(RejectionReason.NoMatch) }
        checkGroup(R.string.already_used, R.string.already_used_before, R.string.already_used_game, R.string.already_used_another) {
            it.reject(RejectionReason.CityAlreadyUsed("id"))
        }
        checkGroup(R.string.enter_city, R.string.name_city, R.string.type_city, R.string.choose_city) {
            it.reject(RejectionReason.InvalidName(NameIssue.EmptyInput))
        }
        val fixed = GameMessages { error("Unexpected random choice") }
        assertEquals(R.string.wrong_letter, fixed.reject(RejectionReason.WrongFirstLetter('а', 'б')))
        assertEquals(R.string.name_too_long, fixed.reject(RejectionReason.InputTooLong(17)))
        assertEquals(R.string.invalid_city, fixed.reject(RejectionReason.InvalidName(NameIssue.NoGameLetters)))
        assertEquals(R.string.city_rejected, fixed.reject(RejectionReason.InvalidChoice))
    }

    @Test fun repeatedSubmissionsDrawAgainAndAiKeepsTheSelectedPraise() = runTest {
        val choices = ArrayDeque(listOf(0, 2, 2, 1))
        val f = Fixture(this, choose = { choices.removeFirst() })
        try {
            f.start()
            for (id in listOf(R.string.enter_city, R.string.type_city, R.string.type_city)) {
                f.submit("")
                assertEquals(id, (f.state.game.message as GameMessage.Rejected).text)
            }
            f.submit("Анапа")
            assertEquals(3, f.state.session!!.history.moves.size)
            assertEquals(GameMessage.Praise(R.string.praise_excellent), f.state.game.message)
            assertTrue(choices.isEmpty())
        } finally { f.close() }
    }

    @Test fun validationNeverUnlocksBetweenCommandsOrDimsRejectedInput() = runTest {
        val f = Fixture(this)
        try {
            f.start()
            val frames = mutableListOf<AppSessionState>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                f.coordinator.state.collect { frames.add(it) }
            }
            fun begin(text: String) {
                if (text != f.state.draft) { f.coordinator.changeDraft(text); f.pump() }
                frames.clear()
                f.coordinator.submit(f.state.inputContext!!)
                f.tick()
                assertTrue(f.state.checkingCity)
                f.coordinator.changeDraft("")
                f.coordinator.requestCityHint(f.state.inputContext!!)
                f.coordinator.submit(f.state.inputContext!!)
                f.tick()
                assertEquals(text, f.state.draft)
                assertEquals(1, f.worker.queue.size)
                f.pump()
                assertFalse(f.state.checkingCity)
                assertTrue(f.state.canEdit && f.state.canSubmit)
                val pending = frames.takeWhile { !it.awaitingAiReply && !it.canSubmit }
                assertTrue(pending.isNotEmpty())
                assertTrue(pending.all { it.checkingCity && !it.canEdit })
                assertFalse(frames.drop(pending.size).any { it.checkingCity })
            }
            begin("Абракадабра")
            assertFalse(frames.any { it.awaitingAiReply })
            begin("Анапо")
            assertNotNull(f.state.game.hint)
            begin("Анапо")
            assertTrue(frames.any { it.game.step == GameStep.CancellingChoice })
            begin("Анапа")
            assertTrue(frames.any { it.game.step == GameStep.AutoConfirm })
            assertTrue(frames.any { it.awaitingAiReply })
            assertTrue(frames.filter { it.awaitingAiReply }.all { !it.canEdit && !it.canSubmit })
            assertFalse(f.factory.commands.any { it is EngineCommand.RequestCityHint })
        } finally { f.close() }
    }

    @Test fun paidHintRejectsStaleRequestsAndRestoresWithoutChargingAgain() = runTest {
        val f = Fixture(this)
        try {
            f.start()
            val context = f.state.inputContext!!
            f.factory.failCommand = { it is EngineCommand.RequestCityHint }
            f.coordinator.requestCityHint(context); f.pump()
            assertEquals(OperationPhase.Failed, f.state.operation)
            assertNull(f.state.session!!.paidHint)
            assertEquals(0L, f.state.session!!.hintSpend)
            f.factory.failCommand = { false }
            f.coordinator.retryOperation(f.state.operationId!!); f.pump()
            val name = f.state.session!!.paidHint!!.name
            assertEquals(name, f.state.draft)
            f.coordinator.changeDraft("черновик"); f.pump()
            f.coordinator.requestCityHint(context); f.pump()
            assertEquals("черновик", f.state.draft)
            val fresh = f.state.inputContext!!
            val count = f.factory.commands.size
            repeat(2) { f.coordinator.requestCityHint(fresh) }; f.pump()
            assertEquals(count + 1, f.factory.commands.size)
            assertEquals(name, f.state.draft)
            assertEquals(name, f.state.game.cursorRequest!!.text)
        } finally { f.close() }
    }

    @Test fun manualCorrectionAndExhaustedHintStayOnPlayerTurn() = runTest {
        val f = Fixture(this, Factory(hintCost = 50))
        try {
            f.start()
            f.submit("Анапо")
            f.coordinator.changeDraft("Афины"); f.tick()
            assertEquals(GameStep.CancellingChoice, f.state.game.step)
            assertTrue(f.state.canEdit)
            assertFalse(f.state.canSubmit || f.state.awaitingAiReply)
            f.pump()
            f.submit("Афины")
            val score = f.state.session!!.humanScore
            assertTrue(score > 0)
            f.factory.noCandidates = true
            f.coordinator.changeDraft("черновик"); f.tick()
            val context = f.state.inputContext!!
            repeat(2) { f.coordinator.requestCityHint(context) }
            f.tick()
            assertFalse(f.state.canEdit || f.state.canSubmit || f.state.awaitingAiReply)
            f.pump()
            assertEquals(1, f.factory.commands.count { it is EngineCommand.RequestCityHint })
            assertEquals(GameMessage.HintExhausted, f.state.game.message)
            assertEquals(score, f.state.session!!.humanScore)
            assertEquals("черновик", f.state.draft)
            assertTrue(f.state.canEdit && f.state.canSubmit && !f.state.awaitingAiReply)
        } finally { f.close() }
    }

    @Test fun hintCompletingOnPauseIsRestoredWithItsDebit() = runTest {
        val f = Fixture(this, Factory(hintCost = 500))
        try {
            f.start()
            f.submit("Афины")
            val earned = f.state.session!!.humanScore
            f.coordinator.requestCityHint(f.state.inputContext!!)
            f.coordinator.pauseGame()
            f.pump()
            assertTrue(f.state.paused)
            val suggestion = f.state.draft
            assertEquals(earned, f.state.session!!.hintSpend)
            f.coordinator.requestExit(); f.pump()
            f.coordinator.resumeGame(); f.pump()
            assertEquals(suggestion, f.state.draft)
            assertEquals(earned, f.state.session!!.hintSpend)
            f.submit(suggestion)
            assertEquals(0L, f.state.session!!.humanScore)
        } finally { f.close() }
    }

    @Test fun partialDebitHasOneNegativeEventAndHintedMoveHasNoAward() = runTest {
        val f = Fixture(this, Factory(hintCost = 500))
        try {
            f.start()
            f.submit("Афины")
            val before = f.state.session!!
            assertTrue(before.humanScore in 1..499)
            val host = Any()
            f.coordinator.startScoreGainHost(host, before.sessionId); f.tick()
            f.coordinator.requestCityHint(f.state.inputContext!!); f.pump()
            val event = f.coordinator.claimScoreGains(host).single()
            assertEquals(before.humanScore, event.before)
            assertEquals(0L, event.after)
            assertEquals(-before.humanScore, event.points)
            assertEquals("−" + before.humanScore, event.label)
            assertNotEquals(ScoreGainEvent(before.sessionId, event.moveIndex, 10).id, event.id)
            assertEquals(0L, f.state.session!!.humanScore)
            f.coordinator.requestCityHint(f.state.inputContext!!); f.pump()
            val city = f.state.draft
            f.submit(city)
            assertEquals(2, f.state.session!!.humanCorrectMoves)
            assertNull(f.state.game.message)
            assertTrue(f.coordinator.claimScoreGains(host).isEmpty())
        } finally { f.close() }
    }

    @Test fun hintedAliasClearsRejectionWithoutDrawingPraiseEvenAtZeroScore() = runTest {
        var draws = 0
        val disk = SavedPartyStore(GameCoordinatorTest.Checkpoints())
        val stats = rewardStatistics()
        val f = Fixture(this, Factory(hintCost = 50), choose = { draws++; 0 }, statistics = stats)
        try {
            f.coordinator.attachSavedGames(disk)
            f.start()
            f.factory.onlyCandidate = "alias"
            f.coordinator.requestCityHint(f.state.inputContext!!); f.pump()
            f.factory.onlyCandidate = null
            assertEquals("Астрахань", f.state.draft)
            assertEquals(0L, f.state.session!!.hintSpend)
            f.submit("Казань")
            assertTrue(f.state.game.message is GameMessage.Rejected)
            val before = draws
            f.factory.replay = true
            f.submit("Астрахан")
            val move = f.state.session!!.history.moves[1]
            assertEquals("alias", move.cityId)
            assertEquals(0L, move.points)
            assertNull(f.state.game.message)
            assertEquals(before, draws)
            assertNull(disk.read().party!!.rewards!!.bonuses.counts[XpBonus.Independence])
            f.submit("Казань")
            assertTrue(f.state.game.message is GameMessage.Praise)
            assertEquals(before + 1, draws)
        } finally { f.close() }
    }

    @Test fun exactSubmitAndTextActionKeepTheirDraftAndCostsSeparate() = runTest {
        val disk = SavedPartyStore(GameCoordinatorTest.Checkpoints())
        val f = Fixture(this, Factory(actionRewards = ActionRewards(textHint = ActionReward(1, 5))),
            statistics = rewardStatistics())
        try {
            f.coordinator.attachSavedGames(disk)
            f.start()
            f.factory.onlyCandidate = "n"
            f.submit("Афины")
            f.factory.onlyCandidate = null
            assertEquals(1, f.state.session!!.actions.stock.textHint)
            assertEquals('к', f.state.session!!.requiredFirstLetter)

            f.coordinator.changeDraft("Казннь"); f.pump()
            val stale = f.state.inputContext!!
            f.coordinator.changeDraft("Казань"); f.pump()
            f.coordinator.useAction(stale, GameAction.TextHint); f.pump()
            assertEquals(1, f.state.session!!.actions.stock.textHint)
            f.coordinator.changeDraft("Казннь"); f.pump()
            f.coordinator.submit(f.state.inputContext!!, exactOnly = true); f.pump()
            assertNull(f.state.game.hint)
            val before = f.state.session!!.humanScore
            f.coordinator.useAction(f.state.inputContext!!, GameAction.TextHint); f.pump()
            val hint = f.state.game.hint!!
            assertEquals("Казань", hint.playedName)
            assertEquals(0, f.state.session!!.actions.stock.textHint)
            assertEquals(before, f.state.session!!.humanScore)
            f.coordinator.tapHint(hint); f.pump()
            assertEquals("Казань", f.state.draft)
            assertEquals(before, f.state.session!!.humanScore)
            f.coordinator.submit(f.state.inputContext!!, exactOnly = true); f.pump()
            assertTrue(f.state.session!!.humanScore > before)
            assertEquals(1, disk.read().party!!.rewards!!.bonuses.counts[XpBonus.Independence])
        } finally { f.close() }
    }

    private fun rewardStatistics(): StoredChains {
        val rules = sessionXpTestRules
        val independent = XpBonus.Independence
        return StoredChains(GameCoordinatorTest.Checkpoints(), 500,
            rules.copy(bonuses = rules.bonuses + (independent to rules.bonuses.getValue(independent).copy(count = 1))))
    }

    @Test fun anotherCityAfterBulbStillEarnsPointsAndOnePraise() = runTest {
        var draws = 0
        val f = Fixture(this, choose = { draws++; 0 })
        try {
            f.start()
            f.factory.onlyCandidate = "alias"
            f.coordinator.requestCityHint(f.state.inputContext!!); f.pump()
            f.factory.onlyCandidate = null
            assertEquals("alias", f.state.session!!.paidHint!!.cityId)
            f.submit("Афины")
            assertTrue(f.state.session!!.humanScore > 0)
            assertTrue(f.state.game.message is GameMessage.Praise)
            assertEquals(1, draws)
        } finally { f.close() }
    }

    @Test fun hintedReplySurvivesFailureAndReplayThenClearsOnReturn() = runTest {
        val f = Fixture(this)
        try {
            f.start()
            f.factory.onlyCandidate = "alias"
            f.coordinator.requestCityHint(f.state.inputContext!!); f.pump()
            f.factory.onlyCandidate = null
            f.factory.failCommand = { it is EngineCommand.MakeAiMove }
            f.submit(f.state.draft)
            assertEquals(OperationPhase.Failed, f.state.operation)
            assertTrue(f.state.game.silentAiReply)
            assertNull(f.state.game.message)
            f.factory.failCommand = { false }
            f.factory.replay = true
            f.coordinator.retryOperation(f.state.operationId!!); f.tick()
            assertTrue(f.state.game.silentAiReply)
            f.pump()
            assertTrue(f.state.canSubmit)
            assertFalse(f.state.game.silentAiReply)
            assertNull(f.state.game.message)
        } finally { f.close() }
    }

    @Test fun releaseDropsDelayedHintDeliveryFromPreviousSession() = runTest {
        var hold = false
        var pending: (() -> Unit)? = null
        val f = Fixture(this, Factory(hintCost = 10), deliver = { if (hold) pending = it else it() })
        try {
            f.start(); f.submit("Афины")
            hold = true
            f.coordinator.requestCityHint(f.state.inputContext!!); f.pump()
            assertNotNull(pending)
            f.coordinator.releaseSession(); f.pump()
            hold = false
            f.start()
            val fresh = f.state.session!!
            pending!!.invoke(); f.pump()
            assertSame(fresh, f.state.session)
            assertNull(fresh.paidHint)
            assertEquals(0L, fresh.hintSpend)
            assertEquals("", f.state.draft)
            assertTrue(f.state.scoreGains.isEmpty())
        } finally { f.close() }
    }

    @Test fun rankPolicyPreservesFullExactAndFuzzyOrderAndUnavailableLeader() = runTest {
        for (input in listOf("Анапа", "Анапо")) {
            val factory = Factory()
            val runtime = factory.open(LastGameSettings(Difficulty.Hard, GameLanguage.Russian), OperationCancellation())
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
            assertFalse(f.state.checkingCity)
            f.factory.rankFailure = false; f.coordinator.retryOperation(f.state.operationId!!); f.pump()
            assertEquals(2, f.factory.rankReads)
            assertEquals(1, f.factory.commands.count { it is EngineCommand.Submit })
            assertEquals(1, f.factory.commands.count { it is EngineCommand.Confirm })
            assertEquals("two", f.state.session!!.history.moves[1].cityId)
            assertEquals(3, f.state.session!!.history.moves.size)
            assertEquals(GameMessage.Praise(R.string.praise), f.state.game.message); assertEquals("", f.state.draft)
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
            assertTrue(f.state.game.message is GameMessage.Praise)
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
            f.coordinator.requestExit(); f.pump()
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
            assertTrue(f.state.awaitingAiReply && !f.state.checkingCity)
            val points = f.state.session!!.humanScore
            assertTrue(points > 0); assertEquals(2, f.state.session!!.history.moves.size)
            assertEquals(GameMessage.Praise(R.string.praise), f.state.game.message); assertEquals("", f.state.draft)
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
