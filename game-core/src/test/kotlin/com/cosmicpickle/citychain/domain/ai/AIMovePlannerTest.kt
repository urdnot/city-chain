package com.cosmicpickle.citychain.domain.ai

import com.cosmicpickle.citychain.domain.catalog.testCity

import com.cosmicpickle.citychain.domain.catalog.*
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.domain.model.GameSession
import com.cosmicpickle.citychain.domain.model.SessionConfig
import com.cosmicpickle.citychain.domain.search.InMemoryPlayerCitiesLookup
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class AIMovePlannerTest {
    private fun store(vararg entries: AICandidate) = InMemoryAICitiesStore(entries.toList(), "v1")
    private val noDraws = RandomSource { error("Randomness must not be used") }

    @Test fun weightsMatchKnownValues() {
        val planner = AIMovePlanner(store(), noDraws)
        assertEquals(0.1, planner.selectionWeight(0.0), 1e-15)
        assertEquals(0.325, planner.selectionWeight(0.5), 1e-15)
        assertEquals(1.0, planner.selectionWeight(1.0), 1e-15)
    }

    @Test fun emptyUsedAndSingleCandidateRequireNoRandomDraws() {
        assertNull(AIMovePlanner(store(), noDraws).chooseMove(Difficulty.Easy, null, emptySet(), SelectionMode.HINT))
        val only = rankedCity("1", "Тверь")
        val planner = AIMovePlanner(store(only), noDraws)
        assertSame(only, planner.chooseMove(Difficulty.Easy, null, emptySet(), SelectionMode.HINT))
        assertSame(only, planner.chooseMove(Difficulty.Easy, 'т', emptySet(), SelectionMode.HINT))
        assertNull(planner.chooseMove(Difficulty.Easy, 'м', emptySet(), SelectionMode.HINT))
        assertNull(planner.chooseMove(Difficulty.Easy, null, hashSetOf("1"), SelectionMode.HINT))
    }

    @Test fun strictReplacementBoundaryForEqualAndUnequalWeights() {
        val first = rankedCity("1", rank = 0.0)
        val second = rankedCity("2", rank = 0.0)
        fun choose(a: AICandidate, b: AICandidate, draw: Double): String? =
            AIMovePlanner(store(a, b), RandomSource { draw }).chooseMove(Difficulty.Easy, null, emptySet(), SelectionMode.HINT)?.cityId
        assertEquals("2", choose(first, second, 0.0))
        assertEquals("2", choose(first, second, 0.49))
        assertEquals("1", choose(first, second, 0.5))
        assertEquals("1", choose(first, second, Math.nextDown(1.0)))

        val known = rankedCity("1", rank = 1.0)
        val probability = 0.1 / 1.1
        assertEquals("2", choose(known, second, Math.nextDown(probability)))
        assertEquals("1", choose(known, second, probability))
    }

    @Test fun usedCitiesDoNotConsumeWeightOrRandomness() {
        val usedA = rankedCity("used-a", rank = 1.0)
        val usedB = rankedCity("used-b", rank = 1.0)
        val first = rankedCity("a", rank = 0.0)
        val second = rankedCity("b", rank = 0.0)
        var draws = 0
        val planner = AIMovePlanner(store(usedA, first, usedB, second), RandomSource { draws++; 0.49 })
        val used = hashSetOf("used-a", "used-b")
        assertEquals("b", planner.chooseMove(Difficulty.Easy, null, used, SelectionMode.HINT)!!.cityId)
        assertEquals(1, draws)
        assertEquals(setOf("used-a", "used-b"), used)
    }

    @Test fun invalidRandomValuesAndRandomFailuresPropagate() {
        val catalog = store(rankedCity("1"), rankedCity("2"))
        listOf(-0.01, 1.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY).forEach { draw ->
            assertThrows(IllegalArgumentException::class.java) {
                AIMovePlanner(catalog, RandomSource { draw }).chooseMove(Difficulty.Easy, null, emptySet(), SelectionMode.HINT)
            }
        }
        val failure = IllegalStateException("random unavailable")
        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            AIMovePlanner(catalog, RandomSource { throw failure }).chooseMove(Difficulty.Easy, null, emptySet(), SelectionMode.HINT)
        })
    }

    @Test fun seedAndOrderReproduceSelection() {
        val entries = (0..10).map { rankedCity("$it", rank = it / 10.0) }
        val catalog = InMemoryAICitiesStore(entries, "v1")
        fun selections(): List<String> {
            val planner = AIMovePlanner(catalog, KotlinRandomSource(Random(5005)))
            return List(30) { planner.chooseMove(Difficulty.Hard, null, emptySet(), SelectionMode.HINT)!!.cityId }
        }
        assertEquals(selections(), selections())
    }

    private class OneShotStore(
        private val entries: List<AICandidate>,
        private val failAfter: Int? = null,
    ) : AICitiesStore {
        override val language = GameLanguage.Russian
        override val catalogVersion = "v1"
        val failure = IllegalStateException("source failed")
        var visits = 0
        var emitted = 0
        var requested: AICandidateQuery? = null

        override fun visitCandidates(query: AICandidateQuery, consume: (AICandidate) -> Unit) {
            check(++visits == 1) { "Source cannot be read twice" }
            requested = query
            for (entry in entries) {
                if (failAfter == emitted) throw failure
                consume(entry)
                emitted++
            }
            if (failAfter == emitted) throw failure
        }
    }

    @Test fun onePassSkipsPlayedAliasAndLeavesSessionUntouched() {
        val petersburg = rankedCity("p", "Санкт-Петербург", aliases = listOf("Питер"))
        val samara = rankedCity("s", "Самара")
        val lookup = InMemoryPlayerCitiesLookup(listOf(petersburg.testCity(listOf("Питер"))), "v1")
        val used = hashSetOf(lookup.findName("p", "Питер")!!.cityId)
        val before = used.toSet()
        val session = GameSession.newGame("s", SessionConfig(GameLanguage.Russian, Difficulty.Medium, "r", "v1"))
        val history = session.history
        val status = session.status
        val source = OneShotStore(listOf(petersburg, samara))
        val selected = AIMovePlanner(source, noDraws).chooseMove(Difficulty.Medium, 'с', used, SelectionMode.HINT)!!
        assertSame(samara, selected)
        assertEquals("Самара", selected.canonicalName)
        assertEquals(AICandidateQuery('с', 2), source.requested)
        assertEquals(1, source.visits)
        assertEquals(2, source.emitted)
        assertEquals(before, used)
        assertSame(history, session.history)
        assertSame(status, session.status)
        assertEquals(0L, session.humanScore)
    }

    @Test fun sourceErrorsBeforeAndAfterProvisionalChoiceNeverBecomeNoMove() {
        for (failAfter in listOf(0, 1)) {
            val source = OneShotStore(listOf(rankedCity("1")), failAfter)
            val planner = AIMovePlanner(source, noDraws)
            assertSame(source.failure, assertThrows(IllegalStateException::class.java) {
                planner.chooseMove(Difficulty.Hard, null, emptySet(), SelectionMode.HINT)
            })
            assertEquals(1, source.visits)
            assertEquals(failAfter, source.emitted)
        }
    }
}
