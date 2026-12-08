package com.cosmicpickle.citychain.domain.search

import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.validation.*
import org.junit.Assert.*
import org.junit.Test

class TurnScopedSearchTest {
    private fun city(id: String, name: String, vararg aliases: String) = City(id, mapOf(GameLanguage.Russian to CityNames(name, aliases.toList())))
    private val aliased = city("alias", "Барнаула", "Аарнаула")
    private val lookup = InMemoryPlayerCitiesLookup(listOf(aliased) + "бвгджз".map { city("b-$it", "Барнаул$it") }, "v1")
    private val resolver = CityNameResolver(lookup)

    @Test fun scopedCandidateSurvivesGlobalCapAndCanonicalCollapse() {
        val global = resolver.resolve("Барнаулл") as NameResolution.Fuzzy
        assertEquals(5, global.candidates.size)
        assertTrue(global.candidates.all { it.name.firstSymbol.letter == 'б' })
        val scoped = resolver.resolve("Барнаулл", 'а') as NameResolution.Fuzzy
        assertEquals("Аарнаула", scoped.candidates.single().name.playedName)
        assertEquals(2, scoped.candidates.single().distance)
        assertEquals(NameResolution.NoMatch, resolver.resolve("Барнаулл", 'ж'))
        assertTrue(resolver.resolve("Барнаула", 'а') is NameResolution.Exact)
    }

    @Test fun validatorUsesSessionLetterRatherThanMistypedFirstLetter() {
        val moscow = city("start", "Москва")
        val config = SessionConfig(GameLanguage.Russian, Difficulty.Easy, "rules", "v1")
        val session = GameSession.newGame("s", config).withAcceptedHistory(listOf(
            Move(Player.App, moscow, GameLanguage.Russian, 'а', LetterRange(5, 6))))
        val validator = PlayerMoveValidator(resolver, "rules")
        val context = ValidationContext(session, session.revision)
        val result = validator.validate("Барнаулл", context) as ValidationResult.Suggestions
        assertEquals("Аарнаула", result.candidates.single().playedName)
        val exact = validator.validate("Барнаула", context) as ValidationResult.Rejected
        assertTrue(exact.reason is RejectionReason.WrongFirstLetter)
    }
}
