package com.cosmicpickle.citychain.ui.game

import kotlin.math.roundToInt

internal enum class ImeScenario { Baseline, A, C }
internal data class ImePlacement(val scenario: ImeScenario, val targetHeight: Int, val contentHeight: Int,
    val offsets: List<Int>, val gap: Float, val sectionHeights: List<Int>)

/** Coordinates inside the safe body, not the screen or the IME itself. */
internal fun imePlacement(closedHeight: Int, available: Int, ime: Boolean, heights: List<Int>, minimum: Int,
    baseHeight: Int?): ImePlacement {
    require(heights.size == 4 && heights.all { it >= 0 } && minimum >= 0)
    val all = heights.sum() + minimum * 5
    val base = baseHeight?.takeIf { it in all..closedHeight } ?: (closedHeight * 2 / 3)
    val scenario = when { !ime -> ImeScenario.Baseline; available >= all -> ImeScenario.A
        else -> ImeScenario.C }
    val target = when (scenario) { ImeScenario.A -> available
        ImeScenario.C -> all; ImeScenario.Baseline -> maxOf(base, all) }
    return placeSections(scenario, target, heights, minimum)
}

internal fun placeSections(scenario: ImeScenario, target: Int, heights: List<Int>, minimum: Int, saved: Int = 0): ImePlacement {
    val extra = minOf(saved, (target - heights.sum() - 5 * minimum).coerceAtLeast(0))
    val gap = maxOf(minimum.toFloat(), (target - heights.sum() - extra) / 5f)
    var y = gap
    // Keep measurement indices stable while placing the header above history.
    val offsets = MutableList(4) { 0 }
    for (index in listOf(1, 0, 2, 3)) {
        offsets[index] = y.roundToInt()
        y += heights[index] + gap + if (index == 0) extra else 0
    }
    return ImePlacement(scenario, target, target, offsets, gap, heights)
}
