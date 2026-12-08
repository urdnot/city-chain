package com.cosmicpickle.citychain.ui.game

import androidx.compose.animation.core.*
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToLong

internal const val HistoryItemDurationScale = 1.6

// Preserve the original item spring, now driving the vertical reveal size.
internal val historyFadeInBaseline = spring<Float>(stiffness = Spring.StiffnessMediumLow)
internal val historyPlacementBaseline = spring<IntSize>(
    stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntSize.VisibilityThreshold)
internal val historyFadeInSpec = StretchedHistoryAnimationSpec(historyFadeInBaseline)
internal val historyPlacementSpec = StretchedHistoryAnimationSpec(historyPlacementBaseline)

/** Stretch only item motion; the list's scroll animations keep their own clock. */
internal class StretchedHistoryAnimationSpec<T>(private val original: FiniteAnimationSpec<T>) : FiniteAnimationSpec<T> {
    override fun <V : AnimationVector> vectorize(converter: TwoWayConverter<T, V>): VectorizedFiniteAnimationSpec<V> {
        val delegate = original.vectorize(converter)
        return object : VectorizedFiniteAnimationSpec<V> {
            override fun getDurationNanos(initialValue: V, targetValue: V, initialVelocity: V): Long =
                (delegate.getDurationNanos(initialValue, targetValue, initialVelocity) * HistoryItemDurationScale).roundToLong()

            override fun getValueFromNanos(playTimeNanos: Long, initialValue: V, targetValue: V, initialVelocity: V): V =
                delegate.getValueFromNanos(originalTime(playTimeNanos), initialValue, targetValue, initialVelocity)

            override fun getVelocityFromNanos(playTimeNanos: Long, initialValue: V, targetValue: V, initialVelocity: V): V =
                scaledVelocity(delegate.getVelocityFromNanos(originalTime(playTimeNanos), initialValue, targetValue, initialVelocity))

            override fun getEndVelocity(initialValue: V, targetValue: V, initialVelocity: V): V =
                scaledVelocity(delegate.getEndVelocity(initialValue, targetValue, initialVelocity))
        }
    }

    private fun originalTime(time: Long) = (time / HistoryItemDurationScale).roundToLong()

    @Suppress("UNCHECKED_CAST")
    private fun <V : AnimationVector> scaledVelocity(value: V): V = when (value) {
        // The history animates Float opacity and two-dimensional reveal size. Return
        // a separate vector: Compose specs may reuse their velocity buffers.
        is AnimationVector1D -> AnimationVector1D((value.value / HistoryItemDurationScale).toFloat())
        is AnimationVector2D -> AnimationVector2D(
            (value.v1 / HistoryItemDurationScale).toFloat(), (value.v2 / HistoryItemDurationScale).toFloat())
        else -> error("History item motion supports only scalar and two-dimensional vectors")
    } as V
}
