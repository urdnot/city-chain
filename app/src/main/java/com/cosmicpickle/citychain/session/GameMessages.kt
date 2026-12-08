package com.cosmicpickle.citychain.session

import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.domain.engine.EngineRejection
import com.cosmicpickle.citychain.domain.language.NameIssue
import com.cosmicpickle.citychain.domain.validation.RejectionReason

private val praise = intArrayOf(R.string.praise, R.string.praise_excellent, R.string.praise_keep_going, R.string.praise_correct)
private val missing = intArrayOf(R.string.no_city, R.string.no_city_database, R.string.no_city_unknown)
private val repeated = intArrayOf(R.string.already_used, R.string.already_used_before, R.string.already_used_game, R.string.already_used_another)
private val empty = intArrayOf(R.string.enter_city, R.string.name_city, R.string.type_city, R.string.choose_city)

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
