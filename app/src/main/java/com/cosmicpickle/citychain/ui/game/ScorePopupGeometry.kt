package com.cosmicpickle.citychain.ui.game

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp

internal data class ScoreSpriteRules(
    val percent: Int, val minimum: Dp, val maximum: Dp,
    val fontPercent: Int, val minSp: Int, val maxSp: Int,
) {
    fun size(shortSide: Dp) = (shortSide * (percent / 100f)).coerceIn(minimum, maximum)
    fun font(size: Dp) = (size.value * fontPercent / 100f)
        .coerceIn(minSp.toFloat(), maxSp.toFloat()).sp
}

internal fun spriteScale(width: Int, available: Int, progress: Float): Float {
    val peak = 1.05f
    val fit = (available / (width.coerceAtLeast(1) * peak)).coerceAtMost(1f)
    return fit * (.9f + (peak - .9f) * (progress * 6f).coerceAtMost(1f))
}

// Scale around the bottom centre, so neither coordinate depends on the pulse.
internal fun spritePosition(width: Int, inputTop: Float, size: IntSize, travel: Float, progress: Float) =
    Offset((width - size.width) / 2f, inputTop - size.height - travel * progress)
