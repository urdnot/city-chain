package com.example.citygame.ui

import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import com.example.citygame.data.settings.ImeLayoutCachePort
import com.example.citygame.data.settings.MemoryImeLayoutCache
import com.example.citygame.ui.game.StableImeController
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.citygame.domain.model.Difficulty
import com.example.citygame.session.*
import com.example.citygame.ui.menu.*
import com.example.citygame.ui.completion.CompletionImeMonitor
import com.example.citygame.ui.completion.CompletionImeObserver
import com.example.citygame.ui.scores.HighScoresContent
import com.example.citygame.ui.scores.HighScoresUiState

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
    onRetryStart: () -> Unit,
) {
    val notices = buildList {
        when (state.settings) {
            SourceState.Loading -> add(MenuNotice("Загрузка настроек…"))
            is SourceState.Error -> add(MenuNotice("Не удалось прочитать настройки", MenuRetry.ReadSettings, "Повторить чтение настроек"))
            is SourceState.Ready -> Unit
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
                MenuRetry.WriteSettings -> Unit // Used only by standalone debug fixtures.
                MenuRetry.Start -> onRetryStart()
            } },
            notices = notices,
        )
    }
}

@Composable
fun HighScoresScreen(state: AppSessionState, onBack: () -> Unit, onClose: () -> Unit, onRetry: () -> Unit) {
    val scores = when (val source = state.highScores) {
        SourceState.Loading -> HighScoresUiState.Loading
        is SourceState.Error -> HighScoresUiState.Error
        is SourceState.Ready -> HighScoresUiState.Ready(source.value)
    }
    MenuDesignTheme { HighScoresContent(scores, onBack, onClose, onRetry) }
}

@Composable
fun ScoresBackHandler(state: AppSessionState, onBack: () -> Unit) {
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    BackHandler(enabled = state.route == SessionRoute.Scores && !imeVisible, onBack = onBack)
}

@Composable
fun AppRoot(state: AppSessionState, coordinator: GameCoordinator, onClose: () -> Unit,
    imeLayoutCache: ImeLayoutCachePort? = null) {
    val completionIme = remember { CompletionImeMonitor() }
    Box(Modifier.fillMaxSize()) {
        CompletionImeObserver(completionIme, Modifier.matchParentSize())
        val resize = remember(imeLayoutCache) { StableImeController(imeLayoutCache ?: MemoryImeLayoutCache()) }
        val portrait = LocalConfiguration.current.orientation != Configuration.ORIENTATION_LANDSCAPE
        SideEffect { resize.observationsEnabled = portrait && state.route == SessionRoute.Game && state.completion == null }
        ScoresBackHandler(state) { coordinator.backToMenu(state.menuContext) }
        when (state.route) {
            SessionRoute.Menu -> MenuScreen(state,
                onStart = { coordinator.start(state.menuContext) }, onScores = { coordinator.openScores(state.menuContext) }, onClose = onClose,
                onPrevious = { coordinator.changeDifficulty(-1, state.menuContext) }, onNext = { coordinator.changeDifficulty(1, state.menuContext) },
                onRetrySettings = coordinator::retrySettings,
                onRetryStart = { state.operationId?.let(coordinator::retryOperation) })
            SessionRoute.Scores -> HighScoresScreen(state, { coordinator.backToMenu(state.menuContext) }, onClose, coordinator::retryScores)
            SessionRoute.Game -> GameScreen(state, coordinator::changeDraft,
                { state.inputContext?.let(coordinator::submit) }, coordinator::tapHint,
                { state.operationId?.let(coordinator::retryOperation) }, coordinator::requestExit, resize)
        }
        state.completion?.let { modal -> CompletionDialog(modal, state.session?.config?.difficulty,
            { coordinator.changeRecordName(modal.id, it) }, { coordinator.confirmCompletion(modal.id) },
            { coordinator.dismissCompletion(modal.id) }, { coordinator.retryCompletion(modal.id) },
            { coordinator.exitAfterCompletionFailure(modal.id) }, completionIme) }
    }
}
