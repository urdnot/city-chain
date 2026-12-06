package com.example.citygame.ui.scores

import androidx.compose.ui.graphics.lerp
import com.example.citygame.ui.theme.CountryPalette
import kotlin.math.ln1p

internal object CountryScale {
    const val saturation = 100L
    val marks = listOf(0L, 1L, 5L, 10L, 50L, saturation)
    private val denominator = ln1p(saturation.toDouble())

    fun intensity(count: Long): Float =
        (ln1p(count.coerceIn(0L, saturation).toDouble()) / denominator).toFloat()

    fun color(count: Long, palette: CountryPalette) = if (count <= 0) palette.neutral
        else lerp(palette.low, palette.high, intensity(count))

    fun label(count: Long) = if (count == saturation) "100+" else count.toString()
}
