package com.cosmicpickle.citychain.ui

import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.data.scores.HighScore
import com.cosmicpickle.citychain.ui.localization.gameStrings

import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import com.cosmicpickle.citychain.ui.localization.LocalGameLanguage
import com.cosmicpickle.citychain.ui.localization.LocalGamePresentation
import com.cosmicpickle.citychain.ui.localization.GamePresentationRegistry
import com.cosmicpickle.citychain.ui.localization.GamePresentationProfiles
import com.cosmicpickle.citychain.data.settings.ImeLayoutCachePort
import com.cosmicpickle.citychain.data.settings.MemoryImeLayoutCache
import com.cosmicpickle.citychain.ui.game.StableImeController
import com.cosmicpickle.citychain.ui.game.HistoryLinkHost
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.session.*
import com.cosmicpickle.citychain.ui.menu.*
import com.cosmicpickle.citychain.ui.completion.CompletionImeMonitor
import com.cosmicpickle.citychain.ui.completion.dialogReadyAfterIme
import com.cosmicpickle.citychain.ui.completion.CompletionImeObserver
import com.cosmicpickle.citychain.ui.scores.HighScoresContent
import com.cosmicpickle.citychain.ui.scores.HighScoresUiState
import com.cosmicpickle.citychain.ui.scores.StatisticsReads
import com.cosmicpickle.citychain.ui.about.AboutDocumentScreen

@Composable
fun Difficulty.label(): String = gameStrings().difficulty(this)

@Composable
fun MenuScreen(
    state: AppSessionState,
    onStart: () -> Unit, onScores: () -> Unit,
    onPrevious: () -> Unit, onNext: () -> Unit, onRetrySettings: () -> Unit,
    onRetryStart: () -> Unit,
    onPreviousLanguage: () -> Unit = {}, onNextLanguage: () -> Unit = {},
    onAbout: () -> Unit = {},
    onResumeGame: () -> Unit = {},
    onCancelReplacement: () -> Unit = {},
    onReplaceGame: () -> Unit = {},
) {
    val strings = gameStrings()
    val notices = buildList {
        if (state.unreadableSavedGame) add(MenuNotice(strings.text(R.string.unreadable_saved_game)))
        when (state.settings) {
            SourceState.Loading -> add(MenuNotice(strings.text(R.string.loading_settings)))
            is SourceState.Error -> add(MenuNotice(strings.text(R.string.read_settings_failed), MenuRetry.ReadSettings, strings.text(R.string.retry_settings)))
            is SourceState.Ready -> Unit
        }
        when (state.operation) {
            OperationPhase.Starting -> add(MenuNotice(strings.text(R.string.starting_game)))
            OperationPhase.Failed, OperationPhase.Cancelled -> add(MenuNotice(
                if (state.operation == OperationPhase.Cancelled) strings.text(R.string.start_cancelled) else strings.text(R.string.start_failed),
                MenuRetry.Start, strings.text(R.string.retry_start), retryEnabled = state.operationId != null))
            else -> Unit
        }
    }
    MenuDesignTheme {
        MainMenuContent(
            difficulty = state.displayedSettings?.difficulty?.label() ?: strings.text(R.string.difficulty_unavailable),
            canPrevious = state.canPreviousDifficulty, canNext = state.canNextDifficulty,
            canStart = state.canStart, canOpenScores = state.canOpenScores,
            continueSubtitle = state.savedGameSummary?.subtitle,
            onResumeGame = onResumeGame.takeIf { state.hasSavedGame },
            confirmReplacement = state.confirmingReplacement,
            onCancelReplacement = onCancelReplacement, onReplaceGame = onReplaceGame,
            onPrevious = onPrevious, onNext = onNext, onStart = onStart,
            onScores = onScores,
            onRetry = { when (it) {
                MenuRetry.ReadSettings -> onRetrySettings()
                MenuRetry.WriteSettings -> Unit // Used only by standalone debug fixtures.
                MenuRetry.Start -> onRetryStart()
            } },
            notices = notices,
            languageDisplay = strings.text(LocalGamePresentation.current.displayName),
            canPreviousLanguage = state.canPreviousLanguage, canNextLanguage = state.canNextLanguage,
            onPreviousLanguage = onPreviousLanguage, onNextLanguage = onNextLanguage,
            onAbout = onAbout, canOpenAbout = state.canOpenAbout,
        )
    }
}

