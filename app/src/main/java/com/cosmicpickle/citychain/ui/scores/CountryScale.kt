package com.cosmicpickle.citychain.ui.scores

import androidx.compose.ui.graphics.lerp
import com.cosmicpickle.citychain.ui.theme.CountryPalette
import kotlin.math.sqrt

internal class CountryScale(counts: Map<String, Long>) {
    val maximum = counts.values.maxOrNull()?.coerceAtLeast(0L) ?: 0L

    fun intensity(count: Long): Float = if (maximum == 0L) 0f else
        sqrt(count.coerceIn(0L, maximum).toDouble() / maximum.toDouble()).toFloat()

    fun colorAt(t: Float, palette: CountryPalette) = lerp(palette.low, palette.high, t.coerceIn(0f, 1f))

    fun color(count: Long, palette: CountryPalette) = if (count <= 0 || maximum == 0L) palette.neutral
        else colorAt(intensity(count), palette)

    data class Mark(val position: Float, val count: Long)

    val marks = buildList {
        if (maximum > 1) {
            add(Mark(0f, 1L))
            for (i in 1..3) {
                // Round maximum * (i / 4)^2 without overflowing Long or losing low bits.
                val square = i * i
                val count = maximum / 16 * square + (maximum % 16 * square + 8) / 16
                if (count > last().count && count < maximum) add(Mark(i / 4f, count))
            }
        }
        if (maximum > 0) add(Mark(1f, maximum))
    }
}
