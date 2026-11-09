package com.example.citygame.session

import com.example.citygame.data.scores.HighScore
import com.example.citygame.data.settings.LastGameSettings
import com.example.citygame.domain.engine.EngineFailure
import com.example.citygame.domain.engine.EngineRejection
import com.example.citygame.domain.model.*

enum class SessionRoute { Menu, Game, Scores }
enum class ExitTarget { Menu, CloseApp }
data class ExitRequest(val target: ExitTarget, val ready: Boolean = false)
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
    data class Saving(val id: Long, val target: LastGameSettings, val setterCompleted: Boolean = false) : SettingsChange
    data class Failed(val id: Long, val target: LastGameSettings, val cause: Exception) : SettingsChange
}

data class AppSessionState(
    val route: SessionRoute = SessionRoute.Menu,
    val settings: SourceState<LastGameSettings> = SourceState.Loading,
    val highScores: SourceState<List<HighScore>> = SourceState.Loading,
    val settingsChange: SettingsChange = SettingsChange.Idle,
    val session: GameSession? = null,
    val draft: String = "",
    val draftVersion: Long = 0,
    val generation: Long = 0,
    val actionToken: Long = 0,
    val operation: OperationPhase = OperationPhase.Idle,
    val operationId: Long? = null,
    val problem: SessionProblem? = null,
    val exitRequest: ExitRequest? = null,
    val game: GamePresentation = GamePresentation(),
) {
    val inputContext: InputContext? get() = session?.let { InputContext(generation, it.sessionId, it.revision, draftVersion, actionToken) }
    val canNavigateMenu get() = session == null && operation != OperationPhase.Starting && operation != OperationPhase.Executing && operation != OperationPhase.Disposing
    val canOpenScores get() = route == SessionRoute.Menu && canNavigateMenu
    val canReturnToMenu get() = route == SessionRoute.Scores && canNavigateMenu
    val canStart get() = route == SessionRoute.Menu && operation == OperationPhase.Idle && session == null && settings is SourceState.Ready && settingsChange == SettingsChange.Idle
    val canChangeDifficulty get() = canStart
    val displayedSettings get() = (settingsChange as? SettingsChange.Saving)?.target ?: (settings as? SourceState.Ready)?.value
    val canPreviousDifficulty get() = canChangeDifficulty && displayedSettings?.difficulty != Difficulty.Easy
    val canNextDifficulty get() = canChangeDifficulty && displayedSettings?.difficulty != Difficulty.Expert
    private val available get() = operation == OperationPhase.Idle && exitRequest == null
    val canEdit get() = exitRequest == null && (available || game.step == GameStep.CancellingChoice) &&
        (session?.status == GameStatus.HumanTurn || session?.status == GameStatus.AwaitingChoice)
    val canSubmit get() = available && (session?.status == GameStatus.HumanTurn || session?.status == GameStatus.AwaitingChoice)
    val canConfirm get() = available && session?.status == GameStatus.AwaitingChoice
    val canContinue get() = available && session?.status == GameStatus.AwaitingFinishOrContinue
    val canFinish get() = available && session?.humanVictory != null && session.status !is GameStatus.Finished
}
