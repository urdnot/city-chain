package com.example.citygame.ui

import com.example.citygame.R
import com.example.citygame.ui.localization.GameStrings
import com.example.citygame.ui.localization.gameStrings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import com.example.citygame.domain.engine.EngineRejection
import com.example.citygame.domain.language.NameIssue
import com.example.citygame.domain.model.GameStatus
import com.example.citygame.domain.validation.RejectionReason
import com.example.citygame.session.*
import com.example.citygame.ui.game.*

private fun EngineRejection.message(strings: GameStrings): String = when (this) {
    is EngineRejection.InvalidMove -> when (val reason = reason) {
        RejectionReason.NoMatch -> strings.text(R.string.no_city)
        is RejectionReason.WrongFirstLetter -> strings.text(R.string.wrong_letter, reason.expected.toString())
        is RejectionReason.CityAlreadyUsed -> strings.text(R.string.already_used)
        is RejectionReason.InputTooLong -> strings.text(R.string.name_too_long, reason.maximum)
        is RejectionReason.InvalidName -> if (reason.issue == NameIssue.EmptyInput) strings.text(R.string.enter_city) else strings.text(R.string.invalid_city)
        else -> strings.text(R.string.city_rejected)
    }
    else -> strings.text(R.string.action_unavailable)
}

/** Maps the live session to the approved presentation without owning commands or data. */
@Composable
internal fun GameScreen(state: AppSessionState, onDraft: (String) -> Unit, onSubmit: () -> Unit, onHint: (GameHint) -> Unit, onRetry: () -> Unit,
    onExit: (ExitTarget) -> Unit = {}, resize: StableImeController? = null) {
    val strings = gameStrings()
    val session = state.session ?: return
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    BackHandler(enabled = !imeVisible && state.completion == null) { onExit(ExitTarget.Menu) }
    val failed = state.operation == OperationPhase.Failed || state.operation == OperationPhase.Cancelled
    val hint = state.game.hint
    val message = when {
        failed -> if (state.operation == OperationPhase.Cancelled) strings.text(R.string.operation_cancelled) else strings.text(R.string.operation_failed)
        state.operation == OperationPhase.Executing -> if (state.game.step == GameStep.Ranking) strings.text(R.string.ranking_candidates) else strings.text(R.string.wait)
        else -> when (val feedback = state.game.message) {
            GameMessage.Praise -> strings.text(R.string.praise)
            is GameMessage.Rejected -> feedback.reason.message(strings)
            null -> ""
        }
    }
    val status = when (session.status) {
        GameStatus.AwaitingFinishOrContinue -> strings.text(R.string.awaiting_decision)
        is GameStatus.Finished -> strings.text(R.string.game_finished)
        else -> ""
    }
    val history = remember(session.history.moves) {
        session.history.moves.map { it.toPlayedCity() }
    }
    GameContent(GameContentState(
        sessionId = session.sessionId, history = history, score = session.humanScore,
        draft = state.draft, requiredLetter = session.requiredFirstLetter?.toString(),
        message = message, hint = hint?.playedName?.takeIf { !failed && state.operation != OperationPhase.Executing },
        canEdit = state.canEdit, canSubmit = state.canSubmit,
        canRetry = failed && state.operationId != null, showRetry = failed, statusMessage = status,
        cursorRequest = state.game.cursorRequest?.takeIf { it.draftVersion == state.draftVersion },
    ), onDraft, onSubmit, { hint?.let(onHint) }, onRetry,
        onBack = { onExit(ExitTarget.Menu) }, onClose = { onExit(ExitTarget.CloseApp) },
        resize = resize)
}
