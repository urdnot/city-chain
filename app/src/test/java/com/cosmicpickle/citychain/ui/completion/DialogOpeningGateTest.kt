package com.cosmicpickle.citychain.ui.completion

import org.junit.Assert.*
import org.junit.Test

class DialogOpeningGateTest {
    private val hidden = ImeObservation(known = true, settled = true)
    @Test fun historyWaitsForItsOwnSettledWindow() {
        val gate = DialogOpeningGate("history-2")
        assertFalse(gate.observe("history-1", hidden))
        assertFalse(gate.observe("history-2", hidden.copy(visible = true)))
        assertFalse(gate.observe("history-2", hidden.copy(animations = 1, settled = false)))
        assertFalse(gate.observe("history-2", hidden.copy(settled = false)))
        assertTrue(gate.observe("history-2", hidden))
    }
    @Test fun hiddenIdleShowsWithoutAnAnimation() {
        val gate = DialogOpeningGate("one")
        assertTrue(gate.observe("one", hidden))
        assertEquals(DialogOpeningPhase.Visible, gate.phase)
    }
    @Test fun visibilityFalseDoesNotEndAnActiveAnimation() {
        val gate = DialogOpeningGate("one")
        assertFalse(gate.observe("one", hidden.copy(animations = 1)))
        assertFalse(gate.observe("one", hidden.copy(bottom = 10)))
        assertFalse(gate.observe("one", hidden.copy(settled = false)))
        assertTrue(gate.observe("one", hidden))
    }
    @Test fun openingCancelledHideAndUnknownAttachmentKeepWaiting() {
        val gate = DialogOpeningGate("one")
        for (observation in listOf(ImeObservation(), hidden.copy(visible = true),
            hidden.copy(visible = true, animations = 1), hidden.copy(visible = true, bottom = 300)))
            assertFalse(gate.observe("one", observation))
        assertTrue(gate.observe("one", hidden))
    }
    @Test fun cancelledAndStaleRequestsCannotShow() {
        val gate = DialogOpeningGate("one")
        assertFalse(gate.observe("old", hidden)); gate.cancel()
        assertFalse(gate.observe("one", hidden)); assertEquals(DialogOpeningPhase.Hidden, gate.phase)
        val next = DialogOpeningGate("two")
        assertFalse(next.observe("one", hidden)); assertTrue(next.observe("two", hidden))
    }
    @Test fun visibleGateDoesNotHideAgainOnImeOrRecreation() {
        val gate = DialogOpeningGate("one", alreadyVisible = true)
        assertTrue(gate.observe("one", hidden.copy(visible = true, bottom = 300, animations = 1)))
        assertTrue(gate.observe("one", ImeObservation()))
    }
    @Test fun reattachmentRequiresANewKnownSettledSample() {
        val gate = DialogOpeningGate("one")
        assertFalse(gate.observe("one", ImeObservation()))
        assertFalse(gate.observe("one", hidden.copy(settled = false)))
        assertTrue(gate.observe("one", hidden))
    }
}
