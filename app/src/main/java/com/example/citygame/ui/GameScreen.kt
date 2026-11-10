package com.example.citygame.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.example.citygame.domain.engine.EngineRejection
import com.example.citygame.domain.language.NameIssue
import com.example.citygame.domain.model.*
import com.example.citygame.domain.validation.RejectionReason
import com.example.citygame.session.*

internal fun moveText(move: Move): AnnotatedString = AnnotatedString.Builder(move.playedName).apply {
    addStyle(SpanStyle(fontWeight = FontWeight.Bold), move.letterRange.startInclusive, move.letterRange.endExclusive)
}.toAnnotatedString()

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

@Composable
private fun CityHistory(session: GameSession) = key(session.sessionId) {
    val history = session.history.moves
    val list = rememberLazyListState()
    var lastSeenCount by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(history.size) {
        if (history.size > lastSeenCount) {
            list.scrollToItem(history.lastIndex)
            lastSeenCount = history.size
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val style = MaterialTheme.typography.bodyLarge
        val width = constraints.maxWidth
        // Uniform slots keep two cities in view, including wrapped names and larger fonts.
        val textHeight = remember(history.size, width, density.fontScale, style) {
            maxOf(measurer.measure("Город", style).size.height,
                history.maxOfOrNull { measurer.measure(moveText(it), style, constraints = Constraints(maxWidth = width)).size.height } ?: 0)
        }
        val rowHeight = with(density) { textHeight.toDp() } + 8.dp
        LazyColumn(Modifier.height(rowHeight * 2).fillMaxWidth().testTag("game-history"), state = list) {
            itemsIndexed(history, key = { index, _ -> "${session.sessionId}:$index" }) { index, move ->
                Box(Modifier.fillMaxWidth().height(rowHeight).testTag("move-$index").padding(vertical = 4.dp)) {
                    Text(moveText(move), Modifier.testTag("move-name-$index"), style = style)
                }
            }
        }
    }
}

@Composable
fun GameScreen(state: AppSessionState, onDraft: (String) -> Unit, onSubmit: () -> Unit, onHint: (GameHint) -> Unit, onRetry: () -> Unit,
    onExit: (ExitTarget) -> Unit = {}) {
    val session = state.session ?: return
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val inputFocus = remember(session.sessionId) { FocusRequester() }
    fun retainOpenImeFocus() { if (imeVisible) inputFocus.requestFocus() }
    fun submit() { if (state.canSubmit) { retainOpenImeFocus(); onSubmit() } }
    BackHandler(enabled = !imeVisible && state.completion == null) { onExit(ExitTarget.Menu) }
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ScreenBar("Города", { onExit(ExitTarget.CloseApp) }, { onExit(ExitTarget.Menu) })
        CityHistory(session)
        Spacer(Modifier.weight(1f))
        Text("Очки: ${session.humanScore}", Modifier.testTag("game-score"))
        when (session.status) {
            GameStatus.AwaitingFinishOrContinue -> Text("Вы победили! Игра ожидает решения.")
            is GameStatus.Finished -> Text("Игра завершена")
            else -> Unit
        }
        when {
            state.operation == OperationPhase.Failed || state.operation == OperationPhase.Cancelled -> {
                Text(if (state.operation == OperationPhase.Cancelled) "Операция прервана" else "Не удалось выполнить действие")
                Button(onClick = onRetry, enabled = state.operationId != null) { Text("Повторить действие") }
            }
            state.operation == OperationPhase.Executing -> Text(if (state.game.step == GameStep.Ranking) "Проверяем варианты…" else "Подождите…")
            state.game.hint != null -> {
                val hint = state.game.hint
                Text("Может это '${hint.playedName}'?", Modifier.testTag("game-hint")
                    .clickable(enabled = state.canEdit) { retainOpenImeFocus(); onHint(hint) }.padding(8.dp))
            }
            else -> when (val message = state.game.message) {
                GameMessage.Praise -> Text("Молодец!")
                is GameMessage.Rejected -> Text(message.reason.message())
                null -> Unit
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Keep the input connection alive while logical gates reject forbidden edits.
            TextField(value = state.draft, onValueChange = { if (state.canEdit) onDraft(it) },
                label = { Text(session.requiredFirstLetter?.let { "Город на '$it'" } ?: "Название города") },
                modifier = Modifier.weight(1f).focusRequester(inputFocus).testTag("city-input").semantics {
                    stateDescription = if (state.canEdit) "Ввод города" else "Ввод города недоступен"
                }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                trailingIcon = { if (state.draft.isNotEmpty()) TextButton(onClick = { onDraft("") }, enabled = state.canEdit,
                    modifier = Modifier.semantics { contentDescription = "Очистить город" }) { Text("×") } })
            Button(onClick = { submit() }, enabled = state.canSubmit, modifier = Modifier.semantics { contentDescription = "Подтвердить город" }) { Text("→") }
        }
    }
}
