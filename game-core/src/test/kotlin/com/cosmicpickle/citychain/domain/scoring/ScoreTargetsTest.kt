package com.cosmicpickle.citychain.domain.scoring

import org.junit.Assert.assertThrows
import org.junit.Test

class ScoreTargetsTest {
    @Test fun everyTargetMustBePositive() {
        assertThrows(IllegalArgumentException::class.java) { ScoreTargets(0, 1, 1) }
        assertThrows(IllegalArgumentException::class.java) { ScoreTargets(1, -1, 1) }
        assertThrows(IllegalArgumentException::class.java) { ScoreTargets(1, 1, 0) }
    }
}
