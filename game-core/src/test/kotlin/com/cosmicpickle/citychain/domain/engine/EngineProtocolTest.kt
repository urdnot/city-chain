package com.cosmicpickle.citychain.domain.engine

import com.cosmicpickle.citychain.domain.ai.testScoreTargets
import com.cosmicpickle.citychain.domain.ai.RandomSource
import com.cosmicpickle.citychain.domain.catalog.InMemoryAICitiesStore
import com.cosmicpickle.citychain.domain.search.InMemoryPlayerCitiesLookup
import org.junit.Assert.*
import org.junit.Test

class EngineProtocolTest {
    @Test fun invalidHeadersCannotBeConstructed() {
        assertThrows(IllegalArgumentException::class.java) { CommandHeader(" ", "s", 0) }
        assertThrows(IllegalArgumentException::class.java) { CommandHeader("id", "", 0) }
        assertThrows(IllegalArgumentException::class.java) { CommandHeader("id", "s", -1) }
    }

    @Test fun freshEngineHasNoSessionAndRejectsCommandsWithoutSources() {
        val store = InMemoryAICitiesStore(emptyList(), "v1")
        val engine = GameEngine(testScoreTargets, InMemoryPlayerCitiesLookup(emptyList(), "v1"), store, store,
            RandomSource { error("No random call") }, "rules")
        assertNull(engine.snapshot())
        val result = engine.execute(EngineCommand.Submit(CommandHeader("input", "s", 0), "Москва")) as EngineResult.Rejected
        assertEquals(EngineRejection.NotStarted, result.reason)
        assertNull(result.snapshot)
        assertNull(engine.snapshot())
    }
}
