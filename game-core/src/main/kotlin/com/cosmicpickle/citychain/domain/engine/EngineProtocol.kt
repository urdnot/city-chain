package com.cosmicpickle.citychain.domain.engine

import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.validation.RejectionReason
import java.util.Collections

data class CommandHeader(val commandId: String, val sessionId: String, val expectedRevision: Long) {
    init {
        require(commandId.isNotBlank()) { "commandId must not be blank" }
        require(sessionId.isNotBlank()) { "sessionId must not be blank" }
        require(expectedRevision >= 0) { "expectedRevision must be nonnegative" }
    }
}

sealed interface EngineCommand {
    val header: CommandHeader
    data class Start(override val header: CommandHeader, val config: SessionConfig,
        val resources: StartingResources = StartingResources()) : EngineCommand
    data class Submit(override val header: CommandHeader, val input: String, val multiplier: Int = 1,
                      val exactOnly: Boolean = false) : EngineCommand
    data class Confirm(override val header: CommandHeader, val token: ChoiceToken, val cityId: String, val multiplier: Int = 1) : EngineCommand
    data class CancelChoice(override val header: CommandHeader, val token: ChoiceToken) : EngineCommand
    data class RequestCityHint(override val header: CommandHeader) : EngineCommand
    data class RequestTextHint(override val header: CommandHeader, val input: String) : EngineCommand
    data class SkipTurn(override val header: CommandHeader) : EngineCommand
    data class OfferLetters(override val header: CommandHeader) : EngineCommand
    data class ChangeLetter(override val header: CommandHeader, val letter: Char) : EngineCommand
    data class UseJoker(override val header: CommandHeader) : EngineCommand
    data class LoseLife(override val header: CommandHeader) : EngineCommand
    data class MakeAiMove(override val header: CommandHeader) : EngineCommand
    data class Continue(override val header: CommandHeader) : EngineCommand
    data class Finish(override val header: CommandHeader) : EngineCommand
    data class Surrender(override val header: CommandHeader) : EngineCommand
    data class Abandon(override val header: CommandHeader) : EngineCommand
}

sealed interface EngineRejection {
    data object NotStarted : EngineRejection
    data object AlreadyStarted : EngineRejection
    data object WrongSession : EngineRejection
    data object StaleRevision : EngineRejection
    data object WrongPhase : EngineRejection
    data object StaleChoice : EngineRejection
    data object CommandIdConflict : EngineRejection
    data object Busy : EngineRejection
    data class InvalidMove(val reason: RejectionReason) : EngineRejection
}

sealed interface EngineFailure {
    data class IncompatibleConfiguration(val detail: String) : EngineFailure
    data object InitialCatalogEmpty : EngineFailure
    data class CatalogInconsistent(val detail: String) : EngineFailure
    data class OperationFailed(val operation: String, val cause: Exception) : EngineFailure
}

sealed interface EngineEvent {
    data class MoveAccepted(val move: Move) : EngineEvent
    data class ChoiceRequested(val choice: GameChoice) : EngineEvent
    data object ChoiceCancelled : EngineEvent
    data class HumanVictoryAchieved(val reason: HumanVictoryReason) : EngineEvent
    data class SessionFinished(val result: GameResult, val score: Long, val reason: CompletionReason) : EngineEvent
    data class SessionAbandoned(val result: GameResult, val score: Long) : EngineEvent
}

sealed interface EngineResult {
    val snapshot: GameSession?
    class Applied internal constructor(override val snapshot: GameSession, events: List<EngineEvent>) : EngineResult {
        val events: List<EngineEvent> = Collections.unmodifiableList(ArrayList(events))
    }
    data class AlreadyApplied(override val snapshot: GameSession) : EngineResult
    data class Rejected(override val snapshot: GameSession?, val reason: EngineRejection) : EngineResult
    data class Failed(override val snapshot: GameSession?, val failure: EngineFailure) : EngineResult
}
