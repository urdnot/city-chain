package com.cosmicpickle.citychain.ui.scores

import kotlin.math.floor
import kotlin.math.ceil
import kotlin.math.roundToInt

internal data class PlotRules(
    val minimum: Float, val maximum: Float, val preferredStep: Float,
    val barFraction: Float, val limit: Int, val peakFraction: Float,
)

/** Reserve margins before computing the bar step, so fitting text cannot change that step. */
internal class ChartAxes(width: Int, val height: Int, val gap: Float, peakFraction: Float, private val lineHeight: Int) {
    val stroke = 2f // Physical pixels, independent of density.
    private val maxLabelHeight = minOf(lineHeight.toFloat(), (height * (1f - peakFraction) - gap).coerceAtLeast(0f))
    private val margin = ceil(maxLabelHeight + gap + stroke / 2).toInt()
    private val tipSpace = ceil(maxLabelHeight * .75f + gap).toInt()
    val left = margin.toFloat()
    val top = tipSpace.toFloat()
    val bottom = top + height
    val totalHeight = tipSpace + height + margin
    val plotWidth = (width - margin - tipSpace).coerceAtLeast(0)
    val right = left + plotWidth

    fun textScale(step: Float, numberWidth: Int, gamesWidth: Int, citiesWidth: Int): Float {
        if (plotWidth == 0) return 0f
        val slot = if (step > 0f) step else plotWidth.toFloat()
        return minOf(maxLabelHeight / lineHeight, (slot - gap).coerceAtLeast(1f) / numberWidth,
            plotWidth.toFloat() / gamesWidth, height.toFloat() / citiesWidth)
    }

    fun arrowWidth(scale: Float) = lineHeight * scale
}

/** All dimensions are pixels. Round absolute edges only, so errors never accumulate. */
internal class ChainPlot(val values: List<Int>, val width: Int, private val rules: PlotRules) {
    val count = if (width <= 0 || values.isEmpty()) 0 else
        minOf(values.size, rules.limit, floor(width / rules.preferredStep).toInt().coerceAtLeast(1))
    val step = if (count == 0) 0f else width.toFloat() / count
    val bar = minOf(step, (step * rules.barFraction).coerceIn(rules.minimum, rules.maximum))
    val limit = if (count == 0) 0f else (values.size - count) * step

    fun center(i: Int) = (i + .5f) * step
    fun left(i: Int) = (center(i) - bar / 2).roundToInt()
    fun right(i: Int) = (center(i) + bar / 2).roundToInt()

    fun visible(scroll: Float): IntRange {
        if (count == 0) return IntRange.EMPTY
        var first = (scroll / step).toInt().coerceAtLeast(0)
        while (first < values.size && right(first) <= scroll) first++
        var end = first
        while (end < values.size && left(end) < scroll + width) end++
        return first until end
    }

    fun peak(range: IntRange) = range.maxOfOrNull { values[it] }

    fun height(index: Int, peak: Int, available: Float) =
        if (peak == 0) 0f else available * rules.peakFraction * (values[index].toFloat() / peak)

    // Store the first visible game plus progress until its right edge leaves the viewport.
    // The newest end stays pinned even when the number of slots changes.
    private fun start(i: Int) = if (i == 0) 0f else right(i - 1).toFloat()

    fun anchor(scroll: Float): Float {
        if (scroll >= limit) return Float.MAX_VALUE
        val i = visible(scroll).first
        return i + (scroll - start(i)) / (right(i) - start(i))
    }

    fun offset(anchor: Float): Float {
        if (count == 0) return 0f
        if (anchor >= values.size) return limit
        val i = anchor.toInt()
        return (start(i) + (anchor - i) * (right(i) - start(i))).coerceIn(0f, limit)
    }
}
