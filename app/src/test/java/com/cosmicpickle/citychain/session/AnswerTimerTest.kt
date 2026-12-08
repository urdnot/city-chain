package com.cosmicpickle.citychain.session

import org.junit.Assert.*
import org.junit.Test

class AnswerTimerTest {
    @Test fun waitsForInputAndPreservesElapsedAcrossRecreationAndTemporaryLocks() {
        val timer = AnswerTimer()
        timer.update("one", 1, false, true, 10)
        assertNull(timer.duration(20))
        timer.update("one", 1, true, true, 30)
        timer.update("one", 1, false, true, 40)
        timer.update("one", 1, false, false, 50)
        timer.update("one", 1, true, false, 70)
        timer.update("one", 1, true, true, 100)
        assertEquals(25L, timer.duration(105))
    }

    @Test fun continuationKeepsMinimumAndNewSessionStartsEmpty() {
        val timer = AnswerTimer()
        timer.update("one", 1, true, true, 0)
        timer.accept(timer.duration(80))
        timer.update("one", 2, false, true, 100)
        assertNull(timer.duration(500))
        timer.update("one", 3, true, true, 600)
        timer.accept(timer.duration(700))
        assertEquals(80L, timer.best)
        timer.update("two", 1, true, true, 800)
        assertNull(timer.best)
        assertEquals(5L, timer.duration(805))
    }
}
