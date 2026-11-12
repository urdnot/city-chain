package com.example.citygame.ui.game

import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class GamePresentation { ApprovedStage16, CorrectionPreview }

internal data class CorrectionPlacement(val info: GameLayoutInfo, val heights: List<Int>, val offsets: List<Int>, val gap: Float)

/** Pure measured policy; coordinates are relative to the viewport below the divider. */
internal fun correctionPlacement(ime: Boolean, viewport: Int, heights: List<Int>, full: Int, minimum: Int,
    closed: CorrectionPlacement? = null): CorrectionPlacement {
    require(heights.size == 4 && heights.all { it >= 0 })
    val compactWith = heights.sum() + minimum * 5
    val compactWithout = heights[0] + heights[2] + heights[3] + minimum * 4
    val natural = heights.sum() + full * 5
    if (ime && closed != null && closed.heights == heights && closed.info.scoreVisible) {
        val bottom = closed.offsets.last() + heights.last()
        if (bottom <= viewport && closed.offsets.first() >= minimum &&
            abs(closed.offsets.first() - (viewport - bottom)) <= 1 &&
            (0..2).all { closed.offsets[it + 1] - closed.offsets[it] - heights[it] >= minimum }) {
            return closed.copy(info = GameLayoutInfo(GameLayoutMode.Stable, viewport, viewport, compactWith, compactWithout))
        }
    }
    val withGap = (viewport - heights.sum()) / 5f
    val withoutGap = (viewport - heights[0] - heights[2] - heights[3]) / 4f
    val mode = when {
        !ime -> if (natural <= viewport) GameLayoutMode.Full else GameLayoutMode.FullScroll
        withGap >= full -> GameLayoutMode.FullBalanced
        withGap >= minimum -> GameLayoutMode.CompactBalanced
        withoutGap >= minimum -> GameLayoutMode.WithoutScoreBalanced
        else -> GameLayoutMode.FullScroll
    }
    val balanced = ime && mode != GameLayoutMode.FullScroll
    val score = mode != GameLayoutMode.WithoutScoreBalanced
    val gap = if (!balanced) full.toFloat() else if (score) withGap else withoutGap
    var count = 0
    var sum = 0
    val offsets = heights.mapIndexed { index, height ->
        if (index == 1 && !score) -1 else {
            count++
            val y = sum + (count * gap).roundToInt()
            sum += height
            y
        }
    }
    val content = if (balanced) viewport else natural
    return CorrectionPlacement(GameLayoutInfo(mode, viewport, content, compactWith, compactWithout), heights, offsets, gap)
}
