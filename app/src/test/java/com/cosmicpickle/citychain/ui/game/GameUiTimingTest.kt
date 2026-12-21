package com.cosmicpickle.citychain.ui.game

import org.junit.Assert.*
import org.junit.Test

class GameUiTimingTest {
    @Test fun briefBlockNeverDimsAndLongBlockCanReverseMidTransition() {
        val blocked = ControlFade().update(ControlAppearance.TemporarilyBlocked, 1000)
        assertEquals(0f, blocked.at(1199))
        assertEquals(0f, blocked.at(1200))
        assertEquals(0f, blocked.update(ControlAppearance.Ready, 1199).at(1600))
        assertEquals(0.5f, blocked.at(1275))
        assertEquals(1f, blocked.at(1350))

        val ready = blocked.update(ControlAppearance.Ready, 1275)
        assertEquals(0.5f, ready.at(1275))
        assertEquals(0.25f, ready.at(1350))
        assertEquals(0f, ready.at(1425))
        assertEquals(0.25f, ready.update(ControlAppearance.TemporarilyBlocked, 1350).at(1350))
    }

    @Test fun permanentRestrictionAndContextResetHaveNoPendingFade() {
        val pending = ControlFade().update(ControlAppearance.TemporarilyBlocked, 1000)
        assertEquals(1f, pending.update(ControlAppearance.Unavailable, 1050).at(1050))
        assertEquals(0f, pending.update(ControlAppearance.Ready, 1050, reset = true).at(1400))
        assertEquals(0f, ControlFade().at(1400))
        assertEquals(pending, pending.update(ControlAppearance.TemporarilyBlocked, 1100))
    }

    @Test fun waitingUsesContinuousWorkAndMinimumVisibleDuration() {
        val running = FeedbackTiming().update(1000, busy = true, notice = null)
        assertNull(running.update(1299, true, null).waitSince)
        assertNull(running.update(1299, false, null).update(1500, false, null).waitSince)
        val visible = running.update(1200, true, null).update(1300, true, null)
        assertEquals(1300L, visible.waitSince)
        assertEquals(1300L, visible.update(1799, false, null).waitSince)
        assertNull(visible.update(1800, false, null).waitSince)
        assertNull(visible.update(1400, false, null, clear = true).waitSince)
    }

    @Test fun resultImmediatelyReplacesWaitAndKeepsItsOwnReadingDeadline() {
        val original = FeedbackNotice("one", "Good")
        val newer = FeedbackNotice("two", "Wrong letter")
        val waiting = FeedbackTiming().update(0, true, null).update(300, true, null)
        val published = waiting.update(400, false, original)
        assertTrue(published.showResult)
        assertNull(published.waitSince)
        assertEquals(2900L, published.readUntil)
        assertTrue(published.update(2899, true, null).showResult)
        assertFalse(published.update(2900, false, null).showResult)
        val replaced = published.update(650, false, newer)
        assertEquals(newer, replaced.result)
        assertTrue(replaced.update(2900, false, null).showResult)
        assertEquals(3150L, replaced.readUntil)
    }

    @Test fun longMessageAndRepeatedTextKeepStablePerEventTiming() {
        val notice = FeedbackNotice("one", "a".repeat(91))
        val visible = FeedbackTiming().update(1000, false, notice)
        assertEquals(4500L, visible.readUntil)
        val busy = visible.update(2000, true, notice)
        assertEquals(4500L, busy.nextUpdate(3000, notice))
        val wait = busy.update(4500, true, notice)
        assertFalse(wait.showResult)
        assertEquals(wait, wait.update(4600, true, notice))
        assertEquals(8100L, wait.update(4600, false, notice.copy(id = "two")).readUntil)
        assertEquals(FeedbackTiming(), wait.update(4600, false, notice, clear = true))
    }
}
