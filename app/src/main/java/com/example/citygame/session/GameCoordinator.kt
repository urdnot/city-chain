package com.example.citygame.session

import com.example.citygame.data.scores.HighScoresRepository
import com.example.citygame.data.settings.LastGameSettings
import com.example.citygame.data.settings.LastGameSettingsRepository
import com.example.citygame.domain.engine.*
import com.example.citygame.domain.model.*
import com.example.citygame.domain.search.MatchKind
import com.example.citygame.domain.validation.ValidatedCandidate
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

class GameCoordinator(
    scope: CoroutineScope,
    private val settingsRepository: LastGameSettingsRepository,
    private val scoresRepository: HighScoresRepository,
    private val runtimeFactory: GameRuntimeFactory,
    private val worker: GameWorker = SerialGameWorker(),
    private val newId: () -> String = { UUID.randomUUID().toString() },
    // Enables deterministic delayed-result delivery, without delaying production work.
    private val deliverResult: ((() -> Unit) -> Unit) = { it() },
) : AutoCloseable {
    private val lifetime = Any()
    private val closed = AtomicBoolean()
    private val epoch = AtomicLong()
    private val cancellation = AtomicReference<OperationCancellation?>()
    private val controlJob = SupervisorJob(scope.coroutineContext[Job])
    private val control = CoroutineScope(scope.coroutineContext + controlJob)
    private val messages = Channel<() -> Unit>(Channel.UNLIMITED)
    private data class SettingsWrite(val version: Long, val target: LastGameSettings)
    private val settingsWrites = Channel<SettingsWrite>(Channel.UNLIMITED)
    private val mutableState = MutableStateFlow(AppSessionState())
    val state: StateFlow<AppSessionState> = mutableState.asStateFlow()
    private var sequence = 0L
    private var settingsAttempt = 0L
    private var scoresAttempt = 0L
    private var settingsJob: Job? = null
    private var scoresJob: Job? = null
    private var active: Work? = null
    private var retry: Work? = null
    private val scheduledAi = mutableSetOf<Pair<Long, Long>>()
    // Accessed only by the FIFO worker, never through engine.snapshot() on Main.
    private var runtime: GameRuntime? = null

    private data class Work(
        val generation: Long,
        val attempt: Long,
        val header: CommandHeader? = null,
        val selection: LastGameSettings? = null,
        val command: EngineCommand? = null,
        val rankChoice: GameChoice? = null,
        val step: GameStep = GameStep.Engine,
        val continuation: InputContext? = null,
    )
    private data class Outcome(val result: EngineResult? = null, val error: Exception? = null, val chosen: ValidatedCandidate? = null)

    init {
        control.launch { for (message in messages) if (!closed.get()) message() }
        control.launch {
            for (intent in settingsWrites) {
                currentCoroutineContext().ensureActive()
                val failure = try { settingsRepository.setDifficulty(intent.target.difficulty); null }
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
        post { observeSettings(); observeScores() }
    }

    private fun post(action: () -> Unit) { if (!closed.get()) messages.trySend(action) }
    private fun publish(value: AppSessionState, invalidateActions: Boolean = true) {
        if (!closed.get()) mutableState.value = if (invalidateActions) value.copy(actionToken = ++sequence) else value
    }
    private fun matches(context: InputContext) = state.value.inputContext == context

    fun retrySettings() = post { observeSettings() }
    fun retryScores() = post { observeScores() }

    fun openScores(menuContext: Long) = post {
        if (state.value.canOpenScores && state.value.menuContext == menuContext) publish(state.value.copy(route = SessionRoute.Scores, menuContext = menuContext + 1))
    }
    fun backToMenu(menuContext: Long) = post {
        if (state.value.canReturnToMenu && state.value.menuContext == menuContext) publish(state.value.copy(route = SessionRoute.Menu, menuContext = menuContext + 1))
    }

    fun changeDifficulty(direction: Int, menuContext: Long) = post {
        val before = state.value
        if (!before.canChangeDifficulty || before.menuContext != menuContext || direction !in listOf(-1, 1)) return@post
        val current = requireNotNull(before.selectedSettings)
        val modes = listOf(Difficulty.Easy, Difficulty.Medium, Difficulty.Hard, Difficulty.Expert)
        val next = modes.getOrNull(modes.indexOf(current.difficulty) + direction) ?: return@post
        writeSettings(current.copy(difficulty = next))
    }
    // Only Russian exists; even a stale/programmatic language-arrow event cannot write.
    fun changeLanguage(@Suppress("UNUSED_PARAMETER") direction: Int, @Suppress("UNUSED_PARAMETER") menuContext: Long) = Unit

    private fun writeSettings(target: LastGameSettings) {
        val version = state.value.selectionVersion + 1
        publish(state.value.copy(selectedSettings = target, selectionVersion = version, settingsChange = SettingsChange.Saving(version, target)))
        settingsWrites.trySend(SettingsWrite(version, target))
    }
    fun retrySettingsChange(id: Long) = post {
        val failed = state.value.settingsChange as? SettingsChange.Failed
        if (failed?.id == id && id == state.value.selectionVersion && state.value.route == SessionRoute.Menu && state.value.canNavigateMenu)
            writeSettings(requireNotNull(state.value.selectedSettings))
    }

    private fun observeSettings() {
        settingsJob?.cancel()
        val attempt = ++settingsAttempt
        publish(state.value.copy(settings = SourceState.Loading), false)
        settingsJob = control.launch {
            try { settingsRepository.settings.collect { value -> post {
                if (attempt == settingsAttempt) {
                    publish(state.value.copy(settings = SourceState.Ready(value),
                        selectedSettings = if (state.value.selectionVersion == 0L) value else state.value.selectedSettings), false)
                }
            } } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { post { if (attempt == settingsAttempt) publish(state.value.copy(settings = SourceState.Error(failure)), false) } }
        }
    }
    private fun observeScores() {
        scoresJob?.cancel()
        val attempt = ++scoresAttempt
        publish(state.value.copy(highScores = SourceState.Loading), false)
        scoresJob = control.launch {
            try { scoresRepository.topTen.collect { value -> post {
                if (attempt == scoresAttempt) publish(state.value.copy(highScores = SourceState.Ready(java.util.Collections.unmodifiableList(ArrayList(value)))), false)
            } } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { post { if (attempt == scoresAttempt) publish(state.value.copy(highScores = SourceState.Error(failure)), false) } }
        }
    }

    fun start(menuContext: Long) = post {
        val before = state.value
        if (!before.canStart || menuContext != before.menuContext) return@post
        val selection = requireNotNull(before.selectedSettings)
        val generation = epoch.incrementAndGet()
        publish(before.copy(generation = generation, menuContext = menuContext + 1, draft = "", draftVersion = 0, problem = null, game = GamePresentation()))
        launch(Work(generation, ++sequence, CommandHeader(newId(), newId(), 0), selection))
    }

    fun changeDraft(text: String) = post {
        editDraft(text)
    }
    private fun editDraft(text: String) {
        val before = state.value
        val failedInput = before.operation == OperationPhase.Failed && before.session?.status == GameStatus.HumanTurn && before.exitRequest == null
        if (before.canEdit || failedInput) {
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
            current.session?.pendingChoice?.token == hint.token && current.draftVersion == hint.draftVersion) editDraft(hint.playedName)
    }
    private fun cancelPending(continuation: InputContext? = null) {
        val snapshot = requireNotNull(state.value.session)
        val header = CommandHeader(newId(), snapshot.sessionId, snapshot.revision)
        launch(Work(epoch.get(), ++sequence, header, command = EngineCommand.CancelChoice(header, snapshot.pendingChoice!!.token),
            step = GameStep.CancellingChoice, continuation = continuation))
    }
    fun submit(context: InputContext) = post {
        if (matches(context) && state.value.canSubmit) {
            publish(state.value.copy(game = state.value.game.copy(hint = null, message = null)))
            if (state.value.session?.pendingChoice != null) cancelPending(context)
            else command { EngineCommand.Submit(it, state.value.draft) }
        }
    }
    fun confirm(context: InputContext, token: ChoiceToken, cityId: String) = post {
        if (matches(context) && state.value.canConfirm && state.value.session?.pendingChoice?.token == token) {
            command { EngineCommand.Confirm(it, token, cityId) }
        }
    }
    fun cancelChoice(context: InputContext, token: ChoiceToken) = post {
        if (matches(context) && state.value.canConfirm && state.value.session?.pendingChoice?.token == token) command { EngineCommand.CancelChoice(it, token) }
    }
    fun continueGame(context: InputContext) = post {
        if (matches(context) && state.value.canContinue) command { EngineCommand.Continue(it) }
    }
    fun finishGame(context: InputContext) = post {
        if (matches(context) && state.value.canFinish) command { EngineCommand.Finish(it) }
    }
    private fun command(build: (CommandHeader) -> EngineCommand) {
        val snapshot = requireNotNull(state.value.session)
        val header = CommandHeader(newId(), snapshot.sessionId, snapshot.revision)
        launch(Work(epoch.get(), ++sequence, header, command = build(header)))
    }

    private fun launch(work: Work) {
        active = work
        retry = null
        val signal = OperationCancellation()
        publish(state.value.copy(operation = if (work.selection != null) OperationPhase.Starting else OperationPhase.Executing,
            operationId = work.attempt, problem = null, game = state.value.game.copy(step = work.step)))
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
                        check(runtime == null)
                        runtime = runtimeFactory.open(work.selection, signal)
                        val current = requireNotNull(runtime)
                        current.execute(EngineCommand.Start(requireNotNull(work.header), current.config), signal)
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

    private fun completed(work: Work, outcome: Outcome) {
        if (work.generation != epoch.get() || active?.attempt != work.attempt) return
        active = null
        cancellation.set(null)
        val failure = outcome.error
        if (failure != null || outcome.result is EngineResult.Failed) {
            retry = work
            val problem = if (outcome.result is EngineResult.Failed) SessionProblem.Failed(outcome.result.failure)
                else if (failure is CancellationException) null else SessionProblem.SourceFailure(requireNotNull(failure))
            publish(state.value.copy(operation = if (failure is CancellationException) OperationPhase.Cancelled else OperationPhase.Failed,
                operationId = work.attempt, problem = problem))
            return
        }
        if (work.rankChoice != null) {
            val choice = work.rankChoice
            if (state.value.session?.pendingChoice?.token != choice.token) return
            val chosen = requireNotNull(outcome.chosen)
            publish(state.value.copy(operation = OperationPhase.Idle, operationId = null, problem = null,
                game = state.value.game.copy(step = GameStep.Idle)))
            if (choice.matchKind == MatchKind.Exact) {
                val snapshot = requireNotNull(state.value.session)
                val header = CommandHeader(newId(), snapshot.sessionId, snapshot.revision)
                launch(Work(epoch.get(), ++sequence, header, command = EngineCommand.Confirm(header, choice.token, chosen.cityId), step = GameStep.AutoConfirm))
            } else {
                publish(state.value.copy(game = state.value.game.copy(hint = GameHint(work.generation, choice.token,
                    state.value.draftVersion, chosen.cityId, chosen.playedName))))
                readyExit()
            }
            return
        }
        val result = requireNotNull(outcome.result)
        val previous = state.value.session
        val snapshot = result.snapshot ?: state.value.session
        val acceptedHuman = snapshot?.history?.moves?.drop(previous?.history?.moves?.size ?: 0)?.any { it.player == Player.Human } == true
        publish(state.value.copy(session = snapshot, route = if (snapshot != null) SessionRoute.Game else SessionRoute.Menu,
            operation = OperationPhase.Idle, operationId = null,
            problem = if (result is EngineResult.Rejected) SessionProblem.Rejected(result.reason) else null,
            draft = if (acceptedHuman) "" else state.value.draft,
            draftVersion = state.value.draftVersion + if (acceptedHuman) 1 else 0,
            game = state.value.game.copy(step = GameStep.Idle, hint = null,
                message = if (result is EngineResult.Rejected) GameMessage.Rejected(result.reason)
                    else if (acceptedHuman) GameMessage.Praise else state.value.game.message)))
        if (work.command is EngineCommand.CancelChoice && (result is EngineResult.Applied || result is EngineResult.AlreadyApplied)) {
            val context = work.continuation
            if (context != null && context.generation == epoch.get() && context.draftVersion == state.value.draftVersion &&
                context.sessionId == snapshot?.sessionId && snapshot.status == GameStatus.HumanTurn) {
                command { EngineCommand.Submit(it, state.value.draft) }; return
            }
        }
        if ((result is EngineResult.Applied || result is EngineResult.AlreadyApplied) &&
            snapshot?.pendingChoice != null && work.command is EngineCommand.Submit) {
            launch(Work(epoch.get(), ++sequence, rankChoice = snapshot.pendingChoice, step = GameStep.Ranking)); return
        }
        if ((result is EngineResult.Applied || result is EngineResult.AlreadyApplied) && snapshot?.status == GameStatus.AppTurn &&
            scheduledAi.add(work.generation to snapshot.revision)) {
            command { EngineCommand.MakeAiMove(it) }
        } else readyExit()
    }

    fun retryOperation(operationId: Long) = post {
        val work = retry
        if (work?.selection != null && state.value.route != SessionRoute.Menu) return@post
        if (work != null && work.attempt == operationId && work.generation == epoch.get() && active == null) {
            launch(work.copy(attempt = ++sequence))
        }
    }
    fun requestExit(target: ExitTarget) = post {
        if (state.value.exitRequest == null && (state.value.session != null || state.value.operation == OperationPhase.Starting)) {
            publish(state.value.copy(exitRequest = ExitRequest(target)))
            readyExit()
        }
    }
    private fun readyExit() {
        val current = state.value
        if (current.exitRequest != null && current.session != null && current.operation == OperationPhase.Idle && current.session.status != GameStatus.AppTurn) {
            publish(current.copy(exitRequest = current.exitRequest.copy(ready = true)))
        }
    }
    fun cancelExit() = post { if (state.value.exitRequest != null) publish(state.value.copy(exitRequest = null)) }

    /** Technical release, not a user-facing exit/confirmation action. */
    fun releaseSession() = post {
        if (state.value.operation == OperationPhase.Disposing) return@post
        val generation = epoch.incrementAndGet()
        cancellation.getAndSet(null)?.cancel()
        active = null; retry = null; scheduledAi.clear()
        publish(state.value.copy(route = SessionRoute.Menu, menuContext = state.value.menuContext + 1, session = null, draft = "", draftVersion = 0, generation = generation,
            operation = OperationPhase.Disposing, operationId = null, exitRequest = null, problem = null, game = GamePresentation()))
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
        runtime = null
        previous?.close()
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
