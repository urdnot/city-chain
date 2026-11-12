package com.example.citygame.ui.game

/** All heights are measured pixels, after insets; the editor is never recomposed to measure fit. */
internal enum class GameLayoutMode { Full, Compact, CompactWithoutScore, ScrollWithoutScore, ScrollWithScore,
    Stable, FullBalanced, CompactBalanced, WithoutScoreBalanced, FullScroll }

internal data class GameLayoutInfo(
    val mode: GameLayoutMode,
    val viewport: Int,
    val contentHeight: Int,
    val compactWithScore: Int,
    val compactWithoutScore: Int,
) {
    val scoreVisible get() = mode != GameLayoutMode.CompactWithoutScore && mode != GameLayoutMode.ScrollWithoutScore && mode != GameLayoutMode.WithoutScoreBalanced
    val scrollable get() = contentHeight > viewport
}

internal fun gameLayoutInfo(ime: Boolean, viewport: Int, heights: List<Int>, fullGap: Int, compactGap: Int): GameLayoutInfo {
    require(heights.size == 4)
    val withScore = heights.sum() + compactGap * 5
    val withoutScore = heights[0] + heights[2] + heights[3] + compactGap * 4
    val full = heights.sum() + fullGap * 5
    val mode = when {
        !ime && full <= viewport -> GameLayoutMode.Full
        !ime && withScore <= viewport -> GameLayoutMode.Compact
        !ime -> GameLayoutMode.ScrollWithScore
        withScore <= viewport -> GameLayoutMode.Compact
        withoutScore <= viewport -> GameLayoutMode.CompactWithoutScore
        else -> GameLayoutMode.ScrollWithoutScore
    }
    val height = when (mode) {
        GameLayoutMode.Full -> full
        GameLayoutMode.Compact, GameLayoutMode.ScrollWithScore -> withScore
        else -> withoutScore
    }
    return GameLayoutInfo(mode, viewport, height, withScore, withoutScore)
}
