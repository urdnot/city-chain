package com.cosmicpickle.citychain.session

import com.cosmicpickle.citychain.data.scores.ScoreInputIssue
import com.cosmicpickle.citychain.data.scores.HighScore
import com.cosmicpickle.citychain.data.settings.LastGameSettings
import com.cosmicpickle.citychain.domain.engine.EngineFailure
import com.cosmicpickle.citychain.domain.engine.EngineRejection
import com.cosmicpickle.citychain.domain.model.*

enum class SessionRoute { Menu, Game, Scores, About }
data class ExitRequest(val ready: Boolean = false)
enum class CompletionKind { Exit, LevelWin, FullWin }
enum class CompletionPhase { Ready, Saving, SaveFailed, Finalizing, FinalizeFailed }
enum class CompletionError { Finalize, Save, Dispose, SaveRetry, FinalizeRetry, Statistics }
data class CompletionState(
    val id: String,
    val kind: CompletionKind,
    val score: Long,
    val name: String = "",
    val phase: CompletionPhase = CompletionPhase.Ready,
    val recordSaved: Boolean = false,
    val error: CompletionError? = null,
    val nameIssue: ScoreInputIssue? = null,
) {
    val canDecide get() = phase == CompletionPhase.Ready || phase == CompletionPhase.SaveFailed
}
sealed interface SourceState<out T> {
    data object Loading : SourceState<Nothing>
    data class Ready<T>(val value: T) : SourceState<T>
    data class Error(val cause: Exception) : SourceState<Nothing>
}
enum class OperationPhase { Idle, Starting, Executing, Failed, Cancelled, Disposing }
sealed interface SessionProblem {
    data class Rejected(val reason: EngineRejection) : SessionProblem
    data class Failed(val reason: EngineFailure) : SessionProblem
    data class SourceFailure(val cause: Exception) : SessionProblem
}
data class InputContext(val generation: Long, val sessionId: String, val revision: Long, val draftVersion: Long, val actionToken: Long)

sealed interface SettingsChange {
    data object Idle : SettingsChange
    data class Saving(val id: Long, val target: LastGameSettings) : SettingsChange
    data class Failed(val id: Long, val target: LastGameSettings, val cause: Exception) : SettingsChange
}

enum class AchievementReset { Ready, Checking, Clearing, CheckFailed, ClearFailed }

data class SavedGameSummary(val language: GameLanguage, val lastCity: String?) {
    val subtitle: String? get() = lastCity?.let { "${language.code.uppercase()} - $it" }
}

data class AppSessionState(
    val paused: Boolean = false,
    val savedGameSummary: SavedGameSummary? = null,
    val readingSavedGame: Boolean = false,
    val unreadableSavedGame: Boolean = false,
    val confirmingReplacement: Boolean = false,
    val resumeEditor: DraftCursorRequest? = null,
    val availableLanguages: List<GameLanguage> = com.cosmicpickle.citychain.ui.localization.GamePresentationProfiles.production.languages,
    val route: SessionRoute = SessionRoute.Menu,
    val settings: SourceState<LastGameSettings> = SourceState.Loading,
    val selectedSettings: LastGameSettings? = (settings as? SourceState.Ready)?.value,
    val selectionVersion: Long = 0,
    val menuContext: Long = 0,
    val highScores: SourceState<List<HighScore>> = SourceState.Loading,
    val personalScores: SourceState<List<HighScore>> = SourceState.Loading,
    val settingsChange: SettingsChange = SettingsChange.Idle,
    val session: GameSession? = null,
    val draft: String = "",
    val draftVersion: Long = 0,
    val generation: Long = 0,
    val actionToken: Long = 0,
    val operation: OperationPhase = OperationPhase.Idle,
    val checkingCity: Boolean = false,
    val operationId: Long? = null,
    val problem: SessionProblem? = null,
    val exitRequest: ExitRequest? = null,
    val completion: CompletionState? = null,
    val game: GamePresentation = GamePresentation(),
    val booster: com.cosmicpickle.citychain.domain.scoring.ScoreBooster? = null,
    val scoreGains: List<ScoreGainEvent> = emptyList(),
    val achievementReset: AchievementReset = AchievementReset.Ready,
) {
    val hasSavedGame get() = savedGameSummary != null
    val inputContext: InputContext? get() = session?.let { InputContext(generation, it.sessionId, it.revision, draftVersion, actionToken) }
    val canNavigateMenu get() = achievementReset == AchievementReset.Ready && session == null &&
        operation != OperationPhase.Starting && operation != OperationPhase.Executing && operation != OperationPhase.Disposing
    val canOpenScores get() = route == SessionRoute.Menu && canNavigateMenu
    val canOpenAbout get() = route == SessionRoute.Menu && canNavigateMenu
    val canReturnToMenu get() = route in setOf(SessionRoute.Scores, SessionRoute.About) && canNavigateMenu
    val canStart get() = achievementReset == AchievementReset.Ready && route == SessionRoute.Menu &&
        (operation == OperationPhase.Idle || hasSavedGame && operation in setOf(OperationPhase.Failed, OperationPhase.Cancelled)) &&
        session == null && selectedSettings != null && !readingSavedGame
    val canChangeDifficulty get() = canStart
    val displayedSettings get() = selectedSettings
    val canPreviousDifficulty get() = canChangeDifficulty && displayedSettings?.difficulty != Difficulty.Easy
    val canNextDifficulty get() = canChangeDifficulty && displayedSettings?.difficulty != Difficulty.Hard
    val canPreviousLanguage get() = canStart && availableLanguages.indexOf(displayedSettings?.language) > 0
    val canNextLanguage get() = canStart && availableLanguages.indexOf(displayedSettings?.language) in 0 until availableLanguages.lastIndex
    private val available get() = operation == OperationPhase.Idle && exitRequest == null && completion == null
    val canEdit get() = !paused && !checkingCity && completion == null && exitRequest == null && (available || game.step == GameStep.CancellingChoice) &&
        (session?.status == GameStatus.HumanTurn || session?.status == GameStatus.AwaitingChoice)
    val canSubmit get() = !paused && available && (session?.status == GameStatus.HumanTurn || session?.status == GameStatus.AwaitingChoice)
    val canConfirm get() = !paused && available && session?.status == GameStatus.AwaitingChoice
    fun canUseAction(action: GameAction): Boolean {
        val current = session ?: return false
        return canSubmit && !game.letterDialog && current.status == GameStatus.HumanTurn &&
            current.actions.stock[action] > 0 && (!current.actions.jokerActive || action == GameAction.TextHint)
    }
    val awaitingAiReply get() = session?.status == GameStatus.AppTurn
    val playerInputLetter get() = if (awaitingAiReply) game.lastPlayerLetter else session?.requiredFirstLetter
    private val decisionAvailable get() = operation == OperationPhase.Idle && exitRequest == null &&
        (completion == null || completion.kind == CompletionKind.LevelWin && completion.canDecide)
    val canContinue get() = decisionAvailable && session?.status == GameStatus.AwaitingFinishOrContinue
    val canFinish get() = decisionAvailable && session?.humanVictory != null && session.status !is GameStatus.Finished
}
