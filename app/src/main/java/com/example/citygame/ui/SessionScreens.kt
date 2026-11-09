package com.example.citygame.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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

fun Difficulty.label(): String = when (this) {
    Difficulty.Easy -> "Легкая"
    Difficulty.Medium -> "Средняя"
    Difficulty.Hard -> "Сложная"
    Difficulty.Expert -> "Эксперт"
}

@Composable
private fun ScreenBar(title: String, onClose: () -> Unit, onBack: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        if (onBack != null) TextButton(onClick = onBack, modifier = Modifier.semantics { contentDescription = "В главное меню" }) { Text("←") }
        Text(title, modifier = Modifier.weight(1f).padding(16.dp))
        TextButton(onClick = onClose, modifier = Modifier.semantics { contentDescription = "Закрыть приложение" }) { Text("×") }
    }
}

@Composable
private fun ArrowSelector(value: String, name: String, previous: Boolean, next: Boolean, onPrevious: () -> Unit, onNext: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = onPrevious, enabled = previous, modifier = Modifier.semantics { contentDescription = if (name == "язык") "Предыдущий язык" else "Предыдущая $name" }) { Text("←") }
        Text(value, Modifier.padding(16.dp))
        TextButton(onClick = onNext, enabled = next, modifier = Modifier.semantics { contentDescription = if (name == "язык") "Следующий язык" else "Следующая $name" }) { Text("→") }
    }
}

@Composable
fun MenuScreen(
    state: AppSessionState,
    onStart: () -> Unit, onScores: () -> Unit, onClose: () -> Unit,
    onPrevious: () -> Unit, onNext: () -> Unit, onRetrySettings: () -> Unit,
    onRetryWrite: () -> Unit, onCancelWrite: () -> Unit, onRetryStart: () -> Unit,
) {
    Scaffold(modifier = Modifier.safeDrawingPadding(), topBar = { ScreenBar("Города", onClose) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (state.settings) {
                SourceState.Loading -> Text("Загрузка настроек…")
                is SourceState.Error -> {
                    Text("Не удалось прочитать настройки")
                    Button(onClick = onRetrySettings) { Text("Повторить чтение настроек") }
                }
                is SourceState.Ready -> Unit
            }
            ArrowSelector(state.displayedSettings?.difficulty?.label() ?: "Сложность недоступна", "сложность",
                state.canPreviousDifficulty, state.canNextDifficulty, onPrevious, onNext)
            ArrowSelector("Русский", "язык", false, false, {}, {})
            when (val change = state.settingsChange) {
                SettingsChange.Idle -> Unit
                is SettingsChange.Saving -> Text("Сохранение настроек…")
                is SettingsChange.Failed -> {
                    Text("Не удалось сохранить: ${change.target.difficulty.label()}")
                    Button(onClick = onRetryWrite) { Text("Повторить сохранение настроек") }
                    TextButton(onClick = onCancelWrite) { Text("Отменить изменение") }
                }
            }
            when (state.operation) {
                OperationPhase.Starting -> Text("Запуск игры…")
                OperationPhase.Failed, OperationPhase.Cancelled -> {
                    Text(if (state.operation == OperationPhase.Cancelled) "Запуск прерван" else "Не удалось запустить игру")
                    Button(onClick = onRetryStart, enabled = state.operationId != null) { Text("Повторить запуск") }
                }
                else -> Unit
            }
            Button(onClick = onStart, enabled = state.canStart) { Text("Start") }
            Button(onClick = onScores, enabled = state.canOpenScores) { Text("Scores") }
        }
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
    ScoresBackHandler(state) { coordinator.backToMenu(state.actionToken) }
    when (state.route) {
        SessionRoute.Menu -> MenuScreen(state,
            onStart = { coordinator.start(state.actionToken) }, onScores = { coordinator.openScores(state.actionToken) }, onClose = onClose,
            onPrevious = { coordinator.changeDifficulty(-1, state.actionToken) }, onNext = { coordinator.changeDifficulty(1, state.actionToken) },
            onRetrySettings = coordinator::retrySettings,
            onRetryWrite = { (state.settingsChange as? SettingsChange.Failed)?.let { coordinator.retrySettingsChange(it.id) } },
            onCancelWrite = { (state.settingsChange as? SettingsChange.Failed)?.let { coordinator.cancelSettingsChange(it.id) } },
            onRetryStart = { state.operationId?.let(coordinator::retryOperation) })
        SessionRoute.Scores -> HighScoresScreen(state, { coordinator.backToMenu(state.actionToken) }, onClose, coordinator::retryScores)
        SessionRoute.Game -> Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
            Text("Игра запущена")
            Text("Компьютер: ${state.session?.history?.moves?.firstOrNull()?.playedName.orEmpty()}")
            Text("Временный экран. Игровой ввод появится на следующем этапе.")
        }
    }
}
