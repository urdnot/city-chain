package com.example.citygame.session

import com.example.citygame.data.scores.HighScoresRepository
import com.example.citygame.data.settings.LastGameSettings
import com.example.citygame.data.settings.LastGameSettingsRepository
import com.example.citygame.domain.engine.*
import com.example.citygame.domain.model.*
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
        val header: CommandHeader,
        val selection: LastGameSettings? = null,
        val command: EngineCommand? = null,
    )
    private data class Outcome(val result: EngineResult? = null, val error: Exception? = null)

    init {
        control.launch { for (message in messages) if (!closed.get()) message() }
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

    private fun observeSettings() {
        settingsJob?.cancel()
        val attempt = ++settingsAttempt
        publish(state.value.copy(settings = SourceState.Loading), false)
        settingsJob = control.launch {
            try { settingsRepository.settings.collect { value -> post {
                if (attempt == settingsAttempt) publish(state.value.copy(settings = SourceState.Ready(value)), false)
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

    fun start(actionToken: Long) = post {
        val before = state.value
        if (!before.canStart || actionToken != before.actionToken) return@post
        val selection = (before.settings as SourceState.Ready).value
        val generation = epoch.incrementAndGet()
        publish(before.copy(generation = generation, draft = "", draftVersion = 0, problem = null))
        launch(Work(generation, ++sequence, CommandHeader(newId(), newId(), 0), selection))
    }

    fun changeDraft(text: String) = post {
        val before = state.value
        val failedInput = before.operation == OperationPhase.Failed && before.session?.status == GameStatus.HumanTurn && before.exitRequest == null
        if (before.canEdit || failedInput) {
            retry = null
            publish(before.copy(draft = text, draftVersion = before.draftVersion + 1, problem = null, operation = OperationPhase.Idle, operationId = null))
        }
    }
    fun submit(context: InputContext) = post {
        if (matches(context) && state.value.canSubmit) command { EngineCommand.Submit(it, state.value.draft) }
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
            operationId = work.attempt, problem = null))
        synchronized(lifetime) {
            if (closed.get()) return
            cancellation.set(signal)
            worker.execute {
                val outcome = try {
                    signal.throwIfCancelled()
                    val result = if (work.selection != null) {
                        check(runtime == null)
                        runtime = runtimeFactory.open(work.selection, signal)
                        val current = requireNotNull(runtime)
                        current.execute(EngineCommand.Start(work.header, current.config), signal)
                    } else requireNotNull(runtime).execute(requireNotNull(work.command), signal)
                    if (work.selection != null && result !is EngineResult.Applied && result !is EngineResult.AlreadyApplied) disposeRuntime()
                    Outcome(result = result)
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
        val result = requireNotNull(outcome.result)
        val snapshot = result.snapshot ?: state.value.session
        publish(state.value.copy(session = snapshot, route = if (snapshot != null) SessionRoute.Game else SessionRoute.Menu,
            operation = OperationPhase.Idle, operationId = null,
            problem = if (result is EngineResult.Rejected) SessionProblem.Rejected(result.reason) else null))
        if ((result is EngineResult.Applied || result is EngineResult.AlreadyApplied) && snapshot?.status == GameStatus.AppTurn &&
            scheduledAi.add(work.generation to snapshot.revision)) {
            command { EngineCommand.MakeAiMove(it) }
        } else readyExit()
    }

    fun retryOperation(operationId: Long) = post {
        val work = retry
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
        publish(state.value.copy(route = SessionRoute.Menu, session = null, draft = "", draftVersion = 0, generation = generation,
            operation = OperationPhase.Disposing, operationId = null, exitRequest = null, problem = null))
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
            worker.execute { try { disposeRuntime() } finally { worker.close() } }
        }
    }
}
