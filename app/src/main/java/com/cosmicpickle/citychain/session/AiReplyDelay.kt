package com.cosmicpickle.citychain.session

import kotlinx.coroutines.delay
import kotlin.random.Random

fun interface AiReplyDelay {
    suspend fun await()
}

/** Presentation timing has its own randomness, independent of the game engine. */
class RandomAiReplyDelay(private val random: Random = Random(System.nanoTime())) : AiReplyDelay {
    override suspend fun await() {
        delay(random.nextInt(1000, 2001).toLong())
    }
}
