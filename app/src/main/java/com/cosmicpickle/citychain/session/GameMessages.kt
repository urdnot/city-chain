package com.cosmicpickle.citychain.session

import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.domain.engine.EngineRejection
import com.cosmicpickle.citychain.domain.language.NameIssue
import com.cosmicpickle.citychain.domain.validation.RejectionReason

private val praise = intArrayOf(R.string.praise, R.string.praise_excellent, R.string.praise_keep_going, R.string.praise_correct)
private val missing = intArrayOf(R.string.no_city, R.string.no_city_database, R.string.no_city_unknown)
private val repeated = intArrayOf(R.string.already_used, R.string.already_used_before, R.string.already_used_game, R.string.already_used_another)
private val empty = intArrayOf(R.string.enter_city, R.string.name_city, R.string.type_city, R.string.choose_city)

/** Stable resource names keep the selected wording across app rebuilds. */
private val savedMessageIds = mapOf(
    "praise" to R.string.praise,
    "praise_excellent" to R.string.praise_excellent,
    "praise_keep_going" to R.string.praise_keep_going,
    "praise_correct" to R.string.praise_correct,
    "no_city" to R.string.no_city,
    "no_city_database" to R.string.no_city_database,
    "no_city_unknown" to R.string.no_city_unknown,
    "already_used" to R.string.already_used,
    "already_used_before" to R.string.already_used_before,
    "already_used_game" to R.string.already_used_game,
    "already_used_another" to R.string.already_used_another,
    "enter_city" to R.string.enter_city,
    "name_city" to R.string.name_city,
    "type_city" to R.string.type_city,
    "choose_city" to R.string.choose_city,
    "action_unavailable" to R.string.action_unavailable,
    "invalid_city" to R.string.invalid_city,
    "wrong_letter" to R.string.wrong_letter,
    "name_too_long" to R.string.name_too_long,
    "city_rejected" to R.string.city_rejected,
)

internal data class SavedMessage(val key: String, val argument: String = "") {
    fun restore(): GameMessage? {
        if (key == "hint_exhausted") return GameMessage.HintExhausted
        val text = savedMessageIds[key] ?: return null
        if (text in praise) return GameMessage.Praise(text)
        return GameMessage.SavedText(text, argument)
    }

    companion object {
        fun from(message: GameMessage?): SavedMessage? {
            val text = when (message) {
                null -> return null
                GameMessage.HintExhausted -> return SavedMessage("hint_exhausted")
                is GameMessage.Praise -> message.text
                is GameMessage.Rejected -> message.text
                is GameMessage.SavedText -> message.text
            }
            val key = savedMessageIds.entries.firstOrNull { it.value == text }?.key ?: return null
            val reason = ((message as? GameMessage.Rejected)?.reason as? EngineRejection.InvalidMove)?.reason
            val arg = when (reason) {
                is RejectionReason.InputTooLong -> reason.maximum.toString()
                is RejectionReason.WrongFirstLetter -> reason.expected.toString()
                else -> (message as? GameMessage.SavedText)?.argument.orEmpty()
            }
            return SavedMessage(key, arg)
        }
    }
}

internal class GameMessages(private val choose: (Int) -> Int) {
    private fun IntArray.pick() = this[choose(size)]

    fun accepted() = GameMessage.Praise(praise.pick())

    fun rejected(rejection: EngineRejection): GameMessage.Rejected {
        val text = when (val reason = (rejection as? EngineRejection.InvalidMove)?.reason) {
            null -> R.string.action_unavailable
            RejectionReason.NoMatch -> missing.pick()
            is RejectionReason.CityAlreadyUsed -> repeated.pick()
            is RejectionReason.InvalidName ->
                if (reason.issue == NameIssue.EmptyInput) empty.pick() else R.string.invalid_city
            is RejectionReason.WrongFirstLetter -> R.string.wrong_letter
            is RejectionReason.InputTooLong -> R.string.name_too_long
            else -> R.string.city_rejected
        }
        return GameMessage.Rejected(rejection, text)
    }
}
