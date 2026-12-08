package com.cosmicpickle.citychain.ui.game

import com.cosmicpickle.citychain.domain.model.LetterRange
import org.junit.Assert.*
import org.junit.Test

class HistoryPresentationTest {
    private fun city(name: String) = PlayedCity(name, LetterRange(0, 1))

    @Test fun appendsDuringBothPhasesDoNotReplaceCurrentAndArePresentedInOrder() {
        val first = city("Москва")
        val state = HistoryPresentation(listOf(first))
        assertNull(state.begin())
        val second = city("Анапа")
        state.accept(listOf(first, second))
        val human = state.begin()!!
        assertEquals(1, state.presentedCount)
        assertEquals(HistoryPhase.ScrollToTail, state.phase)
        assertNull(state.begin())
        val third = city("Афины")
        state.accept(listOf(first, second, third))
        assertEquals(human, state.current)
        state.reveal(human)
        val fourth = city("Нью-Йорк")
        state.accept(listOf(first, second, third, fourth))
        assertEquals(HistoryPhase.Reveal, state.phase)
        state.commit(human); state.finish(human)
        assertEquals(2, state.presentedCount)
        for (index in 2..3) {
            val next = state.begin()!!
            assertEquals(index, next.index)
            state.reveal(next); state.commit(next); state.finish(next)
        }
        assertEquals(4, state.presentedCount)
        assertNull(state.begin())
        val recreated = HistoryPresentation(state.accepted)
        assertEquals(4, recreated.presentedCount)
        assertNull(recreated.begin())
    }

    @Test fun replacedPrefixInvalidatesOldCompletionAndUsesNewBaseline() {
        val first = city("Москва")
        val state = HistoryPresentation(listOf(first))
        state.accept(listOf(first, city("Анапа")))
        val stale = state.begin()!!
        state.accept(listOf(city("Рим")))
        state.reveal(stale); state.commit(stale); state.finish(stale)
        assertFalse(state.isCurrent(stale))
        assertEquals(1, state.presentedCount)
        assertEquals(HistoryPhase.Idle, state.phase)
        assertNull(state.begin())
        val recreated = HistoryPresentation(state.accepted)
        assertEquals(state.accepted.size, recreated.presentedCount)
        assertNull(recreated.begin())
    }
}
