package com.cosmicpickle.citychain.ui

import com.cosmicpickle.citychain.session.scoreTargets

import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.ui.localization.GameStrings
import com.cosmicpickle.citychain.ui.localization.gameStrings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.flow.collect
import androidx.compose.ui.platform.LocalDensity
import com.cosmicpickle.citychain.domain.engine.EngineRejection
import com.cosmicpickle.citychain.domain.model.GameStatus
import com.cosmicpickle.citychain.domain.model.GameAction
import com.cosmicpickle.citychain.domain.validation.RejectionReason
import com.cosmicpickle.citychain.session.*
import com.cosmicpickle.citychain.ui.game.*

private fun GameMessage.Rejected.message(strings: GameStrings): String =
    when (val detail = (reason as? EngineRejection.InvalidMove)?.reason) {
        is RejectionReason.WrongFirstLetter -> strings.text(text, detail.expected.toString())
        is RejectionReason.InputTooLong -> strings.text(text, detail.maximum)
        else -> strings.text(text)
    }

/** Maps the live session to the approved presentation without owning commands or data. */
@Composable
internal fun GameScreen(state: AppSessionState, onDraft: (String) -> Unit, onSubmit: () -> Unit, onHint: (GameHint) -> Unit, onRetry: () -> Unit,
    onExit: () -> Unit = {}, resize: StableImeController? = null,
    scoreFeedback: GameCoordinator? = null,
    onCityHint: (() -> Unit)? = null,
    dialogVisible: Boolean = false,
    historyPromptPending: Boolean = false,
    onScorePopupFrame: ((ScorePopupFrame) -> Unit)? = null) {
    val strings = gameStrings()
    val session = state.session ?: return
    val owner = LocalLifecycleOwner.current
    val host = remember(session.sessionId) { Any() }
    val popups = remember(session.sessionId) { mutableStateListOf<ScoreGainEvent>() }
    var started by remember(owner) { mutableStateOf(false) }
    val unobstructed = !state.paused && state.completion == null && state.exitRequest == null
    DisposableEffect(owner, host, unobstructed, scoreFeedback) {
        fun update() {
            scoreFeedback?.setForeground(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
            started = unobstructed && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            if (started) scoreFeedback?.startScoreGainHost(host, session.sessionId)
            else { popups.clear(); scoreFeedback?.stopScoreGainHost(host) }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_STOP) update()
        }
        owner.lifecycle.addObserver(observer)
        update()
        onDispose { owner.lifecycle.removeObserver(observer); popups.clear(); scoreFeedback?.stopScoreGainHost(host) }
    }
    val pendingGains by rememberUpdatedState(state.scoreGains)
    LaunchedEffect(host, started) {
        if (started) snapshotFlow { pendingGains }.collect { pending ->
            if (pending.isNotEmpty()) scoreFeedback?.claimScoreGains(host)?.let { popups.addAll(it) }
        }
    }
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val letterDialog = state.game.letterDialog && !state.paused &&
        state.completion == null && !historyPromptPending
    BackHandler(enabled = !historyPromptPending && !imeVisible && state.completion == null && !letterDialog) { onExit() }
    // Completion owns its progress and retry controls. Keep them out of the measured game rows.
    val modal = state.completion
    val operation = if (modal == null) state.operation else OperationPhase.Idle
    val failed = operation == OperationPhase.Failed || operation == OperationPhase.Cancelled
    val hint = state.game.hint
    val displayedHint = if (modal != null) {
        // Finishing clears the correction even while the dialog is still visible.
        rememberSaveable(session.sessionId, modal.id) { hint?.playedName.orEmpty() }.ifEmpty { null }
    } else hint?.playedName?.takeIf { !failed && operation != OperationPhase.Executing }
    val rawMessage = when {
        failed -> if (operation == OperationPhase.Cancelled) strings.text(R.string.operation_cancelled) else strings.text(R.string.operation_failed)
        else -> when (val feedback = state.game.message) {
            GameMessage.HintExhausted -> strings.text(R.string.city_hint_exhausted, session.requiredFirstLetter?.uppercaseChar().toString())
            is GameMessage.Praise -> strings.text(feedback.text)
            is GameMessage.SavedText -> when (feedback.text) {
                R.string.name_too_long -> strings.text(feedback.text, feedback.argument.toInt())
                R.string.wrong_letter -> strings.text(feedback.text, feedback.argument)
                else -> strings.text(feedback.text)
            }
            is GameMessage.Rejected -> feedback.message(strings)
            null -> ""
        }
    }
    // The engine can reach Finished before cleanup returns to the menu. The dialog kind
    // still identifies the original status row, including after activity recreation.
    val backgroundKind = modal?.kind ?: when (session.status) {
        GameStatus.AwaitingFinishOrContinue -> CompletionKind.LevelWin
        is GameStatus.Finished -> CompletionKind.FullWin
        else -> null
    }
    val status = when (backgroundKind) {
        CompletionKind.Exit, null -> ""
        CompletionKind.LevelWin -> strings.text(R.string.awaiting_decision)
        CompletionKind.FullWin, CompletionKind.Defeat -> strings.text(R.string.game_finished)
    }
    val busy = operation == OperationPhase.Executing || state.awaitingAiReply
    val notice = rawMessage.takeIf { it.isNotEmpty() }?.let {
        val id = if (failed) "failure:${state.operationId}" else "result:${state.generation}:${state.game.messageId ?: state.game.message}"
        FeedbackNotice(id, it)
    }
    val message = gameFeedbackText(session.sessionId, busy && !failed, notice, strings.text(R.string.wait),
        clear = state.paused || modal != null || state.exitRequest != null || historyPromptPending || dialogVisible ||
            status.isNotEmpty() || displayedHint != null || state.game.silentAiReply && !failed)
    val history = remember(session.history.moves, session.actions.history) {
        session.toHistoryEntries()
    }
    val availableActions = if (!historyPromptPending && !dialogVisible)
        GameAction.entries.filterTo(mutableSetOf(), state::canUseAction) else emptySet()
    val temporarilyBlockedActions = if (unobstructed && !historyPromptPending && !dialogVisible && !letterDialog &&
        (operation == OperationPhase.Executing || state.awaitingAiReply)) {
        GameAction.entries.filterTo(mutableSetOf()) { !session.actions.jokerActive || it == GameAction.TextHint }
    } else emptySet()
    val resources = androidx.compose.ui.platform.LocalContext.current.resources
    val targets = remember(resources) { resources.scoreTargets() }
    GameContent(GameContentState(
        sessionId = session.sessionId, history = history, score = session.humanScore,
        draft = state.draft, requiredLetter = if (session.actions.jokerActive) "*"
            else state.playerInputLetter?.toString(),
        message = when {
            state.paused -> strings.text(R.string.game_paused)
            modal != null -> rawMessage
            else -> message
        },
        hint = displayedHint.takeUnless { state.paused },
        canEdit = state.canEdit, canSubmit = state.canSubmit, awaitingAiReply = state.awaitingAiReply,
        canRetry = failed && state.operationId != null, showRetry = failed, statusMessage = status,
        cursorRequest = (state.game.cursorRequest ?: state.resumeEditor)?.takeIf { it.draftVersion == state.draftVersion },
        actionStock = session.actions.stock,
        availableActions = availableActions,
        temporarilyBlockedActions = temporarilyBlockedActions,
        letterOptions = session.actions.letters.takeIf { letterDialog }.orEmpty(),
        survival = session.survival,
        battle = session.battle,
    ), onDraft, onSubmit, { hint?.let(onHint) }, onRetry,
        onBack = onExit, onCityHint = onCityHint,
        paused = state.paused,
        onPauseToggle = scoreFeedback?.let { coordinator -> {
            if (state.paused) coordinator.resumeGame() else coordinator.pauseGame()
        } },
        onEditorPosition = scoreFeedback?.let { it::editorPosition },
        hintCostPoints = session.config.hintCostPoints,
        booster = state.booster, boosterClock = scoreFeedback?.nanoTime ?: System::nanoTime,
        scoreTarget = targets.targetFor(session.config.difficulty),
        pendingGain = state.scoreGains.lastOrNull(),
        resize = resize, scoreGains = popups, dialogVisible = dialogVisible,
        revisedLandscapeLayout = true,
        revisedLandscapeToolbar = true,
        urgentSeconds = resources.getInteger(com.cosmicpickle.citychain.R.integer.survival_urgent_seconds),
        onScoreGainFinished = { event -> popups.removeAll { it.id == event.id } },
        onScorePopupFrame = onScorePopupFrame,
        onAction = { action -> state.inputContext?.let { scoreFeedback?.useAction(it, action) } },
        onActionLetter = { letter -> state.inputContext?.let { scoreFeedback?.chooseActionLetter(it, letter) } },
        onDismissLetters = { scoreFeedback?.dismissActionLetters() })
}
