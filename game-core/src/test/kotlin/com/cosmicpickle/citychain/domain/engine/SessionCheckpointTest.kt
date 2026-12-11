package com.cosmicpickle.citychain.domain.engine

import org.junit.Assert.*
import org.junit.Test

class SessionCheckpointTest {
    @Test fun restoreChoiceAndPendingReplyWithoutSearchingOrReplaying() {
        val first = EngineFixture()
        first.start()
        val choice = (first.submit("Афини") as EngineResult.Applied).snapshot
        val second = EngineFixture()
        val restored = second.engine.restore(SessionCheckpoint.from(choice))
        assertEquals(SessionCheckpoint.from(choice), SessionCheckpoint.from(restored))
        assertEquals(0, second.visits)
        val accepted = (second.engine.confirmCandidate(second.header(), restored.pendingChoice!!.token, "athens")
            as EngineResult.Applied).snapshot
        val third = EngineFixture()
        val pending = third.engine.restore(SessionCheckpoint.from(accepted))
        assertEquals(accepted.history.moves, pending.history.moves)
        assertEquals(accepted.countryCounts, pending.countryCounts)
        assertEquals(accepted.humanScore, pending.humanScore)
        assertEquals(accepted.status, pending.status)
        assertEquals(0, third.visits)
        assertTrue(third.aiMove() is EngineResult.Applied)
    }
}
