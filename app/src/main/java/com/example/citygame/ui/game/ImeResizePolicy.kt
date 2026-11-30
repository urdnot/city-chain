package com.example.citygame.ui.game

import kotlin.math.roundToInt

internal enum class ImeScenario { Baseline, A, B, C }
internal data class ImePlacement(val scenario: ImeScenario, val targetHeight: Int, val contentHeight: Int,
    val offsets: List<Int>, val gap: Float, val sectionHeights: List<Int>) {
    val scoreVisible get() = scenario != ImeScenario.B
}

/** Coordinates inside the safe body, not the screen or the IME itself. */
internal fun imePlacement(closedHeight: Int, available: Int, ime: Boolean, heights: List<Int>, minimum: Int,
    baseHeight: Int?): ImePlacement {
    require(heights.size == 4 && heights.all { it >= 0 } && minimum >= 0)
    val all = heights.sum() + minimum * 5
    val without = heights[0] + heights[2] + heights[3] + minimum * 4
    val base = baseHeight?.takeIf { it in all..closedHeight } ?: (closedHeight * 2 / 3)
    val scenario = when { !ime -> ImeScenario.Baseline; available >= all -> ImeScenario.A
        available >= without -> ImeScenario.B; else -> ImeScenario.C }
    val target = when (scenario) { ImeScenario.A, ImeScenario.B -> available
        ImeScenario.C -> all; ImeScenario.Baseline -> maxOf(base, all) }
    return placeSections(scenario, target, heights, minimum)
}

internal fun placeSections(scenario: ImeScenario, target: Int, heights: List<Int>, minimum: Int): ImePlacement {
    val visible = heights.indices.filter { it != 1 || scenario != ImeScenario.B }
    val gap = maxOf(minimum.toFloat(), (target - visible.sumOf { heights[it] }).toFloat() / (visible.size + 1))
    var y = gap
    val offsets = heights.mapIndexed { index, height ->
        if (index !in visible) -1 else y.roundToInt().also { y += height + gap }
    }
    return ImePlacement(scenario, target, target, offsets, gap, heights)
}
