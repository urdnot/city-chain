package com.cosmicpickle.citychain.domain.model

import java.util.Collections

class CitiesHistory private constructor(val language: GameLanguage, moves: List<Move>) {
    val moves: List<Move> = Collections.unmodifiableList(ArrayList(moves))
    val usedCityIds: Set<String>
    val humanScore: Long
    val humanCorrectMoves: Int get() = moves.size / 2

    init {
        val ids = LinkedHashSet<String>()
        var score = 0L
        this.moves.forEachIndexed { index, move ->
            val expectedPlayer = if (index % 2 == 0) Player.App else Player.Human
            require(move.player == expectedPlayer) { "move $index must belong to $expectedPlayer" }
            require(move.language == language) { "move $index must use session language $language" }
            require(ids.add(move.cityId)) { "city ${move.cityId} already used" }
            if (move.player == Player.Human) {
                require(move.points <= Long.MAX_VALUE - score) { "humanScore overflows Long" }
                score += move.points
            }
        }
        usedCityIds = Collections.unmodifiableSet(ids)
        humanScore = score
    }

    companion object {
        fun of(language: GameLanguage, moves: List<Move>): CitiesHistory = CitiesHistory(language, moves)
    }
}
