package com.cosmicpickle.citychain.domain.model

import java.util.Collections

class CitiesHistory private constructor(val language: GameLanguage, moves: List<Move>, skips: Set<Int>) {
    val moves: List<Move> = Collections.unmodifiableList(ArrayList(moves))
    val usedCityIds: Set<String>
    val humanScore: Long
    val humanCorrectMoves: Int
    internal val nextPlayer: Player

    init {
        val ids = LinkedHashSet<String>()
        var score = 0L
        var correctMoves = 0
        var expectedPlayer = Player.App
        require(skips.all { it in 1..moves.size })
        this.moves.forEachIndexed { index, move ->
            if (index in skips) {
                require(expectedPlayer == Player.Human)
                expectedPlayer = Player.App
            }
            require(move.player == expectedPlayer) { "move $index must belong to $expectedPlayer" }
            expectedPlayer = if (move.player == Player.App) Player.Human else Player.App
            require(move.language == language) { "move $index must use session language $language" }
            require(ids.add(move.cityId)) { "city ${move.cityId} already used" }
            if (move.player == Player.Human) {
                require(move.points <= Long.MAX_VALUE - score) { "humanScore overflows Long" }
                score += move.points
                correctMoves++
            }
        }
        if (moves.size in skips) {
            require(expectedPlayer == Player.Human)
            expectedPlayer = Player.App
        }
        usedCityIds = Collections.unmodifiableSet(ids)
        humanScore = score
        humanCorrectMoves = correctMoves
        nextPlayer = expectedPlayer
    }

    companion object {
        fun of(language: GameLanguage, moves: List<Move>): CitiesHistory = CitiesHistory(language, moves, emptySet())

        internal fun withActions(language: GameLanguage, moves: List<Move>, actions: List<PlayedAction>): CitiesHistory {
            val skips = actions.filter { it.action == GameAction.Skip }.map { it.afterCities }
            require(skips.size == skips.distinct().size)
            return CitiesHistory(language, moves, skips.toSet())
        }
    }
}
