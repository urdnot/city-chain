package com.cosmicpickle.citychain.domain.engine

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

internal fun concurrent(first: () -> EngineResult, second: () -> EngineResult): List<EngineResult> {
    val executor = Executors.newFixedThreadPool(2)
    return try {
        val a = executor.submit(Callable { first() })
        val b = executor.submit(Callable { second() })
        listOf(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS))
    } finally {
        executor.shutdownNow()
    }
}

class EngineCommandIdentityTest {
    @Test fun repeatedStartReturnsCurrentSnapshotWithoutNewReadsOrEvents() {
        val f = EngineFixture()
        val first = f.start() as EngineResult.Applied
        val reads = listOf(f.visits, f.draws, f.nameReads, f.dataReads)
        assertSame(first.snapshot, (f.start() as EngineResult.AlreadyApplied).snapshot)
        assertEquals(reads, listOf(f.visits, f.draws, f.nameReads, f.dataReads))
        val conflict = f.start(f.config.copy(scoringVersion = 2)) as EngineResult.Rejected
        assertEquals(EngineRejection.CommandIdConflict, conflict.reason)
        assertEquals(EngineRejection.CommandIdConflict, (f.engine.execute(
            EngineCommand.Start(f.header("start", 1), f.config)) as EngineResult.Rejected).reason)
        assertSame(first.snapshot, f.engine.snapshot())
    }

    @Test fun concurrentStartsCommitExactlyOnce() {
        val f = EngineFixture()
        val command = EngineCommand.Start(f.header("start", 0), f.config)
        val results = concurrent({ f.engine.execute(command) }, { f.engine.execute(command) })
        assertEquals(1, results.count { it is EngineResult.Applied })
        assertEquals(1, results.count { it is EngineResult.AlreadyApplied })
        assertEquals(1, f.visits)
        assertEquals(1L, f.engine.snapshot()!!.revision)
        assertEquals(1, f.engine.snapshot()!!.history.moves.size)
    }

    @Test fun reentrantCallbackGetsBusyWithoutPartialPublication() {
        val f = EngineFixture()
        var nested: EngineResult? = null
        f.onVisit = {
            assertNull(f.engine.snapshot())
            nested = f.engine.execute(EngineCommand.Abandon(f.header("nested", 0)))
        }
        assertTrue(f.start() is EngineResult.Applied)
        assertEquals(EngineRejection.Busy, (nested as EngineResult.Rejected).reason)
        assertEquals(1, f.visits)
        assertNull((nested as EngineResult.Rejected).snapshot)
    }
}
