package com.cosmicpickle.citychain.domain.ai

import com.cosmicpickle.citychain.domain.catalog.*
import com.cosmicpickle.citychain.domain.language.letterIndex
import com.cosmicpickle.citychain.domain.model.*
import kotlin.math.pow
import org.junit.Assert.*
import org.junit.Test

class LetterWeightsTest {
    @Test fun fixedTablesAndIndependentHistory() {
        val ru = LetterWeights(GameLanguage.Russian)
        val a = letterIndex('а')
        val base = 20.0.pow(0.9)
        assertEquals(base, ru[a], 1e-12)
        assertEquals(21.0.pow(0.9), LetterWeights(GameLanguage.Ukrainian)[a], 1e-12)
        assertEquals(27.0.pow(0.9), LetterWeights(GameLanguage.English)[letterIndex('b')], 1e-12)
        assertEquals(2.0.pow(0.9), LetterWeights(GameLanguage.Ukrainian)[letterIndex('і')], 1e-12)
        ru.record('а')
        assertEquals(base / 4, ru[a], 1e-12)
        ru.record('а')
        assertEquals(base / 9, ru[a], 1e-12)
        assertEquals(1.0, ru[letterIndex('щ')], 0.0)
        assertEquals(base, LetterWeights(GameLanguage.Russian)[a], 1e-12)
    }

    @Test fun openingUsesGameEndingAndHintsIgnoreHistory() {
        val store = InMemoryAICitiesStore(listOf(rankedCity("r", "Тверь"), rankedCity("a", "Москва")), "v")
        val planner = AIMovePlanner(store, RandomSource { 0.6 })
        fun pick(mode: SelectionMode) = planner.chooseMove(Difficulty.Easy, null, emptySet(), mode)!!.cityId
        assertEquals("a", pick(SelectionMode.APP_MOVE))
        assertEquals("a", pick(SelectionMode.APP_MOVE))
        assertEquals("r", pick(SelectionMode.HINT))
        planner.recordAppMove('а')
        assertEquals("r", pick(SelectionMode.APP_MOVE))
        assertEquals("r", pick(SelectionMode.HINT))
        planner.recordAppMove('р')
        assertEquals("a", pick(SelectionMode.APP_MOVE))
    }
}
