package com.cosmicpickle.citychain.ui.game

import androidx.compose.animation.core.*
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToLong
import org.junit.Assert.*
import org.junit.Test

class HistoryItemMotionTest {
    @Test fun baselineMatchesFoundationDefaults() {
        assertEquals(Spring.DampingRatioNoBouncy, historyFadeInBaseline.dampingRatio)
        assertEquals(Spring.StiffnessMediumLow, historyFadeInBaseline.stiffness)
        assertNull(historyFadeInBaseline.visibilityThreshold)
        assertEquals(Spring.DampingRatioNoBouncy, historyPlacementBaseline.dampingRatio)
        assertEquals(Spring.StiffnessMediumLow, historyPlacementBaseline.stiffness)
        assertEquals(IntSize.VisibilityThreshold, historyPlacementBaseline.visibilityThreshold)
    }

    @Test fun opacityTimeAndVelocityAreStretchedForRestAndInterruptedMotion() {
        val base = historyFadeInBaseline.vectorize(Float.VectorConverter)
        val slow = historyFadeInSpec.vectorize(Float.VectorConverter)
        for (speed in listOf(0f, .8f)) {
            val start = AnimationVector1D(0f)
            val end = AnimationVector1D(1f)
            val velocity = AnimationVector1D(speed)
            val duration = base.getDurationNanos(start, end, velocity)
            assertEquals((duration * 1.6).roundToLong(), slow.getDurationNanos(start, end, velocity))
            for (time in listOf(0L, 50_000_000L, duration / 2, duration)) {
                val scaledTime = (time * 1.6).roundToLong()
                assertEquals(base.getValueFromNanos(time, start, end, velocity).value,
                    slow.getValueFromNanos(scaledTime, start, end, velocity).value, .00001f)
                val raw = base.getVelocityFromNanos(time, start, end, velocity).value
                assertEquals((raw / 1.6).toFloat(), slow.getVelocityFromNanos(scaledTime, start, end, velocity).value, .00001f)
            }
            assertEquals(base.getEndVelocity(start, end, velocity).value / 1.6,
                slow.getEndVelocity(start, end, velocity).value.toDouble(), .00001)
        }
    }

    @Test fun placementTimeAndBothVelocityComponentsAreStretched() {
        val base = historyPlacementBaseline.vectorize(IntSize.VectorConverter)
        val slow = historyPlacementSpec.vectorize(IntSize.VectorConverter)
        val start = AnimationVector2D(16f, 180f)
        val end = AnimationVector2D(0f, 0f)
        for (velocity in listOf(AnimationVector2D(0f, 0f), AnimationVector2D(-12f, 80f))) {
            val duration = base.getDurationNanos(start, end, velocity)
            assertEquals((duration * 1.6).roundToLong(), slow.getDurationNanos(start, end, velocity))
            for (time in listOf(0L, 50_000_000L, duration / 2, duration)) {
                val scaledTime = (time * 1.6).roundToLong()
                val expected = base.getValueFromNanos(time, start, end, velocity)
                val actual = slow.getValueFromNanos(scaledTime, start, end, velocity)
                assertEquals(expected.v1, actual.v1, .0001f)
                assertEquals(expected.v2, actual.v2, .0001f)
                val raw = base.getVelocityFromNanos(time, start, end, velocity)
                val x = raw.v1; val y = raw.v2
                val result = slow.getVelocityFromNanos(scaledTime, start, end, velocity)
                assertEquals((x / 1.6).toFloat(), result.v1, .0001f)
                assertEquals((y / 1.6).toFloat(), result.v2, .0001f)
            }
        }
    }

    @Test fun velocityScalingDoesNotMutateDelegatesReusedBuffer() {
        // Use a real shared vector to catch in-place scaling hidden by a fresh result.
        val buffer = AnimationVector2D(18f, 36f)
        val source = object : FiniteAnimationSpec<IntSize> {
            @Suppress("UNCHECKED_CAST")
            override fun <V : AnimationVector> vectorize(converter: TwoWayConverter<IntSize, V>) =
                object : VectorizedFiniteAnimationSpec<V> {
                    override fun getDurationNanos(initialValue: V, targetValue: V, initialVelocity: V) = 100L
                    override fun getValueFromNanos(playTimeNanos: Long, initialValue: V, targetValue: V, initialVelocity: V) = targetValue
                    override fun getVelocityFromNanos(playTimeNanos: Long, initialValue: V, targetValue: V, initialVelocity: V) = buffer as V
                    override fun getEndVelocity(initialValue: V, targetValue: V, initialVelocity: V) = buffer as V
                }
        }
        val spec = StretchedHistoryAnimationSpec(source).vectorize(IntSize.VectorConverter)
        val zero = AnimationVector2D(0f, 0f)
        repeat(2) {
            val velocity = spec.getVelocityFromNanos(50L, zero, zero, zero)
            assertNotSame(buffer, velocity)
            assertEquals(AnimationVector2D(11.25f, 22.5f), velocity)
            assertEquals(AnimationVector2D(11.25f, 22.5f), spec.getEndVelocity(zero, zero, zero))
            assertEquals(AnimationVector2D(18f, 36f), buffer)
        }
    }
}
