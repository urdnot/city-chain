package com.cosmicpickle.citychain.session

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class AiReplyDelayTest {
    private class EndpointRandom(private val upper: Boolean) : Random() {
        var calls = 0
        override fun nextBits(bitCount: Int): Int = error("Use the bounded millisecond draw")
        override fun nextInt(from: Int, until: Int): Int {
            assertEquals(1000, from)
            assertEquals(2001, until)
            calls++
            return if (upper) until - 1 else from
        }
    }

    @Test fun drawsOncePerReplyAndWaitsThroughBothInclusiveEndpoints() = runTest {
        for (upper in listOf(false, true)) {
            val random = EndpointRandom(upper)
            val policy = RandomAiReplyDelay(random)
            repeat(2) { reply ->
                var done = false
                val job = launch { policy.await(); done = true }
                runCurrent()
                assertEquals(reply + 1, random.calls)
                advanceTimeBy(if (upper) 1999 else 999)
                runCurrent()
                assertFalse(done)
                advanceTimeBy(1)
                runCurrent()
                assertTrue(done)
                job.join()
            }
        }
    }

    @Test fun cancellationDoesNotRunTheContinuation() = runTest {
        var continued = false
        val job = launch { RandomAiReplyDelay(EndpointRandom(true)).await(); continued = true }
        runCurrent()
        job.cancel()
        runCurrent()
        advanceTimeBy(2000)
        runCurrent()
        assertTrue(job.isCancelled)
        assertFalse(continued)
    }
}
