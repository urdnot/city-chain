package com.cosmicpickle.citychain.domain.scoring

import com.cosmicpickle.citychain.domain.catalog.*
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.search.InMemoryPlayerCitiesLookup
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.pow

class PlayerScoreCalculatorTest {
    @Test fun versionOneReferenceTable() {
        val expected = listOf(100L, 90L, 80L, 70L, 60L, 50L, 40L, 30L, 30L, 20L, 20L)
        expected.forEachIndexed { index, points ->
            val actual = PlayerScoreCalculator.calculatePoints(index / 10.0)
            assertEquals("F=${index / 10.0}", points, actual)
            assertTrue(actual in 20L..100L)
            assertEquals(0L, actual % 10)
        }
        assertEquals(1, PlayerScoreCalculator.VERSION)
    }

    @Test fun rejectsInvalidRanksInsteadOfClamping() {
        listOf(-0.001, 1.001, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY).forEach {
            assertThrows(IllegalArgumentException::class.java) { PlayerScoreCalculator.calculatePoints(it) }
        }
    }

    @Test fun halvesRoundUpAndFormulaCrossesEveryRoundingBoundary() {
        for (raw in 25..95 step 10) {
            val lower = (raw / 10 * 10).toLong()
            assertEquals(lower, PlayerScoreCalculator.roundToScoreStep(raw - 1e-9))
            assertEquals(lower + 10, PlayerScoreCalculator.roundToScoreStep(raw.toDouble()))
            assertEquals(lower + 10, PlayerScoreCalculator.roundToScoreStep(raw + 1e-9))
            val boundaryRank = 1.0 - ((raw - 20) / 80.0).pow(2.0 / 3.0)
            assertEquals(lower, PlayerScoreCalculator.calculatePoints(boundaryRank + 1e-9))
            assertEquals(lower + 10, PlayerScoreCalculator.calculatePoints(boundaryRank - 1e-9))
        }
    }

    @Test fun rewardIsMonotoneBoundedAndAlwaysAMultipleOfTen() {
        var previous = 100L
        for (step in 0..10_000) {
            val points = PlayerScoreCalculator.calculatePoints(step / 10_000.0)
            assertTrue(points <= previous)
            assertTrue(points in 20L..100L)
            assertEquals(0L, points % 10)
            previous = points
        }
    }

    @Test fun aliasesAndModesUseSameRankWithoutApplyingOrRepricingMoves() {
        val candidate = rankedCity("athens", "Афины", rank = 0.5, aliases = listOf("Афина"))
        val catalog = InMemoryAICitiesStore(listOf(candidate), "v1")
        val city = candidate.testCity(listOf("Афина"))
        val lookup = InMemoryPlayerCitiesLookup(listOf(city), "v1")
        for (mode in Difficulty.entries) {
            val config = SessionConfig(GameLanguage.Russian, mode, "rules", "v1")
            val app = Move(Player.App, rankedCity("moscow").testCity(), config.language, 'а', LetterRange(5, 6))
            val session = GameSession.newGame("session", config).withAcceptedHistory(listOf(app))
            val beforeMoves = session.history.moves
            for (name in listOf("Афины", "Афина")) {
                val match = lookup.findName(candidate.cityId, name)!!
                val rank = catalog.find(match.cityId)!!.familiarityRank
                repeat(2) { assertEquals(50L, PlayerScoreCalculator.calculatePoints(rank)) }
            }
            assertSame(beforeMoves, session.history.moves)
            assertEquals(0L, session.humanScore)
            assertEquals(setOf("moscow"), session.usedCityIds)
            assertEquals(GameStatus.HumanTurn, session.status)

            val human = Move(Player.Human, city, config.language, 'н', LetterRange(3, 4),
                PlayerScoreCalculator.calculatePoints(candidate.data.familiarityRank))
            val accepted = session.withAcceptedHistory(listOf(app, human))
            PlayerScoreCalculator.calculatePoints(0.0)
            assertEquals(50L, accepted.humanScore)
            assertEquals(50L, accepted.history.moves.last().points)
            assertEquals(0L, session.humanScore)
        }
    }
}