@Composable
internal fun HighScoresScreen(
    state: AppSessionState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRetryPersonal: () -> Unit = onRetry,
    statisticsReads: StatisticsReads? = null,
    onClear: (() -> Unit)? = null,
) {
    fun scores(source: SourceState<List<HighScore>>) = when (source) {
        SourceState.Loading -> HighScoresUiState.Loading
        is SourceState.Error -> HighScoresUiState.Error
        is SourceState.Ready -> HighScoresUiState.Ready(source.value)
    }
    MenuDesignTheme {
        HighScoresContent(scores(state.highScores), onBack, onRetry,
            personal = scores(state.personalScores), onRetryPersonal = onRetryPersonal, retainedStatistics = statisticsReads,
            onClear = onClear, resetting = state.achievementReset != AchievementReset.Ready)
    }
}

@Composable
fun ScoresBackHandler(state: AppSessionState, onBack: () -> Unit) {
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    BackHandler(enabled = state.route in setOf(SessionRoute.Scores, SessionRoute.About) && !imeVisible, onBack = onBack)
}

@Composable
fun AboutScreen(onBack: () -> Unit) {
    MenuDesignTheme { AboutDocumentScreen(onBack) }
}

@Composable
fun AppRoot(state: AppSessionState, coordinator: GameCoordinator,
    imeLayoutCache: ImeLayoutCachePort? = null,
    presentations: GamePresentationRegistry = GamePresentationProfiles.production) {
    val language = state.session?.config?.language ?: state.displayedSettings?.language ?: state.availableLanguages.first()
    CompositionLocalProvider(LocalGameLanguage provides language,
        LocalGamePresentation provides presentations.require(language)) {
    val reset = state.achievementReset
    if (reset == AchievementReset.Checking) return@CompositionLocalProvider
    if (reset != AchievementReset.Ready) {
        com.cosmicpickle.citychain.ui.scores.AchievementResetStatus(
            failed = reset != AchievementReset.Clearing, retry = coordinator::retryAchievementReset)
        if (reset == AchievementReset.CheckFailed) return@CompositionLocalProvider
    }
    val completionIme = remember { CompletionImeMonitor() }
    Box(Modifier.fillMaxSize()) {
        CompletionImeObserver(completionIme, Modifier.matchParentSize())
        val visibleDialog = state.completion?.takeIf { dialogReadyAfterIme(it.id, completionIme) }
        val resize = remember(imeLayoutCache) { StableImeController(imeLayoutCache ?: MemoryImeLayoutCache()) }
        val portrait = LocalConfiguration.current.orientation != Configuration.ORIENTATION_LANDSCAPE
        SideEffect { resize.observationsEnabled = portrait && state.route == SessionRoute.Game && state.completion == null }
        ScoresBackHandler(state) { coordinator.backToMenu(state.menuContext) }
        when (state.route) {
            SessionRoute.Menu -> MenuScreen(state,
                onResumeGame = coordinator::resumeGame,
                onCancelReplacement = coordinator::cancelReplacement,
                onReplaceGame = { coordinator.start(state.menuContext, replace = true) },
                onStart = { coordinator.start(state.menuContext) }, onScores = { coordinator.openScores(state.menuContext) },
                onPrevious = { coordinator.changeDifficulty(-1, state.menuContext) }, onNext = { coordinator.changeDifficulty(1, state.menuContext) },
                onPreviousLanguage = { coordinator.changeLanguage(-1, state.menuContext) },
                onNextLanguage = { coordinator.changeLanguage(1, state.menuContext) },
                onRetrySettings = coordinator::retrySettings,
                onRetryStart = { state.operationId?.let(coordinator::retryOperation) },
                onAbout = { coordinator.openAbout(state.menuContext) })
            SessionRoute.Scores -> HighScoresScreen(state, { coordinator.backToMenu(state.menuContext) },
                coordinator::retryScores, coordinator::retryPersonalScores,
                coordinator.statisticsReads(LocalContext.current.applicationContext.assets),
                if (coordinator.canResetAchievements) coordinator::clearAchievements else null)
            SessionRoute.About -> AboutScreen({ coordinator.backToMenu(state.menuContext) })
            SessionRoute.Game -> HistoryLinkHost(coordinator.historyLinks, completionIme) { pending, visible ->
                GameScreen(state, coordinator::changeDraft,
                    { state.inputContext?.let { coordinator.submit(it, exactOnly = true) } }, coordinator::tapHint,
                    { state.operationId?.let(coordinator::retryOperation) }, coordinator::requestExit, resize, coordinator,
                    onCityHint = { state.inputContext?.let(coordinator::requestCityHint) },
                    dialogVisible = visibleDialog != null || visible, historyPromptPending = pending)
            }
        }
        visibleDialog?.let { modal -> CompletionDialog(modal, state.session?.config?.difficulty,
            { coordinator.changeRecordName(modal.id, it) }, { coordinator.confirmCompletion(modal.id) },
            { coordinator.dismissCompletion(modal.id) }, { coordinator.retryCompletion(modal.id) },
            { coordinator.exitAfterCompletionFailure(modal.id) }) }
    }
    }
}
