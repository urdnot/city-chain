package com.cosmicpickle.citychain.ui.game

import androidx.compose.foundation.layout.*
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.domain.scoring.ScoreBooster
import com.cosmicpickle.citychain.domain.model.ActionStock
import com.cosmicpickle.citychain.domain.model.GameAction
import com.cosmicpickle.citychain.ui.localization.gameStrings

private val triples = ('0'..'9').map { it.toString().repeat(3) }

private fun TextMeasurer.fitDigits(samples: List<String>, base: TextStyle, size: Int): TextStyle {
    fun scaled(ratio: Float) = base.copy(fontSize = base.fontSize * ratio, lineHeight = base.lineHeight * ratio)
    val limits = Constraints(maxWidth = size, maxHeight = size)
    fun fits(style: TextStyle) = samples.all {
        !measure(it, style, maxLines = 1, constraints = limits).hasVisualOverflow
    }
    if (fits(base)) return base
    var low = 0f
    var high = 1f
    repeat(12) {
        val mid = (low + high) / 2
        if (fits(scaled(mid))) low = mid else high = mid
    }
    return scaled(low.coerceAtLeast(1f / 4096))
}

@Composable
internal fun ChainFeedbackRow(
    count: Int, style: TextStyle, booster: ScoreBooster?, clock: () -> Long,
    modifier: Modifier = Modifier,
    actionStock: ActionStock? = null,
    availableActions: Set<GameAction> = emptySet(),
    preferActionGrid: Boolean = true,
    sessionId: String = "",
    onAction: (GameAction) -> Unit = {},
    actionDimming: Map<GameAction, Float> = emptyMap(),
    fixedActionGrid: Boolean = false,
    urgentSeconds: Int = 10,
    feedback: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val preferred = with(density) { style.lineHeight.roundToPx() }
        val size = with(density) { feedbackRingSize(constraints.maxWidth, preferred) }
        val panel = if (actionStock == null) null else actionPanelGeometry(constraints.maxWidth, preferActionGrid, density, fixedActionGrid)
        val slot = Modifier.size(with(density) { size.toDp() })
        val ratio = size.toFloat() / preferred
        val ringStyle = style.copy(fontSize = style.fontSize * ratio, lineHeight = style.lineHeight * ratio)
        val measurer = rememberTextMeasurer()
        val textStyle = LocalTextStyle.current.merge(style)
        val normal = remember(measurer, textStyle, size) { measurer.fitDigits(triples, textStyle, size) }
        val digits = count.toString()
        val numberStyle = if (digits.length <= 3) normal else remember(measurer, normal, size, digits) {
            measurer.fitDigits(listOf(digits), normal, size)
        }
        val label = gameStrings().text(R.string.game_chain_length, count)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(FeedbackGap),
            verticalAlignment = Alignment.CenterVertically) {
            if (actionStock != null && panel != null) {
                ActionPanel(sessionId, actionStock, availableActions, panel, actionDimming, onAction, fixedActionGrid)
            } else Box(slot.testTag("chain-length").clearAndSetSemantics { contentDescription = label },
                contentAlignment = Alignment.Center) {
                Text(digits, Modifier.fillMaxWidth().testTag("chain-digits"), style = numberStyle,
                    color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center, maxLines = 1)
            }
            Box(Modifier.weight(1f)) { feedback() }
            val right = panel?.let { Modifier.width(with(density) { it.width.toDp() }) } ?: slot
            Box(right, contentAlignment = Alignment.Center) {
                if (booster == null) Spacer(slot) else BoosterRing(booster, clock, ringStyle, slot, urgentSeconds)
            }
        }
    }
}
