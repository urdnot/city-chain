package com.cosmicpickle.citychain.session

import androidx.annotation.StringRes
import com.cosmicpickle.citychain.domain.model.ChoiceToken
import com.cosmicpickle.citychain.domain.engine.EngineRejection

enum class GameStep { Idle, Engine, Ranking, AutoConfirm, CancellingChoice, WaitingForAi }
sealed interface GameMessage {
    data class SavedText(@StringRes val text: Int, val argument: String) : GameMessage
    data object HintExhausted : GameMessage
    data class Praise(@StringRes val text: Int) : GameMessage
    data class Rejected(val reason: EngineRejection, @StringRes val text: Int) : GameMessage
}
data class GameHint(val generation: Long, val token: ChoiceToken?, val draftVersion: Long, val cityId: String, val playedName: String)
data class DraftCursorRequest(val id: Long, val sessionId: String, val draftVersion: Long, val text: String,
    val start: Int = text.length, val end: Int = text.length, val openIme: Boolean = false)
data class GamePresentation(val step: GameStep = GameStep.Idle, val hint: GameHint? = null, val message: GameMessage? = null,
    val cursorRequest: DraftCursorRequest? = null, val lastPlayerLetter: Char? = null,
    val silentAiReply: Boolean = false, val letterDialog: Boolean = false, val messageId: Long? = null)
