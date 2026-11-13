package com.example.citygame.ui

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

private fun EngineRejection.message(): String = when (this) {
    is EngineRejection.InvalidMove -> when (val reason = reason) {
        RejectionReason.NoMatch -> "Сорри, нет такого города("
        is RejectionReason.WrongFirstLetter -> "Нужен город на '${reason.expected}'"
        is RejectionReason.CityAlreadyUsed -> "Этот город уже называли"
        is RejectionReason.InputTooLong -> "Название слишком длинное: максимум ${reason.maximum} символов"
        is RejectionReason.InvalidName -> if (reason.issue == NameIssue.EmptyInput) "Введите название города" else "Недопустимое название города"
        else -> "Не удалось принять город"
    }
    else -> "Действие больше недоступно"
}

/** Maps the live session to the approved presentation without owning commands or data. */
@Composable
internal fun GameScreen(state: AppSessionState, onDraft: (String) -> Unit, onSubmit: () -> Unit, onHint: (GameHint) -> Unit, onRetry: () -> Unit,
    onExit: (ExitTarget) -> Unit = {}, resize: StableImeController? = null) {
    val session = state.session ?: return
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    BackHandler(enabled = !imeVisible && state.completion == null) { onExit(ExitTarget.Menu) }
    val failed = state.operation == OperationPhase.Failed || state.operation == OperationPhase.Cancelled
    val hint = state.game.hint
    val message = when {
        failed -> if (state.operation == OperationPhase.Cancelled) "Операция прервана" else "Не удалось выполнить действие"
        state.operation == OperationPhase.Executing -> if (state.game.step == GameStep.Ranking) "Проверяем варианты…" else "Подождите…"
        else -> when (val feedback = state.game.message) {
            GameMessage.Praise -> "Молодец!"
            is GameMessage.Rejected -> feedback.reason.message()
            null -> ""
        }
    }
    val status = when (session.status) {
        GameStatus.AwaitingFinishOrContinue -> "Вы победили! Игра ожидает решения."
        is GameStatus.Finished -> "Игра завершена"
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
