package com.cosmicpickle.citychain.session

import android.content.res.AssetManager
import com.cosmicpickle.citychain.data.statistics.Milestones
import com.cosmicpickle.citychain.data.statistics.AchievementCities
import com.cosmicpickle.citychain.data.statistics.AchievementResult
import com.cosmicpickle.citychain.data.statistics.PartyAchievements
import com.cosmicpickle.citychain.data.statistics.SessionOutcome
import com.cosmicpickle.citychain.data.statistics.SessionResults
import com.cosmicpickle.citychain.data.statistics.StartingReward
import com.cosmicpickle.citychain.data.statistics.reward
import com.cosmicpickle.citychain.data.statistics.milestonesFor
import com.cosmicpickle.citychain.data.settings.LastGameSettings
import com.cosmicpickle.citychain.data.settings.HistoryLinkSettings
import com.cosmicpickle.citychain.data.settings.LastGameSettingsRepository
import com.cosmicpickle.citychain.domain.engine.*
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.scoring.ScoreBooster
import com.cosmicpickle.citychain.domain.search.MatchKind
import com.cosmicpickle.citychain.domain.validation.ValidatedCandidate
import com.cosmicpickle.citychain.domain.validation.RejectionReason
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.cosmicpickle.citychain.data.statistics.StoredChains
import com.cosmicpickle.citychain.ui.scores.CountryGeometry
import com.cosmicpickle.citychain.ui.scores.StatisticsReads
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

// Also serialize writes across replacement coordinators during Activity teardown.
private val achievementWrites = Mutex()

private fun List<StartingReward>.openingResources(rules: SurvivalRules): StartingResources {
    fun amount(action: GameAction) = count { it.action == action }
    val stock = ActionStock(amount(GameAction.Skip), amount(GameAction.TextHint),
        amount(GameAction.ChangeLetter), amount(GameAction.Joker))
    return StartingResources(stock, rules.initialLives + count { it == StartingReward.Life })
}

