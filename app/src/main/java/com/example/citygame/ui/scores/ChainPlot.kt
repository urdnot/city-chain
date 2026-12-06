package com.example.citygame.ui.scores

import kotlin.math.roundToInt

internal class ChainPlot(val values: List<Int>, private val bar: Float, gap: Float, val fraction: Float) {
    private val step = bar + gap
    fun left(i: Int) = (i * step).roundToInt()
    fun right(i: Int) = (i * step + bar).roundToInt()
    val width = if (values.isEmpty()) 0 else right(values.lastIndex)

    fun visible(offset: Int, viewport: Int): IntRange {
        if (viewport <= 0) return IntRange.EMPTY
        val first = (offset / step).toInt().coerceAtLeast(0)
        var start = first
        while (start < values.size && right(start) <= offset) start++
        var end = start
        while (end < values.size && left(end) < offset + viewport) end++
        return start until end
    }

    data class Peak(val value: Int, val guideWidth: Int)

    fun peak(range: IntRange, offset: Int): Peak? {
        // maxByOrNull retains the first equal maximum, nearest the Y axis.
        val index = range.maxByOrNull { values[it] } ?: return null
        val value = values[index]
        return Peak(value, if (value == 0) 0 else (left(index) - offset).coerceAtLeast(0))
    }

    fun height(index: Int, peak: Int, available: Float) =
        if (peak == 0) 0f else available * fraction * (values[index].toFloat() / peak)
}
