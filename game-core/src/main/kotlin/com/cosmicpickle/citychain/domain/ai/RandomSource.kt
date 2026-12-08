package com.cosmicpickle.citychain.domain.ai

import kotlin.random.Random

fun interface RandomSource {
    /** Returns a finite value in [0,1). */
    fun nextDouble(): Double
}

class KotlinRandomSource(private val random: Random = Random.Default) : RandomSource {
    override fun nextDouble(): Double = random.nextDouble()
}
