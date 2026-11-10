package com.example.citygame.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.citygame.domain.model.Difficulty
import com.example.citygame.session.*
import com.example.citygame.ui.menu.*

fun Difficulty.label(): String = when (this) {
    Difficulty.Easy -> "Легкая"
    Difficulty.Medium -> "Средняя"
    Difficulty.Hard -> "Сложная"
    Difficulty.Expert -> "Эксперт"
}

@Composable
internal fun ScreenBar(title: String, onClose: () -> Unit, onBack: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        if (onBack != null) TextButton(onClick = onBack, modifier = Modifier.semantics { contentDescription = "В главное меню" }) { Text("←") }
        Text(title, modifier = Modifier.weight(1f).padding(16.dp))
        TextButton(onClick = onClose, modifier = Modifier.semantics { contentDescription = "Закрыть приложение" }) { Text("×") }
    }
}

@Composable
fun MenuScreen(
    state: AppSessionState,
    onStart: () -> Unit, onScores: () -> Unit, onClose: () -> Unit,
    onPrevious: () -> Unit, onNext: () -> Unit, onRetrySettings: () -> Unit,
    onRetryWrite: () -> Unit, onRetryStart: () -> Unit,
) {
    val notices = buildList {
        when (state.settings) {
            SourceState.Loading -> add(MenuNotice("Загрузка настроек…"))
            is SourceState.Error -> add(MenuNotice("Не удалось прочитать настройки", MenuRetry.ReadSettings, "Повторить чтение настроек"))
            is SourceState.Ready -> Unit
        }
        (state.settingsChange as? SettingsChange.Failed)?.let { change ->
            add(MenuNotice("Не удалось сохранить: ${change.target.difficulty.label()}", MenuRetry.WriteSettings, "Повторить сохранение настроек"))
        }
        when (state.operation) {
            OperationPhase.Starting -> add(MenuNotice("Запуск игры…"))
            OperationPhase.Failed, OperationPhase.Cancelled -> add(MenuNotice(
                if (state.operation == OperationPhase.Cancelled) "Запуск прерван" else "Не удалось запустить игру",
                MenuRetry.Start, "Повторить запуск", retryEnabled = state.operationId != null))
            else -> Unit
        }
    }
    MenuDesignTheme {
        MainMenuContent(
            difficulty = state.displayedSettings?.difficulty?.label() ?: "Сложность недоступна",
            canPrevious = state.canPreviousDifficulty, canNext = state.canNextDifficulty,
            canStart = state.canStart, canOpenScores = state.canOpenScores,
            onPrevious = onPrevious, onNext = onNext, onStart = onStart,
            onScores = onScores, onClose = onClose,
            onRetry = { when (it) {
                MenuRetry.ReadSettings -> onRetrySettings()
                MenuRetry.WriteSettings -> onRetryWrite()
                MenuRetry.Start -> onRetryStart()
            } },
            notices = notices,
        )
    }
}

@Composable
fun HighScoresScreen(state: AppSessionState, onBack: () -> Unit, onClose: () -> Unit, onRetry: () -> Unit) {
    Scaffold(modifier = Modifier.safeDrawingPadding(), topBar = { ScreenBar("TOP 10", onClose, onBack) }) { padding ->
        when (val scores = state.highScores) {
            SourceState.Loading -> Text("Загрузка рекордов…", Modifier.padding(padding).padding(16.dp))
            is SourceState.Error -> Column(Modifier.padding(padding).padding(16.dp)) {
                Text("Не удалось прочитать рекорды")
                Button(onClick = onRetry) { Text("Повторить чтение рекордов") }
            }
            is SourceState.Ready -> LazyColumn(Modifier.fillMaxSize().padding(padding).testTag("scores-list")) {
                itemsIndexed(scores.value) { index, score ->
                    Row(Modifier.fillMaxWidth().testTag("score-$index").padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${index + 1}. ${score.playerName}")
                        Text(score.score.toString())
                    }
                }
            }
        }
    }
}

@Composable
fun ScoresBackHandler(state: AppSessionState, onBack: () -> Unit) {
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    BackHandler(enabled = state.route == SessionRoute.Scores && !imeVisible, onBack = onBack)
}

@Composable
fun AppRoot(state: AppSessionState, coordinator: GameCoordinator, onClose: () -> Unit) {
    ScoresBackHandler(state) { coordinator.backToMenu(state.menuContext) }
    when (state.route) {
        SessionRoute.Menu -> MenuScreen(state,
            onStart = { coordinator.start(state.menuContext) }, onScores = { coordinator.openScores(state.menuContext) }, onClose = onClose,
            onPrevious = { coordinator.changeDifficulty(-1, state.menuContext) }, onNext = { coordinator.changeDifficulty(1, state.menuContext) },
            onRetrySettings = coordinator::retrySettings,
            onRetryWrite = { (state.settingsChange as? SettingsChange.Failed)?.let { coordinator.retrySettingsChange(it.id) } },
            onRetryStart = { state.operationId?.let(coordinator::retryOperation) })
        SessionRoute.Scores -> HighScoresScreen(state, { coordinator.backToMenu(state.menuContext) }, onClose, coordinator::retryScores)
        SessionRoute.Game -> GameScreen(state, coordinator::changeDraft,
            { state.inputContext?.let(coordinator::submit) }, coordinator::tapHint,
            { state.operationId?.let(coordinator::retryOperation) }, coordinator::requestExit)
    }
    state.completion?.let { modal -> CompletionDialog(modal, state.session?.config?.difficulty,
        { coordinator.changeRecordName(modal.id, it) }, { coordinator.confirmCompletion(modal.id) },
        { coordinator.dismissCompletion(modal.id) }, { coordinator.retryCompletion(modal.id) }) }
}
