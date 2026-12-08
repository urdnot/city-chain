package com.cosmicpickle.citychain.domain.language

import com.cosmicpickle.citychain.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class RussianLanguageSessionTest {
    private val language = GameLanguage.Russian
    private val config = SessionConfig(language, Difficulty.Medium, "test-rules-2", "test-catalog-1")
    private val rules = RussianCityLetterRules()

    @Test fun resultFitsExistingMoveAndSnapshotWithoutRewritingCanonicalName() {
        listOf("Тверь", "Аё", "Ае\u0308", "  Тверь  ").forEach { source ->
            val cityNames = CityNames(source, listOf("Алиас"))
            val city = City("city", mapOf(language to cityNames))
            val found = rules.lastSymbol(cityNames.canonicalName) as CitySymbolResult.Found
            val move = Move(Player.App, city, language, found.letter, found.range)
            val initial = GameSession.newGame("session", config)
            val next = initial.withAcceptedHistory(listOf(move))
            assertEquals(source, next.history.moves.single().canonicalName)
            assertEquals(found.range, next.history.moves.single().letterRange)
            assertEquals(found.letter, next.requiredFirstLetter)
            assertEquals(0L, next.humanScore)
            assertEquals(listOf("Алиас"), cityNames.aliases)
            assertEquals(source, cityNames.canonicalName)
            assertTrue(initial.history.moves.isEmpty())
        }
    }

    @Test fun preparedSequenceUsesLanguageResultsButDoesNotComputeScore() {
        fun prepared(id: String, name: String, player: Player, points: Long): Move {
            val city = City(id, mapOf(language to CityNames(name)))
            val found = rules.lastSymbol(name) as CitySymbolResult.Found
            return Move(player, city, language, found.letter, found.range, points)
        }
        val app = prepared("moscow", "Москва", Player.App, 0)
        val initial = GameSession.newGame("session", config)
        val first = initial.withAcceptedHistory(listOf(app))
        assertEquals('а', first.requiredFirstLetter)
        assertEquals('а', (rules.firstSymbol("Афины") as CitySymbolResult.Found).letter)
        val human = prepared("athens", "Афины", Player.Human, 7)
        val second = first.withAcceptedHistory(first.history.moves + human)
        assertEquals('н', second.requiredFirstLetter)
        assertEquals(7L, second.humanScore)
        assertEquals(Player.App, second.nextPlayer)
        assertEquals(0L, first.humanScore)
    }
}