class GameCoordinator(
    scope: CoroutineScope,
    private val settingsRepository: LastGameSettingsRepository,
    private val runtimeFactory: GameRuntimeFactory,
    private val worker: GameWorker = SerialGameWorker(),
    private val newId: () -> String = { UUID.randomUUID().toString() },
    // Enables deterministic delayed-result delivery, without delaying production work.
    private val deliverResult: ((() -> Unit) -> Unit) = { it() },
    private val saveDispatcher: CoroutineDispatcher = Dispatchers.IO,
    availableLanguages: List<GameLanguage> = com.cosmicpickle.citychain.ui.localization.GamePresentationProfiles.production.languages,
    private val aiReplyDelay: AiReplyDelay = RandomAiReplyDelay(),
    internal val nanoTime: () -> Long = System::nanoTime,
    chooseMessage: (Int) -> Int = java.util.Random()::nextInt,
    val statistics: com.cosmicpickle.citychain.data.statistics.ChainStatistics? = null,
    private val removeLegacyRecords: () -> Unit = {},
) : AutoCloseable {
    private val feedback = GameMessages(chooseMessage)
    private val lifetime = Any()
    private val closed = AtomicBoolean()
    private val epoch = AtomicLong()
    private val cancellation = AtomicReference<OperationCancellation?>()
    private val controlJob = SupervisorJob(scope.coroutineContext[Job])
    private val control = CoroutineScope(scope.coroutineContext + controlJob)
    private var statisticsReads: StatisticsReads? = null
    internal fun statisticsReads(assets: AssetManager): StatisticsReads =
        statisticsReads ?: StatisticsReads(control, statistics) { CountryGeometry.load(assets) }
            .also { statisticsReads = it }
    private val messages = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private var storage: SavedPartyStore? = null
    private var saved: SavedParty? = null
    private var storeVersion = 0L
    private var cursorStart = 0
    private var cursorEnd = 0
    private var imeOpen = false
    private var leaveWhenSettled = false
    private var resumeWhenSettled = false
    private var pauseOpening = false
    private var suspendedDialog: CompletionState? = null
    private var retrySave: (suspend () -> Unit)? = null
    private data class SettingsWrite(val version: Long, val target: LastGameSettings, val language: Boolean)
    private var latestWriteLanguage = false
    private val settingsWrites = Channel<SettingsWrite>(Channel.UNLIMITED)
    private val chains = statistics as? StoredChains
    internal val canResetAchievements = chains != null
    private val mutableState = MutableStateFlow(AppSessionState(
        achievementReset = if (canResetAchievements) AchievementReset.Checking else AchievementReset.Ready,
        availableLanguages =
        java.util.Collections.unmodifiableList(ArrayList(availableLanguages.also {
            require(it.isNotEmpty() && it.distinct().size == it.size && GameLanguage.Russian in it)
        }))))
    val state: StateFlow<AppSessionState> = mutableState.asStateFlow()
    private var historyQuestion = false
    internal val historyLinks = HistoryLinks(control, settingsRepository as? HistoryLinkSettings) { paused ->
        post {
            historyQuestion = paused
            publish(state.value, false)
        }
    }
    private var sequence = 0L
    private var settingsAttempt = 0L
    private var settingsJob: Job? = null
    private var active: Work? = null
    private var retry: Work? = null
    private var aiWait: Job? = null
    private var survivalWait: Job? = null
    private var survivalDeadline: Long? = null
    private val scheduledAi = mutableSetOf<Pair<Long, Long>>()
    // Accessed only by the FIFO worker, never through engine.snapshot() on Main.
    private var runtime: GameRuntime? = null
    private var scoreGainHost: Any? = null

    fun startScoreGainHost(host: Any, sessionId: String) = post {
        if (state.value.session?.sessionId == sessionId) {
            scoreGainHost = host
            publish(state.value.copy(scoreGains = emptyList()), false)
        }
    }
    fun stopScoreGainHost(host: Any) = post {
        if (scoreGainHost === host) {
            scoreGainHost = null
            publish(state.value.copy(scoreGains = emptyList()), false)
        }
    }
    /** Actor-confined claim before presentation: recreation cannot replay an acknowledged award. */
    suspend fun claimScoreGains(host: Any): List<ScoreGainEvent> {
        val receipt = CompletableDeferred<List<ScoreGainEvent>>()
        if (closed.get()) return emptyList()
        val sent = messages.trySend {
            val claimed = if (scoreGainHost === host) state.value.scoreGains else emptyList()
            if (claimed.isNotEmpty()) publish(state.value.copy(scoreGains = emptyList()), false)
            receipt.complete(claimed)
        }
        if (sent.isFailure) return emptyList()
        val cleanup = controlJob.invokeOnCompletion { receipt.complete(emptyList()) }
        return try { receipt.await() } finally { cleanup.dispose() }
    }

    private data class Work(
        val generation: Long,
        val attempt: Long,
        val header: CommandHeader? = null,
        val selection: LastGameSettings? = null,
        val command: EngineCommand? = null,
        val rankChoice: GameChoice? = null,
        val step: GameStep = GameStep.Engine,
        val continuation: InputContext? = null,
        val exactOnly: Boolean = false,
        val finishing: Boolean = false,
        val answerNanos: Long? = null,
        val startingResources: StartingResources = StartingResources(),
    )
    private data class Outcome(val result: EngineResult? = null, val error: Exception? = null, val chosen: ValidatedCandidate? = null)

    private val answers = AnswerTimer()
    private var partyRewards: PartyRewards? = null
    private var modeParty: ModePartyStatistics? = null
    private val modeClock = ModeActiveClock()
    private var completionResults: SessionResults? = null
    private var finalRecords: Lazy<Milestones>? = null
    private var foreground = true
    private var eventTime = Long.MIN_VALUE

    init {
        control.launch { for (message in messages) if (!closed.get()) message() }
        control.launch {
            for (intent in settingsWrites) {
                currentCoroutineContext().ensureActive()
                val failure = try {
                    if (intent.language) settingsRepository.setLanguage(intent.target.language)
                    else settingsRepository.setDifficulty(intent.target.difficulty)
                    null
                }
                    catch (cancelled: CancellationException) { if (!currentCoroutineContext().isActive) throw cancelled; cancelled }
                    catch (failure: Exception) { failure }
                post {
                    if (state.value.selectionVersion == intent.version) {
                        publish(state.value.copy(settingsChange = if (failure == null) SettingsChange.Idle
                            else SettingsChange.Failed(intent.version, intent.target, failure)), false)
                    }
                }
            }
        }
        controlJob.invokeOnCompletion { close() }
        post {
            observeSettings()
            if (canResetAchievements) runReset(false)
        }
    }

    private val boosterRules = runtimeFactory.boosterRules()
    private val survivalRules = runtimeFactory.survivalRules()
    // Capture the input instant before waiting in the actor queue. Chained work stays paused.
    private fun post(action: suspend () -> Unit) {
        val at = nanoTime()
        if (!closed.get()) messages.trySend {
            eventTime = maxOf(eventTime, at)
            expireSurvivalIfDue()
            action()
        }
    }

    private fun scheduleSurvivalDeadline(value: AppSessionState) {
        val booster = value.booster
        val deadline = if (booster?.survival == true && booster.running)
            eventTime + booster.remainingNanos(eventTime) else null
        if (deadline == survivalDeadline && survivalWait?.isActive == true) return
        survivalWait?.cancel()
        survivalDeadline = deadline
        survivalWait = deadline?.let { due ->
            control.launch {
                val remaining = (due - nanoTime()).coerceAtLeast(0L)
                delay((remaining + 999_999L) / 1_000_000L)
                post {
                    if (survivalDeadline == due) {
                        survivalWait = null
                        scheduleSurvivalDeadline(state.value)
                    }
                }
            }
        }
    }

    private suspend fun expireSurvivalIfDue() {
        val before = state.value
        val booster = before.booster ?: return
        if (!booster.survival || !booster.running || booster.remainingNanos(eventTime) > 0L ||
            !before.canSubmit || active != null || retrySave != null) return
        val session = before.session ?: return
        val header = CommandHeader(newId(), session.sessionId, session.revision)
        val work = Work(epoch.get(), ++sequence, header, command = EngineCommand.LoseLife(header))
        publish(before.copy(operation = OperationPhase.Executing, operationId = work.attempt))
        persistOrRetry {
            if (storage != null) replaceSaved(checkpoint(state.value))
            launch(work)
        }
    }

    fun setForeground(visible: Boolean) = post {
        foreground = visible
        publish(state.value, false)
    }

    internal fun attachSavedGames(store: SavedPartyStore) = post {
        storage = store
        // Complete the legacy cleanup and any previously confirmed reset before restoring a party.
        if (state.value.achievementReset == AchievementReset.Ready) readSavedGame()
        else publish(state.value.copy(readingSavedGame = true), false)
    }

    private suspend fun readSavedGame() {
        publish(state.value.copy(readingSavedGame = true), false)
        persistOrRetry {
            val entry = withContext(saveDispatcher) { requireNotNull(storage).read() }
            storeVersion = entry.version
            saved = entry.party
            if (entry.party?.obsoleteTimedParty == true) replaceSaved(null)
            saved?.takeIf { it.finishConfirmed }?.let { completeInterruptedExit(it) }
            publish(state.value.copy(readingSavedGame = false, savedGameSummary = saved?.menuSummary, unreadableSavedGame = entry.unreadable,
                operation = OperationPhase.Idle, problem = null, operationId = null))
        }
    }

    private suspend fun persistOrRetry(action: suspend () -> Unit) {
        try {
            retrySave = null
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            retrySave = action
            publish(state.value.copy(operation = OperationPhase.Failed, operationId = ++sequence,
                problem = SessionProblem.SourceFailure(failure)))
        }
    }

    private suspend fun replaceSaved(next: SavedParty?) {
        val store = storage
        if (store != null) storeVersion = withContext(saveDispatcher) { store.replace(storeVersion, next) }
        saved = next
    }

    private suspend fun completeInterruptedExit(party: SavedParty) {
        check(party.finishConfirmed)
        if (chains?.completedReward(party.engine.sessionId) != null) {
            replaceSaved(null)
            return
        }
        val session = withContext(saveDispatcher) {
            val config = party.engine.config
            val signal = OperationCancellation()
            val opened = runtimeFactory.open(LastGameSettings(config.difficulty, config.language), signal)
            try { opened.restore(party.engine, signal) } finally { opened.close() }
        }
        val records = milestonesFor(session.history.moves, session.countryCounts.size, session.humanScore, party.fastestNanos)
        achievementWrites.withLock { storeCompletion(session, records, party.rewards, party.modeStatistics) }
        replaceSaved(null)
    }

    private suspend fun storeCompletion(session: GameSession, records: Milestones, progress: PartyRewards?,
        mode: ModePartyStatistics?): SessionResults? {
        val length = session.completedChainLength
        val rules = chains?.xpRules
        val outcome = progress?.finishOutcome
        if (progress != null && outcome != null && rules != null) {
            val reward = rules.reward(session.humanScore, session.config.difficulty, outcome,
                progress.bonuses, progress.baseline, records)
            val achievements = mode?.achievements?.let {
                AchievementResult(it, AchievementCities.from(session, rules.continents), session.survival?.lives)
            }
            return chains.complete(session.sessionId, progress.resetVersion, reward, length, session.countryCounts, records,
                mode?.result(session), achievements)
        }
        if (length != null) statistics?.append(session.sessionId, length, session.countryCounts, records)
        return null
    }

    private fun checkpoint(value: AppSessionState): SavedParty {
        val session = requireNotNull(value.session)
        val remaining = boosterAfter(value, session).remaining(eventTime)
        val duration = if (session.history.moves.size == state.value.session?.history?.moves?.size)
            answers.duration(eventTime) else null
        val engineState = saved?.engine?.takeIf { it.sessionId == session.sessionId && it.revision == session.revision }
            ?: SessionCheckpoint.from(session)
        return SavedParty(engineState, value.draft, cursorStart.coerceIn(0, value.draft.length),
            cursorEnd.coerceIn(0, value.draft.length), imeOpen, remaining.units, remaining.carryNanos,
            duration, answers.best, value.game.hint?.cityId, value.game.silentAiReply,
            message = SavedMessage.from(value.game.message), rewards = partyRewards, modeStatistics = currentModeStatistics())
    }

    private fun currentModeStatistics() = modeParty?.copy(activeNanos = modeClock.duration(eventTime))

    fun editorPosition(start: Int, end: Int, keyboard: Boolean) = post {
        if (!state.value.paused && state.value.route == SessionRoute.Game) {
            cursorStart = start
            cursorEnd = end
            imeOpen = keyboard
        }
    }

    fun pauseGame() = post { pauseNow() }

    private suspend fun pauseNow() {
        val before = state.value
        if (before.session == null || before.paused || before.completion?.canDecide == false) return
        suspendedDialog = before.completion
        if (active?.command is EngineCommand.MakeAiMove) {
            cancelAiWait()
            cancellation.getAndSet(null)?.cancel()
            active = null
            retry = null
            scheduledAi.clear()
        }
        val generation = if (active == null) epoch.incrementAndGet() else epoch.get()
        publish(before.copy(paused = true, generation = generation, resumeEditor = null, scoreGains = emptyList(),
            completion = null, exitRequest = null,
            operation = if (active == null) OperationPhase.Idle else before.operation))
        if (retrySave == null) persistOrRetry { replaceSaved(checkpoint(state.value)) }
    }

    fun background() = post {
        foreground = false
        if (state.value.operation == OperationPhase.Starting && active?.selection != null && saved != null) {
            cancellation.getAndSet(null)?.cancel()
            worker.execute { disposeRuntime() }
            returnToMenu()
            return@post
        }
        if (state.value.operation == OperationPhase.Starting) pauseOpening = true
        pauseNow()
        publish(state.value, false)
    }

    fun resumeGame() = post {
        if (state.value.route !in setOf(SessionRoute.Game, SessionRoute.Menu)) return@post
        if (state.value.route == SessionRoute.Game && !state.value.paused) return@post
        if (retrySave != null && state.value.paused) {
            persistOrRetry(requireNotNull(retrySave))
            if (retrySave != null || !state.value.paused) return@post
        }
        if (active != null) { resumeWhenSettled = true; return@post }
        resumeNow()
    }

    private suspend fun resumeNow() {
        val party = saved ?: return
        val before = state.value
        val generation = epoch.incrementAndGet()
        publish(before.copy(operation = OperationPhase.Starting, generation = generation, problem = null))
        val response = CompletableDeferred<Result<GameSession>>()
        val signal = OperationCancellation()
        cancellation.set(signal)
        worker.execute {
            val restored = runCatching {
                disposeRuntime()
                val config = party.engine.config
                val opened = runtimeFactory.open(LastGameSettings(config.difficulty, config.language), signal)
                runtime = opened
                val checkpoint = party.engine.copy(config = config.copy(hintCostPoints = opened.config.hintCostPoints))
                if (party.engine.revision == 0L && party.engine.moves.isEmpty()) {
                    check(opened.config == checkpoint.config)
                    val resources = StartingResources(checkpoint.actions.stock, checkpoint.survival?.lives)
                    val opening = opened.execute(EngineCommand.Start(CommandHeader(newId(), party.engine.sessionId, 0),
                        opened.config, resources), signal)
                    requireNotNull((opening as? EngineResult.Applied)?.snapshot)
                } else opened.restore(checkpoint, signal)
            }
            if (restored.isFailure) runCatching { disposeRuntime() }
            response.complete(restored)
        }
        val result = response.await()
        val session = result.getOrElse {
            retrySave = { resumeNow() }
            publish(before.copy(operation = OperationPhase.Failed, operationId = ++sequence,
                problem = SessionProblem.SourceFailure(it as? Exception ?: IllegalStateException(it))))
            return
        }
        if (session.revision != party.engine.revision ||
            session.config.hintCostPoints != party.engine.config.hintCostPoints
        ) {
            try { replaceSaved(party.copy(engine = SessionCheckpoint.from(session))) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                retrySave = { resumeNow() }
                publish(before.copy(operation = OperationPhase.Failed, operationId = ++sequence,
                    problem = SessionProblem.SourceFailure(failure)))
                return
            }
        }
        val rewardStore = chains?.takeIf { it.xpRules != null }
        if (rewardStore != null) {
            try {
                val (version, baseline) = rewardStore.rewardBaseline()
                partyRewards = party.rewards?.let {
                    if (it.resetVersion == version) it else it.copy(resetVersion = version, baseline = baseline)
                } ?: PartyRewards.recoverLegacy(session, version, requireNotNull(rewardStore.xpRules))
                party.modeStatistics?.let { rewardStore.registerModeStart(session.sessionId, session.config.difficulty, it.generation) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                retrySave = { resumeNow() }
                publish(before.copy(operation = OperationPhase.Failed, operationId = ++sequence,
                    problem = SessionProblem.SourceFailure(failure)))
                return
            }
        }
        modeParty = party.modeStatistics
        modeClock.restore(modeParty?.activeNanos ?: 0)
        cancellation.set(null)
        val candidate = session.pendingChoice?.candidates?.find { it.cityId == party.correctedId }
        val hint = candidate?.let { GameHint(generation, requireNotNull(session.pendingChoice).token, 0,
            it.cityId, it.playedName) } ?: session.actions.textHint
            ?.takeIf { it.cityId == party.correctedId && it.input == party.draft }
            ?.let { GameHint(generation, null, 0, it.cityId, it.name) }
        val booster = ScoreBooster.restore(boosterRules, ScoreBooster.Remaining(party.boosterUnits, party.boosterCarry),
            session.survival != null)
        cursorStart = party.selectionStart
        cursorEnd = party.selectionEnd
        imeOpen = party.keyboardOpen
        val editor = DraftCursorRequest(++sequence, session.sessionId, 0, party.draft, cursorStart, cursorEnd, imeOpen)
        answers.restore(session.sessionId, session.history.moves.size, party.answerNanos, party.fastestNanos)
        scheduledAi.clear()
        val dialog = suspendedDialog
        suspendedDialog = null
        publish(before.copy(route = SessionRoute.Game, session = session, generation = generation, paused = false,
            savedGameSummary = party.menuSummary, draft = party.draft, draftVersion = 0, checkingCity = false,
            game = GamePresentation(hint = hint, silentAiReply = party.silentReply, message = party.message?.restore()),
            resumeEditor = editor, operation = OperationPhase.Idle, operationId = null,
            booster = booster, exitRequest = null, completion = dialog, problem = null))
        when {
            session.status == GameStatus.AppTurn -> scheduleAiReply()
            session.pendingChoice != null && hint == null -> launch(Work(generation, ++sequence,
                rankChoice = session.pendingChoice, step = GameStep.Ranking))
            else -> readyExit()
        }
    }

    private fun leavePaused() {
        worker.execute { disposeRuntime() }
        returnToMenu()
    }

    private fun multiplier() = state.value.booster?.level(eventTime) ?: 1
    private fun publish(value: AppSessionState, invalidateActions: Boolean = true) {
        val next = if (value.paused || value.route != SessionRoute.Game || value.completion != null || value.exitRequest != null)
            value.copy(scoreGains = emptyList()) else value
        if (next.session?.sessionId != state.value.session?.sessionId) {
            scoreGainHost = null
            finalRecords = null
        }
        if (next.paused || next.route != SessionRoute.Game || next.completion != null || next.exitRequest != null ||
            next.session?.sessionId != state.value.session?.sessionId) historyLinks.clear()
        val playerTime = next.route == SessionRoute.Game && next.canSubmit && !historyQuestion &&
            (next.session?.survival == null || !next.game.letterDialog)
        answers.update(next.session?.sessionId, next.session?.history?.moves?.size ?: 0,
            playerTime, foreground && !next.paused, eventTime)
        val status = next.session?.status
        modeClock.update(modeParty != null && foreground && next.route == SessionRoute.Game && !next.paused &&
            next.exitRequest == null && next.completion == null && !historyQuestion && !next.game.letterDialog &&
            status != null && status !is GameStatus.Finished && status != GameStatus.AwaitingFinishOrContinue, eventTime)
        val booster = next.session?.let { session ->
            boosterAfter(next, session).active(foreground && playerTime, eventTime)
        }
        if (!closed.get()) {
            val updated = next.copy(booster = booster, actionToken = if (invalidateActions) ++sequence else next.actionToken)
            mutableState.value = updated
            scheduleSurvivalDeadline(updated)
        }
    }

    private fun boosterAfter(next: AppSessionState, session: GameSession): ScoreBooster {
        val previous = state.value.session
        var clock = next.booster ?: ScoreBooster(boosterRules, session.survival != null)
        if (previous?.sessionId == session.sessionId && previous !== session) {
            val beforeLives = previous.survival?.lives
            val afterLives = session.survival?.lives
            if (beforeLives != null && afterLives != null && afterLives in 1 until beforeLives)
                return ScoreBooster(boosterRules, true)
            if (previous.paidHint == null && session.paidHint != null) clock = clock.penalize(eventTime)
            if (session.history.moves.size > previous.history.moves.size &&
                session.history.moves.last().let { it.player == Player.Human && it.points > 0 }) {
                clock = clock.reward(eventTime)
            }
        }
        return clock
    }
    private fun matches(context: InputContext) = state.value.inputContext == context

    fun retrySettings() = post { observeSettings() }

    internal fun clearAchievements() = post {
        if (canResetAchievements && state.value.route == SessionRoute.Scores &&
            state.value.achievementReset == AchievementReset.Ready) runReset(true)
    }

    internal fun retryAchievementReset() = post {
        when (state.value.achievementReset) {
            AchievementReset.CheckFailed -> runReset(false)
            AchievementReset.ClearFailed -> runReset(true)
            else -> Unit
        }
    }

    private fun runReset(requested: Boolean) {
        val phase = if (requested) AchievementReset.Clearing else AchievementReset.Checking
        publish(state.value.copy(achievementReset = phase), false)
        control.launch(saveDispatcher) {
            try {
                achievementWrites.withLock {
                    if (!requested) removeLegacyRecords()
                    checkNotNull(chains).reset(requested)
                }
                post {
                    if (requested) statisticsReads?.cleared()
                    publish(state.value.copy(achievementReset = AchievementReset.Ready), false)
                    if (state.value.readingSavedGame) readSavedGame()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                val error = if (requested) AchievementReset.ClearFailed else AchievementReset.CheckFailed
                post { publish(state.value.copy(achievementReset = error), false) }
            }
        }
    }

    fun openScores(menuContext: Long) = post {
        if (state.value.canOpenScores && state.value.menuContext == menuContext) publish(state.value.copy(route = SessionRoute.Scores, menuContext = menuContext + 1))
    }
    fun openAbout(menuContext: Long) = post {
        if (state.value.canOpenAbout && state.value.menuContext == menuContext) publish(state.value.copy(route = SessionRoute.About, menuContext = menuContext + 1))
    }
    fun backToMenu(menuContext: Long) = post {
        if (state.value.canReturnToMenu && state.value.menuContext == menuContext)
            publish(state.value.copy(route = SessionRoute.Menu, resultsLanguage = null, results = null,
                menuContext = menuContext + 1))
    }

    fun changeDifficulty(direction: Int, menuContext: Long) = post {
        val before = state.value
        if (!before.canChangeDifficulty || before.menuContext != menuContext || direction !in listOf(-1, 1)) return@post
        val current = requireNotNull(before.selectedSettings)
        val modes = Difficulty.entries
        val next = modes.getOrNull(modes.indexOf(current.difficulty) + direction) ?: return@post
        writeSettings(current.copy(difficulty = next))
    }
    fun changeLanguage(direction: Int, menuContext: Long) = post {
        val before = state.value
        if (!before.canStart || before.menuContext != menuContext || direction !in listOf(-1, 1)) return@post
        val current = requireNotNull(before.selectedSettings)
        val next = before.availableLanguages.getOrNull(before.availableLanguages.indexOf(current.language) + direction) ?: return@post
        writeSettings(current.copy(language = next), language = true)
    }

    private fun writeSettings(target: LastGameSettings, language: Boolean = false) {
        latestWriteLanguage = language
        val version = state.value.selectionVersion + 1
        publish(state.value.copy(selectedSettings = target, selectionVersion = version, settingsChange = SettingsChange.Saving(version, target)))
        settingsWrites.trySend(SettingsWrite(version, target, language))
    }
    fun retrySettingsChange(id: Long) = post {
        val failed = state.value.settingsChange as? SettingsChange.Failed
        if (failed?.id == id && id == state.value.selectionVersion && state.value.route == SessionRoute.Menu && state.value.canNavigateMenu)
            writeSettings(requireNotNull(state.value.selectedSettings), latestWriteLanguage)
    }

    private fun observeSettings() {
        settingsJob?.cancel()
        val attempt = ++settingsAttempt
        publish(state.value.copy(settings = SourceState.Loading), false)
        settingsJob = control.launch {
            try { settingsRepository.settings.collect { stored -> post {
                val value = stored.copy(language = stored.language.takeIf { it in state.value.availableLanguages } ?: state.value.availableLanguages.first())
                if (attempt == settingsAttempt) {
                    publish(state.value.copy(settings = SourceState.Ready(value),
                        selectedSettings = if (state.value.selectionVersion == 0L) value else state.value.selectedSettings), false)
                }
            } } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { post { if (attempt == settingsAttempt) publish(state.value.copy(settings = SourceState.Error(failure)), false) } }
        }
    }
    fun cancelReplacement() = post { publish(state.value.copy(confirmingReplacement = false), false) }

    fun start(menuContext: Long, replace: Boolean = false) = post {
        val before = state.value
        if (!before.canStart || menuContext != before.menuContext) return@post
        if ((before.hasSavedGame || before.unreadableSavedGame) && !replace) {
            publish(before.copy(confirmingReplacement = true), false)
            return@post
        }
        if (replace && !before.confirmingReplacement) return@post
        pauseOpening = false
        val selection = requireNotNull(before.selectedSettings)
        com.cosmicpickle.citychain.diagnostics.StartupProfiling.begin(selection.language.code)
        val generation = epoch.incrementAndGet()
        publish(before.copy(generation = generation, confirmingReplacement = false, menuContext = menuContext + 1, draft = "", draftVersion = 0, problem = null, game = GamePresentation()))
        val start = Work(generation, ++sequence, CommandHeader(newId(), newId(), 0), selection)
        persistOrRetry {
            val baseline = chains?.takeIf { it.xpRules != null }?.rewardBaseline()
            val work = start.copy(startingResources = baseline?.startingRewards.orEmpty().openingResources(survivalRules))
            partyRewards = baseline?.let { PartyRewards(it.generation, it.milestones) }
            modeParty = partyRewards?.let { ModePartyStatistics(it.resetVersion, achievements = PartyAchievements()) }
            modeClock.restore(0)
            if (storage == null || saved != null || before.unreadableSavedGame) launch(work) else prepareOpening(work)
        }
    }

    private suspend fun prepareOpening(work: Work) {
        publish(state.value.copy(operation = OperationPhase.Starting))
        val signal = OperationCancellation()
        cancellation.set(signal)
        val opened = CompletableDeferred<Result<SessionConfig>>()
        worker.execute {
            opened.complete(runCatching {
                disposeRuntime()
                runtimeFactory.open(requireNotNull(work.selection), signal).also { runtime = it }.config
            })
        }
        val config = opened.await().getOrElse {
            retrySave = { prepareOpening(work) }
            publish(state.value.copy(operation = OperationPhase.Failed, operationId = work.attempt,
                problem = SessionProblem.SourceFailure(it as? Exception ?: IllegalStateException(it))))
            return
        }
        persistOrRetry {
            val initial = GameSession.newGame(requireNotNull(work.header).sessionId, config, survivalRules,
                resources = work.startingResources, actionRewards = runtimeFactory.actionRewards())
            val reserve = ScoreBooster(boosterRules, initial.survival != null).remaining(eventTime)
            replaceSaved(SavedParty(SessionCheckpoint.from(initial), boosterUnits = reserve.units,
                boosterCarry = reserve.carryNanos, rewards = partyRewards, modeStatistics = modeParty))
            launch(work)
        }
    }

    fun changeDraft(text: String) = post {
        editDraft(text)
    }
    private fun editDraft(text: String) {
        val before = state.value
        val failedInput = before.operation == OperationPhase.Failed && before.session?.status == GameStatus.HumanTurn && before.exitRequest == null && before.completion == null
        if (!before.paused && retrySave == null && (before.canEdit || failedInput)) {
            val cancelling = before.game.step == GameStep.CancellingChoice
            if (!cancelling) retry = null
            publish(before.copy(draft = text, draftVersion = before.draftVersion + 1,
                problem = if (cancelling) before.problem else null,
                operation = if (cancelling) before.operation else OperationPhase.Idle,
                operationId = if (cancelling) before.operationId else null,
                game = before.game.copy(hint = null, message = null)))
            if (!cancelling && before.session?.pendingChoice != null) cancelPending()
        }
    }
    fun tapHint(hint: GameHint) = post {
        val current = state.value
        if (current.canEdit && current.game.hint == hint && hint.generation == epoch.get() &&
            current.session?.pendingChoice?.token == hint.token && current.draftVersion == hint.draftVersion) {
            partyRewards = partyRewards?.copy(textHintCityId = hint.cityId)
            editDraft(hint.playedName)
            val edited = state.value
            publish(edited.copy(game = edited.game.copy(cursorRequest = DraftCursorRequest(
                ++sequence, requireNotNull(edited.session).sessionId, edited.draftVersion, edited.draft))), false)
        }
    }
    private fun cancelPending(continuation: InputContext? = null, exactOnly: Boolean = false) {
        val snapshot = requireNotNull(state.value.session)
        val header = CommandHeader(newId(), snapshot.sessionId, snapshot.revision)
        launch(Work(epoch.get(), ++sequence, header, command = EngineCommand.CancelChoice(header, snapshot.pendingChoice!!.token),
            step = GameStep.CancellingChoice, continuation = continuation, exactOnly = exactOnly,
            answerNanos = answers.duration(eventTime)))
    }
    fun requestCityHint(context: InputContext) = post {
        if (matches(context) && state.value.canSubmit) withInputCheckpoint { command { EngineCommand.RequestCityHint(it) } }
    }

    fun submit(context: InputContext) = submit(context, exactOnly = false)

    fun submit(context: InputContext, exactOnly: Boolean) = post {
        if (matches(context) && state.value.canSubmit) withInputCheckpoint {
            if (state.value.session?.pendingChoice != null) cancelPending(context, exactOnly)
            else command { EngineCommand.Submit(it, state.value.draft, multiplier(), exactOnly) }
        }
    }

    fun useAction(context: InputContext, action: GameAction) = post {
        val before = state.value
        if (!matches(context) || !before.canUseAction(action)) return@post
        withInputCheckpoint {
            command { header ->
                when (action) {
                    GameAction.Skip -> EngineCommand.SkipTurn(header)
                    GameAction.TextHint -> EngineCommand.RequestTextHint(header, before.draft)
                    GameAction.ChangeLetter -> EngineCommand.OfferLetters(header)
                    GameAction.Joker -> EngineCommand.UseJoker(header)
                }
            }
        }
    }

    fun chooseActionLetter(context: InputContext, letter: Char) = post {
        val before = state.value
        if (!matches(context) || !before.game.letterDialog || !before.canSubmit ||
            before.session?.actions?.letters?.contains(letter) != true) return@post
        withInputCheckpoint {
            command(before.copy(game = before.game.copy(letterDialog = false))) {
                EngineCommand.ChangeLetter(it, letter)
            }
        }
    }

    fun dismissActionLetters() = post {
        val before = state.value
        if (before.game.letterDialog) publish(before.copy(game = before.game.copy(letterDialog = false)))
    }
    private suspend fun withInputCheckpoint(action: () -> Unit) {
        val before = state.value
        persistOrRetry {
            if (storage != null) replaceSaved(checkpoint(before))
            action()
        }
    }
    fun confirm(context: InputContext, token: ChoiceToken, cityId: String) = post {
        if (matches(context) && state.value.canConfirm && state.value.session?.pendingChoice?.token == token) {
            command { EngineCommand.Confirm(it, token, cityId, multiplier()) }
        }
    }
    fun cancelChoice(context: InputContext, token: ChoiceToken) = post {
        if (matches(context) && state.value.canConfirm && state.value.session?.pendingChoice?.token == token) command { EngineCommand.CancelChoice(it, token) }
    }
    fun continueGame(context: InputContext) = post {
        if (matches(context) && state.value.canContinue) {
            publish(state.value.copy(completion = null, exitRequest = null))
            command { EngineCommand.Continue(it) }
        }
    }
    fun finishGame(context: InputContext) = post {
        if (matches(context) && state.value.canFinish) {
            publish(state.value.copy(completion = null))
            command { EngineCommand.Finish(it) }
        }
    }
    private fun command(base: AppSessionState = state.value, answerNanos: Long? = answers.duration(eventTime), build: (CommandHeader) -> EngineCommand) {
        val snapshot = requireNotNull(base.session)
        val header = CommandHeader(newId(), snapshot.sessionId, snapshot.revision)
        launch(Work(epoch.get(), ++sequence, header, command = build(header), answerNanos = answerNanos), base)
    }

    private fun launch(work: Work, base: AppSessionState = state.value) {
        active = work
        retry = null
        val signal = OperationCancellation()
        val checking = work.command is EngineCommand.Submit || work.command is EngineCommand.Confirm ||
            work.rankChoice != null || work.continuation != null
        val game = if (checking) base.game.copy(hint = null, message = null) else base.game
        publish(base.copy(checkingCity = checking, operation = if (work.selection != null) OperationPhase.Starting else OperationPhase.Executing,
            operationId = work.attempt, problem = null, game = game.copy(step = work.step)))
        synchronized(lifetime) {
            if (closed.get()) return
            cancellation.set(signal)
            worker.execute {
                val outcome = try {
                    signal.throwIfCancelled()
                    if (work.rankChoice != null) {
                        val current = requireNotNull(runtime)
                        Outcome(chosen = CandidatePolicy.choose(work.rankChoice,
                            current.readGameplay(work.rankChoice.candidates.map { it.cityId }, signal), current.config.language))
                    } else {
                    val result = if (work.selection != null) {
                        if (runtime == null) runtime = runtimeFactory.open(work.selection, signal)
                        val current = requireNotNull(runtime)
                        current.execute(EngineCommand.Start(requireNotNull(work.header), current.config, work.startingResources), signal)
                    } else requireNotNull(runtime).execute(requireNotNull(work.command), signal)
                    if (work.selection != null && result !is EngineResult.Applied && result !is EngineResult.AlreadyApplied) disposeRuntime()
                    Outcome(result = result)
                    }
                } catch (failure: Exception) {
                    if (work.selection != null) {
                        try { disposeRuntime() } catch (cleanup: Exception) { failure.addSuppressed(cleanup) }
                    }
                    Outcome(error = failure)
                }
                deliverResult { post { completed(work, outcome) } }
            }
        }
    }

    private fun scheduleAiReply() {
        val snapshot = requireNotNull(state.value.session)
        val header = CommandHeader(newId(), snapshot.sessionId, snapshot.revision)
        val work = Work(epoch.get(), ++sequence, header, command = EngineCommand.MakeAiMove(header))
        active = work
        retry = null
        publish(state.value.copy(operation = OperationPhase.Executing, operationId = work.attempt,
            problem = null, game = state.value.game.copy(step = GameStep.WaitingForAi)))
        aiWait = control.launch {
            aiReplyDelay.await()
            // Re-enter the actor: release may already have queued ahead of this callback.
            post {
                val current = state.value
                if (!closed.get() && epoch.get() == work.generation && active === work &&
                    current.route == SessionRoute.Game && current.session?.sessionId == header.sessionId &&
                    current.session.revision == header.expectedRevision && current.session.status == GameStatus.AppTurn) {
                    aiWait = null
                    launch(work)
                }
            }
        }
    }

    private fun cancelAiWait() {
        aiWait?.cancel()
        aiWait = null
    }

    private suspend fun completed(work: Work, outcome: Outcome) {
        if (work.generation != epoch.get() || active?.attempt != work.attempt) return
        active = null
        cancellation.set(null)
        val failure = outcome.error
        if (failure != null || outcome.result is EngineResult.Failed) {
            retry = work
            val problem = if (outcome.result is EngineResult.Failed) SessionProblem.Failed(outcome.result.failure)
                else if (failure is CancellationException) null else SessionProblem.SourceFailure(requireNotNull(failure))
            publish(state.value.copy(checkingCity = false, operation = if (failure is CancellationException) OperationPhase.Cancelled else OperationPhase.Failed,
                operationId = work.attempt, problem = problem,
                completion = if (work.finishing) state.value.completion?.copy(phase = CompletionPhase.FinalizeFailed,
                    error = com.cosmicpickle.citychain.session.CompletionError.Finalize) else state.value.completion))
            if (state.value.paused) settlePause()
            return
        }
        if (work.rankChoice != null) {
            val choice = work.rankChoice
            if (state.value.session?.pendingChoice?.token != choice.token) return
            val chosen = requireNotNull(outcome.chosen)
            if (choice.matchKind == MatchKind.Exact) {
                val snapshot = requireNotNull(state.value.session)
                val header = CommandHeader(newId(), snapshot.sessionId, snapshot.revision)
                launch(Work(epoch.get(), ++sequence, header, command = EngineCommand.Confirm(header, choice.token, chosen.cityId, multiplier()), step = GameStep.AutoConfirm, answerNanos = work.answerNanos))
            } else {
                val resolved = state.value.copy(checkingCity = false, operation = OperationPhase.Idle, operationId = null,
                    game = state.value.game.copy(step = GameStep.Idle, hint = GameHint(work.generation, choice.token,
                    state.value.draftVersion, chosen.cityId, chosen.playedName)))
                persistOrRetry {
                    if (storage != null) replaceSaved(checkpoint(resolved))
                    publish(resolved)
                    if (resolved.paused) settlePause() else readyExit()
                }
            }
            return
        }
        val result = requireNotNull(outcome.result)
        if (work.selection != null) com.cosmicpickle.citychain.diagnostics.StartupProfiling.mark("engine_result_delivered")
        val previous = state.value.session
        val snapshot = result.snapshot ?: state.value.session
        val humanMove = snapshot?.history?.moves?.drop(previous?.history?.moves?.size ?: 0)
            ?.firstOrNull { it.player == Player.Human }
        if (humanMove?.isIndependentAnswer == true) answers.accept(work.answerNanos)
        val acceptedHuman = humanMove != null
        if (humanMove != null) {
            modeParty = modeParty?.accept(previous, snapshot, humanMove, modeClock.duration(eventTime))
        }
        val lifeLost = work.command is EngineCommand.LoseLife && snapshot?.survival != previous?.survival
        if (snapshot != null) {
            modeParty = modeParty?.let { mode ->
                mode.copy(achievements = mode.achievements?.advance(previous, snapshot, humanMove, work.answerNanos))
            }
        }
        val skipApplied = work.command is EngineCommand.SkipTurn && snapshot?.revision != previous?.revision
        val xpRules = chains?.xpRules
        if (snapshot != null && xpRules != null) {
            partyRewards = partyRewards?.advance(xpRules, previous, snapshot, humanMove, work.answerNanos,
                streakInterrupted = lifeLost || skipApplied)
        }
        // The engine clears the paid hint when it appends the move.
        val usedHint = humanMove != null && humanMove.cityId == previous?.paidHint?.cityId
        val hintResult = work.command is EngineCommand.RequestCityHint &&
            (result is EngineResult.Applied || result is EngineResult.AlreadyApplied)
        val textHintResult = work.command is EngineCommand.RequestTextHint &&
            (result is EngineResult.Applied || result is EngineResult.AlreadyApplied)
        val textHint = snapshot?.actions?.textHint?.takeIf {
            textHintResult && it.input == state.value.draft
        }?.let { GameHint(work.generation, null, state.value.draftVersion, it.cityId, it.name) }
        val offeredLetters = work.command is EngineCommand.OfferLetters && snapshot?.actions?.letters?.isNotEmpty() == true &&
            (result is EngineResult.Applied || result is EngineResult.AlreadyApplied) && !state.value.paused
        val suggestedName = if (hintResult) snapshot?.paidHint?.name else null
        val draft = suggestedName ?: if (acceptedHuman || lifeLost) "" else state.value.draft
        val draftVersion = state.value.draftVersion + if (suggestedName != null || acceptedHuman || lifeLost) 1 else 0
        if (lifeLost) {
            cursorStart = 0
            cursorEnd = 0
        }
        // Publish the next work and its snapshot together so chained validation never exposes editable input.
        val resolved = state.value.copy(checkingCity = false, session = snapshot, unreadableSavedGame = false,
            route = if (snapshot != null) SessionRoute.Game else SessionRoute.Menu,
            scoreGains = state.value.scoreGains + if (scoreGainHost != null &&
                (result is EngineResult.Applied || result is EngineResult.AlreadyApplied)) newScoreGains(previous, snapshot) else emptyList(),
            operation = OperationPhase.Idle, operationId = null,
            problem = if (result is EngineResult.Rejected) SessionProblem.Rejected(result.reason) else null,
            draft = draft, draftVersion = draftVersion,
            game = state.value.game.copy(step = GameStep.Idle, hint = textHint, letterDialog = offeredLetters,
                cursorRequest = if (suggestedName != null || lifeLost) DraftCursorRequest(++sequence, requireNotNull(snapshot).sessionId, draftVersion, draft)
                    else state.value.game.cursorRequest,
                lastPlayerLetter = if (acceptedHuman || work.command is EngineCommand.SkipTurn) previous?.requiredFirstLetter
                    else state.value.game.lastPlayerLetter,
                silentAiReply = snapshot?.status == GameStatus.AppTurn &&
                    (usedHint || state.value.game.silentAiReply),
                messageId = if (result is EngineResult.Rejected || hintResult || textHintResult || acceptedHuman)
                    work.attempt else state.value.game.messageId,
                message = when {
                    result is EngineResult.Rejected -> feedback.rejected(result.reason)
                    hintResult -> if (suggestedName == null) GameMessage.HintExhausted else null
                    textHintResult -> if (textHint == null) feedback.rejected(EngineRejection.InvalidMove(RejectionReason.NoMatch)) else null
                    usedHint -> null
                    acceptedHuman -> feedback.accepted()
                    lifeLost -> null
                    else -> state.value.game.message
                }))
        if (work.finishing) {
            publish(resolved)
            if (result is EngineResult.Applied || result is EngineResult.AlreadyApplied) cleanupCompletion()
            else publish(state.value.copy(completion = state.value.completion?.copy(
                phase = CompletionPhase.FinalizeFailed, error = com.cosmicpickle.citychain.session.CompletionError.Finalize)))
            return
        }
        persistOrRetry { commitTransition(work, resolved, snapshot, result) }
    }

    private suspend fun commitTransition(work: Work, resolved: AppSessionState, snapshot: GameSession?, result: EngineResult) {
        if (snapshot?.completionReason == CompletionReason.LivesExhausted) {
            val terminal = resolved.copy(paused = false, exitRequest = null,
                completion = CompletionState(newId(), CompletionKind.Defeat, snapshot.humanScore, CompletionPhase.Finalizing))
            partyRewards = partyRewards?.copy(finishOutcome = SessionOutcome.Defeat)
            if (storage != null) replaceSaved(checkpoint(terminal).copy(finishConfirmed = true))
            publish(terminal)
            cleanupCompletion()
            return
        }
        if (snapshot != null && (storage != null || resolved.paused)) replaceSaved(checkpoint(resolved))
        if (work.selection != null && snapshot != null && snapshot.history.moves.isNotEmpty()) {
            modeParty?.let { chains?.registerModeStart(snapshot.sessionId, snapshot.config.difficulty, it.generation) }
        }
        if (state.value.paused || resolved.paused || (work.selection != null && pauseOpening)) {
            pauseOpening = false
            publish(resolved.copy(paused = true, generation = epoch.get(), checkingCity = false))
            settlePause()
            return
        }
        if (work.command is EngineCommand.CancelChoice && (result is EngineResult.Applied || result is EngineResult.AlreadyApplied)) {
            val context = work.continuation
            if (context != null && context.generation == epoch.get() && context.draftVersion == resolved.draftVersion &&
                context.sessionId == snapshot?.sessionId && snapshot.status == GameStatus.HumanTurn) {
                command(resolved, work.answerNanos) { EngineCommand.Submit(it, resolved.draft, multiplier(), work.exactOnly) }; return
            }
        }
        if ((result is EngineResult.Applied || result is EngineResult.AlreadyApplied) &&
            snapshot?.pendingChoice != null && work.command is EngineCommand.Submit) {
            launch(Work(epoch.get(), ++sequence, rankChoice = snapshot.pendingChoice, step = GameStep.Ranking, answerNanos = work.answerNanos), resolved); return
        }
        publish(resolved)
        if ((result is EngineResult.Applied || result is EngineResult.AlreadyApplied) && snapshot?.status == GameStatus.AppTurn &&
            scheduledAi.add(work.generation to snapshot.revision)) {
            scheduleAiReply()
        } else readyExit()
    }

    fun retryOperation(operationId: Long) = post {
        if (state.value.operationId == operationId && retrySave != null) {
            persistOrRetry(requireNotNull(retrySave))
            return@post
        }
        val work = retry
        if (work?.finishing == true) return@post
        if (work?.selection != null && state.value.route != SessionRoute.Menu) return@post
        if (work != null && work.attempt == operationId && work.generation == epoch.get() && active == null) {
            launch(work.copy(attempt = ++sequence))
        }
    }
    fun requestExit() = post {
        if (state.value.paused) {
            if (retrySave != null) return@post
            if (active == null) leavePaused() else leaveWhenSettled = true
            return@post
        }
        if (state.value.completion == null && state.value.exitRequest == null && (state.value.session != null || state.value.operation == OperationPhase.Starting)) {
            publish(state.value.copy(exitRequest = ExitRequest()))
            readyExit()
        }
    }
    private fun readyExit() {
        val current = state.value
        if (current.paused) return
        val session = current.session ?: return
        if (current.completion != null || current.operation != OperationPhase.Idle || session.status == GameStatus.AppTurn) return
        val kind = when {
            session.config.battle && session.result is GameResult.HumanWon -> CompletionKind.FullWin
            current.exitRequest != null -> CompletionKind.Exit
            session.status == GameStatus.AwaitingFinishOrContinue -> CompletionKind.LevelWin
            session.status is GameStatus.Finished -> CompletionKind.FullWin
            else -> return
        }
        publish(current.copy(exitRequest = current.exitRequest?.copy(ready = true), completion = CompletionState(
            newId(), kind, session.humanScore, battleVictory = kind == CompletionKind.LevelWin &&
                session.humanVictory == HumanVictoryReason.OpponentHealthDepleted)))
    }
    fun cancelExit() = post {
        val modal = state.value.completion
        if (modal != null) dismissCompletionNow(modal.id)
        else if (state.value.exitRequest != null) publish(state.value.copy(exitRequest = null))
    }

    fun dismissCompletion(id: String) = post { dismissCompletionNow(id) }
    private suspend fun dismissCompletionNow(id: String) {
        val modal = state.value.completion ?: return
        if (modal.id != id || !modal.canDecide) return
        if (modal.kind == CompletionKind.FullWin || modal.kind == CompletionKind.Defeat) { confirmCompletionNow(id); return }
        if (saved?.finishConfirmed == true) {
            try { replaceSaved(checkpoint(state.value)) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                publish(state.value.copy(completion = modal.copy(phase = CompletionPhase.IntentFailed, error = CompletionError.Intent)))
                return
            }
        }
        publish(state.value.copy(completion = null, exitRequest = null))
        when (state.value.session?.status) {
            GameStatus.AwaitingFinishOrContinue -> command { EngineCommand.Continue(it) }
            is GameStatus.Finished -> readyExit()
            else -> Unit
        }
    }
    fun confirmCompletion(id: String) = post { confirmCompletionNow(id) }
    private suspend fun confirmCompletionNow(id: String) {
        val modal = state.value.completion ?: return
        if (modal.id != id || !modal.canDecide) return
        publish(state.value.copy(completion = modal.copy(phase = CompletionPhase.Finalizing, error = null)))
        if (!recordFinishIntent()) return
        finalizeCompletion()
    }
    private fun finalizeCompletion() {
        val snapshot = state.value.session ?: return
        if (snapshot.status is GameStatus.Finished) { cleanupCompletion(); return }
        val header = CommandHeader(newId(), snapshot.sessionId, snapshot.revision)
        val command = if (snapshot.humanVictory != null) EngineCommand.Finish(header) else EngineCommand.Surrender(header)
        launch(Work(epoch.get(), ++sequence, header, command = command, finishing = true))
    }
    fun retryCompletion(id: String) = post {
        val modal = state.value.completion ?: return@post
        if (modal.id != id) return@post
        if (modal.phase == CompletionPhase.IntentFailed) { confirmCompletionNow(id); return@post }
        if (modal.phase != CompletionPhase.FinalizeFailed) return@post
        publish(state.value.copy(completion = modal.copy(phase = CompletionPhase.Finalizing, error = null)))
        if (modal.error == CompletionError.Statistics) { leaveCompletion(); return@post }
        val failed = retry
        if (failed?.finishing == true) launch(failed.copy(attempt = ++sequence)) else cleanupCompletion()
    }
    /** Explicitly abandon a failed completion; never repeat a committed save or engine command. */
    fun exitAfterCompletionFailure(id: String) = post {
        val modal = state.value.completion ?: return@post
        if (modal.id != id || modal.phase !in setOf(CompletionPhase.IntentFailed, CompletionPhase.FinalizeFailed)) return@post
        if (modal.phase == CompletionPhase.IntentFailed && !recordFinishIntent()) return@post
        if (modal.error == CompletionError.Statistics) { clearFinishedGame(); return@post }
        val generation = epoch.get()
        publish(state.value.copy(operation = OperationPhase.Disposing,
            completion = modal.copy(phase = CompletionPhase.Finalizing, error = null)))
        worker.execute {
            // Detach before close: a failed close must not become another retry barrier.
            val abandoned = runtime
            runtime = null
            try { abandoned?.close() } catch (_: Exception) { /* User explicitly chose to leave despite the failure. */ }
            post {
                if (epoch.get() == generation && state.value.completion?.id == id) leaveCompletion()
            }
        }
    }

    private suspend fun recordFinishIntent(): Boolean {
        partyRewards = partyRewards?.copy(finishOutcome = completionOutcome())
        if (storage == null) return true
        return try {
            replaceSaved(checkpoint(state.value).copy(finishConfirmed = true))
            true
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) {
            publish(state.value.copy(completion = state.value.completion?.copy(phase = CompletionPhase.IntentFailed,
                error = CompletionError.Intent)))
            false
        }
    }

    private fun completionOutcome(): SessionOutcome = when {
        state.value.completion?.kind == CompletionKind.Defeat -> SessionOutcome.Defeat
        state.value.session?.humanVictory != null -> SessionOutcome.Victory
        else -> SessionOutcome.Completed
    }

    private suspend fun clearFinishedGame() {
        try {
            val session = state.value.session
            if (session != null && completionResults == null) {
                completionResults = try {
                    chains?.completedReward(session.sessionId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                } ?: SessionResults(session.sessionId, session.humanScore,
                    partyRewards?.finishOutcome ?: completionOutcome())
            }
            replaceSaved(null)
            leaveGame(SessionRoute.Results)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) {
            publish(state.value.copy(operation = OperationPhase.Failed, completion = state.value.completion?.copy(
                phase = CompletionPhase.FinalizeFailed, error = CompletionError.Statistics)))
        }
    }

    private suspend fun leaveCompletion() {
        val session = state.value.session ?: return clearFinishedGame()
        if (statistics == null) return clearFinishedGame()
        val modal = state.value.completion ?: return
        val generation = epoch.get()
        val fastest = answers.best
        val records = finalRecords ?: lazy {
            milestonesFor(session.history.moves, session.countryCounts.size, session.humanScore, fastest)
        }.also { finalRecords = it }
        val rewards = partyRewards
        val mode = currentModeStatistics()
        control.launch(saveDispatcher) {
            val saved = try {
                Result.success(achievementWrites.withLock { storeCompletion(session, records.value, rewards, mode) })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Result.failure(failure)
            }
            post {
                if (epoch.get() != generation || state.value.completion?.id != modal.id) return@post
                if (saved.isSuccess) {
                    completionResults = saved.getOrNull()
                    clearFinishedGame()
                } else publish(state.value.copy(operation = OperationPhase.Failed, completion = modal.copy(
                    phase = CompletionPhase.FinalizeFailed, error = CompletionError.Statistics)))
            }
        }
    }

    private suspend fun settlePause() {
        when {
            leaveWhenSettled -> { leaveWhenSettled = false; resumeWhenSettled = false; leavePaused() }
            resumeWhenSettled -> { resumeWhenSettled = false; resumeNow() }
        }
    }

    private fun returnToMenu() = leaveGame(SessionRoute.Menu)

    private fun leaveGame(route: SessionRoute) {
        cancelAiWait()
        suspendedDialog = null
        active = null; retry = null; scheduledAi.clear()
        partyRewards = null
        modeParty = null
        publish(state.value.copy(route = route, menuContext = state.value.menuContext + 1,
            resultsLanguage = state.value.session?.config?.language.takeIf { route == SessionRoute.Results },
            results = completionResults.takeIf { route == SessionRoute.Results },
            session = null, draft = "", draftVersion = 0, generation = epoch.incrementAndGet(),
            paused = false, savedGameSummary = saved?.menuSummary, checkingCity = false, booster = null, resumeEditor = null,
            operation = OperationPhase.Idle, operationId = null, problem = null, exitRequest = null,
            completion = null, game = GamePresentation()))
        completionResults = null
    }

    private fun cleanupCompletion() {
        val modal = state.value.completion ?: return
        val generation = epoch.get()
        publish(state.value.copy(operation = OperationPhase.Disposing))
        worker.execute {
            val failure = try { disposeRuntime(); null } catch (failure: Exception) { failure }
            post {
                if (epoch.get() != generation || state.value.completion?.id != modal.id) return@post
                if (failure != null) {
                    retry = null
                    publish(state.value.copy(operation = OperationPhase.Failed, completion = modal.copy(
                        phase = CompletionPhase.FinalizeFailed, error = com.cosmicpickle.citychain.session.CompletionError.Dispose)))
                } else {
                    leaveCompletion()
                }
            }
        }
    }
    /** Technical release, not a user-facing exit/confirmation action. */
    fun releaseSession() = post {
        if (state.value.operation == OperationPhase.Disposing) return@post
        val generation = epoch.incrementAndGet()
        cancelAiWait()
        cancellation.getAndSet(null)?.cancel()
        active = null; retry = null; scheduledAi.clear()
        publish(state.value.copy(route = SessionRoute.Menu, menuContext = state.value.menuContext + 1, session = null, draft = "", draftVersion = 0, generation = generation,
            checkingCity = false, operation = OperationPhase.Disposing, operationId = null, exitRequest = null, completion = null, problem = null, game = GamePresentation()))
        synchronized(lifetime) {
            if (!closed.get()) worker.execute {
                val failure = try { disposeRuntime(); null } catch (problem: Exception) { problem }
                post { if (epoch.get() == generation) publish(state.value.copy(operation = if (failure == null) OperationPhase.Idle else OperationPhase.Failed,
                    problem = failure?.let { SessionProblem.SourceFailure(it) })) }
            }
        }
    }
    private fun disposeRuntime() {
        val previous = runtime
        previous?.close()
        runtime = null
    }

    override fun close() {
        synchronized(lifetime) {
            if (!closed.compareAndSet(false, true)) return
            epoch.incrementAndGet()
            cancellation.getAndSet(null)?.cancel()
            controlJob.cancel()
            messages.close()
            settingsWrites.close()
            worker.execute { try { disposeRuntime() } finally { worker.close() } }
        }
    }
}
