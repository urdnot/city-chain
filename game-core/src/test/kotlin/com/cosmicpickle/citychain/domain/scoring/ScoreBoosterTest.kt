package com.cosmicpickle.citychain.domain.scoring

import org.junit.Assert.*
import org.junit.Test

class ScoreBoosterTest {
    private val ms = 1_000_000L
    private val rules = BoosterRules(transitionMs = 0)
    private val full = (1..36).fold(ScoreBooster(rules)) { b, _ -> b.reward(0) }
    private fun from(points: Int) = full.penalize(0, rules.cap - points).active(true, 0)

    @Test fun survivalUsesFullFirstBandAndHintFloor() {
        val full = ScoreBooster(rules, true).active(true, 0)
        assertEquals(1, full.level(0))
        assertEquals(25, full.seconds(0))
        assertEquals(1f, full.fraction(full.visual(0)), 0f)
        assertEquals(10, full.seconds(15_000 * ms))
        assertEquals(9, full.seconds(16_000 * ms))
        assertEquals(1, full.seconds(24_999 * ms))
        assertEquals(0, full.seconds(25_000 * ms))
        assertEquals(0L, full.remainingNanos(25_000 * ms))
        assertSame(full, full.penalize(5000 * ms))
        val above = ScoreBooster.restore(rules, ScoreBooster.Remaining(50_001, 0), true)
        assertEquals(2, above.level(0))
        assertEquals(120, full.reward(0).value(0))
        assertEquals(3, full.reward(0).level(0))
        val floor = full.reward(5000 * ms).penalize(5000 * ms, 100)
        assertEquals(50, floor.value(5000 * ms))
        assertEquals(1, floor.level(5000 * ms))
        val frozen = full.active(false, 5000 * ms + 500_000L)
        val restored = ScoreBooster.restore(rules, frozen.remaining(100_000 * ms), true).active(true, 100_000 * ms)
        assertEquals(20_000 * ms - 500_000L, restored.remainingNanos(100_000 * ms))
    }

    @Test fun exactBoundariesUseHigherAwardAndLowerDrainRate() {
        val limits = listOf(0, 50, 120, 218, 355, 547, 816, 1192, 1719, 2457)
        val rates = listOf(2, 3, 4, 5, 8, 11, 15, 21, 30)
        assertEquals(2457, rules.cap)
        for (i in rates.indices) {
            val upper = limits[i + 1]
            val b = from(upper)
            assertEquals(minOf(9, i + 2), b.level(0))
            assertEquals(i + 1, rules.level(upper - 1))
            assertEquals(0f, rules.fraction(limits[i].toDouble()), 0f)
            assertEquals(upper - rates[i], b.value(1000 * ms))
            assertEquals(upper - rates[i] * .001, b.visual(ms), 1e-9)
        }
        assertEquals(1f, rules.fraction(full.visual(0)), 0f)
        assertEquals(0, full.penalize(0, Int.MAX_VALUE).value(0))
    }

    @Test fun fractionalLossMovesArcBeforeAwardChanges() {
        val b = from(50)
        assertEquals(2, b.level(499 * ms))
        assertEquals(49.002, b.visual(499 * ms), 1e-9)
        assertEquals(1, rules.visualLevel(b.visual(499 * ms)))
        assertEquals(1, b.level(500 * ms))
        assertEquals(52, from(70).value(6000 * ms))
        assertEquals(50, from(70).value(7000 * ms))
        assertEquals(49, from(70).value(7200 * ms))
    }

    @Test fun multipleBoundariesAndIrregularSubMillisecondSamplesAgree() {
        val b = from(130)
        val end = 36000 * ms
        assertEquals(30, b.value(end))
        assertEquals(29.666, b.visual(end), 1e-9)
        for (step in listOf(333_333L, 8_333_333L, 16_666_667L, 789_000_001L)) {
            var split = b
            var t = step
            while (t < end) {
                split = split.active(false, t).active(true, t)
                t += step
            }
            assertEquals(b.value(end), split.value(end))
            assertEquals(b.visual(end), split.visual(end), 0.0)
        }
        assertEquals(0, from(2457).value(Long.MAX_VALUE))
        assertFalse(b.needsFrame(end * 10))
    }

    @Test fun pausePreservesRemaindersAndZeroClearsThem() {
        val t = 499 * ms + ms / 2
        val paused = from(50).active(false, t)
        val later = t + 60000 * ms
        assertSame(paused, paused.active(false, later))
        assertEquals(49.002, paused.visual(later), 1e-9)
        val resumed = paused.active(true, later)
        assertSame(resumed, resumed.active(true, later))
        assertEquals(49, resumed.value(later + ms / 2))
        assertEquals(119.002, paused.reward(later).visual(later), 1e-9)
        assertEquals(70.0, paused.penalize(later).reward(later).visual(later), 0.0)
        assertEquals(70.0, from(1).reward(9999 * ms).visual(9999 * ms), 0.0)
        assertEquals(2457.0, from(2400).reward(ms).visual(ms), 0.0)
    }

    @Test fun interruptedTransitionIsContinuousAndStopsOnPause() {
        val b = ScoreBooster().reward(0)
        val t = 100 * ms
        val p = b.penalize(t)
        assertEquals(20, p.value(t))
        assertEquals(b.visual(t), p.visual(t), 1e-9)
        assertTrue(p.needsFrame(t))
        assertEquals(20.0, p.visual(3 * t), 0.0)
        assertFalse(p.needsFrame(3 * t))
    }

    @Test fun tablesAreValidatedAndCopied() {
        val steps = IntArray(9) { 10 }
        val rates = IntArray(9) { 1 }
        val custom = BoosterRules(bonus = 12, capacities = steps, decayRates = rates)
        steps.fill(1)
        rates.fill(50)
        val b = ScoreBooster(custom).reward(0).active(true, 0)
        assertEquals(90, custom.cap)
        assertEquals(2, b.level(0))
        assertEquals(11, b.value(1000 * ms))
        assertThrows(IllegalArgumentException::class.java) { BoosterRules(capacities = intArrayOf(1)) }
        assertThrows(IllegalArgumentException::class.java) { BoosterRules(decayRates = IntArray(9)) }
        assertThrows(IllegalArgumentException::class.java) { BoosterRules(capacities = IntArray(9) { Int.MAX_VALUE }) }
    }
}
