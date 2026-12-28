package com.cosmicpickle.citychain.domain.model

enum class GameAction { Skip, TextHint, ChangeLetter, Joker }

/** Absolute opening values, also used to replay a checkpoint before the first city. */
data class StartingResources(val stock: ActionStock = ActionStock(), val lives: Int? = null) {
    init { require(lives == null || lives > 0) }
}

data class ActionStock(val skip: Int = 0, val textHint: Int = 0, val changeLetter: Int = 0, val joker: Int = 0) {
    init { require(skip >= 0 && textHint >= 0 && changeLetter >= 0 && joker >= 0) }

    operator fun get(action: GameAction) = when (action) {
        GameAction.Skip -> skip
        GameAction.TextHint -> textHint
        GameAction.ChangeLetter -> changeLetter
        GameAction.Joker -> joker
    }

    internal fun spend(action: GameAction) = when (action) {
        GameAction.Skip -> copy(skip = skip - 1)
        GameAction.TextHint -> copy(textHint = textHint - 1)
        GameAction.ChangeLetter -> copy(changeLetter = changeLetter - 1)
        GameAction.Joker -> copy(joker = joker - 1)
    }
}

data class ActionReward(val threshold: Int, val limit: Int) {
    init { require(threshold > 0 && limit > 0) }

    internal fun grant(stock: Int, before: Long, after: Long): Int {
        val crossed = after / threshold - before / threshold
        return stock + crossed.coerceAtMost((limit - stock).coerceAtLeast(0).toLong()).toInt()
    }
}

data class ActionRewards(
    val skip: ActionReward = ActionReward(1000, 5),
    val textHint: ActionReward = ActionReward(5, 5),
    val changeLetter: ActionReward = ActionReward(3000, 3),
    val joker: ActionReward = ActionReward(5000, 1),
) {
    internal fun capped(stock: ActionStock) = ActionStock(
        stock.skip.coerceAtMost(skip.limit),
        stock.textHint.coerceAtMost(textHint.limit),
        stock.changeLetter.coerceAtMost(changeLetter.limit),
        stock.joker.coerceAtMost(joker.limit),
    )

    internal fun afterMove(actions: GameActions, move: Move): GameActions {
        if (!move.isIndependentAnswer) return actions
        val earned = Math.addExact(actions.earned, move.points)
        val answers = Math.addExact(actions.answers, 1)
        val stock = actions.stock
        return actions.copy(earned = earned, answers = answers, stock = ActionStock(
            skip.grant(stock.skip, actions.earned, earned),
            textHint.grant(stock.textHint, actions.answers.toLong(), answers.toLong()),
            changeLetter.grant(stock.changeLetter, actions.earned, earned),
            joker.grant(stock.joker, actions.earned, earned),
        ))
    }
}

enum class HistoryActionOrigin { Resource, LifeLost }

/** [afterCities] is the number of accepted cities when this action was committed. */
data class PlayedAction(val action: GameAction, val afterCities: Int, val letter: Char, val replacement: Char? = null,
    val origin: HistoryActionOrigin = HistoryActionOrigin.Resource) {
    init {
        require(afterCities > 0 && letter.isLetter())
        require(action != GameAction.TextHint)
        require(origin != HistoryActionOrigin.LifeLost || action == GameAction.Joker)
        require((action == GameAction.ChangeLetter) == (replacement != null))
        require(replacement == null || replacement != letter && replacement.isLetter())
    }
}

data class TextCityHint(val cityId: String, val name: String, val input: String)

data class GameActions(
    val stock: ActionStock = ActionStock(),
    val earned: Long = 0,
    val answers: Int = 0,
    val history: List<PlayedAction> = emptyList(),
    val letters: List<Char> = emptyList(),
    val jokerActive: Boolean = false,
    val textHint: TextCityHint? = null,
) {
    init {
        require(earned >= 0 && answers >= 0)
        require(letters.isEmpty() || letters.size == 3 && letters.distinct().size == 3)
    }

    internal fun nextTurn() = copy(letters = emptyList(), jokerActive = false, textHint = null)
}
