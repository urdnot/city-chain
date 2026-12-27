package com.cosmicpickle.citychain.ui.scores

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.data.statistics.ExperienceLevel
import com.cosmicpickle.citychain.ui.localization.gameStrings
import java.text.NumberFormat

private const val SEGMENT_COUNT = 10

@Composable
internal fun ExperienceLabels(
    level: ExperienceLevel?,
    formatter: NumberFormat,
    trackFull: Boolean = false,
    levelLabel: @Composable () -> Unit,
) {
    val strings = gameStrings()
    val xp = if (level == null) {
        "—"
    } else {
        val required = level.requiredForLevel
        if (required == null) strings.text(R.string.progress_maximum)
        else strings.text(R.string.progress_xp_fraction,
            formatter.format(if (trackFull) required else level.earnedInLevel), formatter.format(required))
    }

    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            Box { levelLabel() }
            Text(xp, Modifier.testTag("progress-xp"), textAlign = TextAlign.End,
                style = MaterialTheme.typography.bodyMedium)
        },
    ) { children, constraints ->
        val width = constraints.maxWidth
        val gap = 8.dp.roundToPx()
        val labels = children.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val (left, right) = labels
        val fitsOnOneLine = children.sumOf { it.maxIntrinsicWidth(constraints.maxHeight) } + gap <= width
        val rowHeight = maxOf(left.height, right.height)
        val height = if (fitsOnOneLine) rowHeight else left.height + right.height
        layout(width, height.coerceIn(constraints.minHeight, constraints.maxHeight)) {
            left.placeRelative(0, if (fitsOnOneLine) rowHeight - left.height else 0)
            right.placeRelative(width - right.width, if (fitsOnOneLine) rowHeight - right.height else left.height)
        }
    }
}

@Composable
internal fun ExperienceTrack(fraction: Float, available: Boolean) {
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = ink.copy(alpha = .24f)
    Canvas(Modifier.fillMaxWidth().height(16.dp).testTag("progress-track").semantics {
        if (available) progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
    }) {
        val gap = minOf(4.dp.toPx(), size.width / (SEGMENT_COUNT * 3))
        val segmentWidth = (size.width - gap * (SEGMENT_COUNT - 1)) / SEGMENT_COUNT
        val segmentSize = Size(segmentWidth, size.height)
        val corner = CornerRadius(minOf(3.dp.toPx(), segmentWidth / 2))
        repeat(SEGMENT_COUNT) { index ->
            val left = index * (segmentWidth + gap)
            val topLeft = Offset(left, 0f)
            val fill = (fraction * SEGMENT_COUNT - index).coerceIn(0f, 1f)
            if (fill < 1f) drawRoundRect(muted, topLeft, segmentSize, corner)
            if (fill > 0f) {
                clipRect(left = left, right = left + segmentWidth * fill) {
                    drawRoundRect(ink, topLeft, segmentSize, corner)
                }
            }
        }
    }
}
