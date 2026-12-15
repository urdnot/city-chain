package com.cosmicpickle.citychain.ui.game

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.domain.model.ActionStock
import com.cosmicpickle.citychain.domain.model.GameAction
import com.cosmicpickle.citychain.domain.model.PlayedAction
import com.cosmicpickle.citychain.ui.localization.gameStrings

private val ActionHeight = 48.dp

internal data class ActionPanelGeometry(val width: Int, val height: Int, val grid: Boolean)

internal fun actionPanelGeometry(width: Int, preferGrid: Boolean, density: Density): ActionPanelGeometry = with(density) {
    val cell = (48.dp * fontScale.coerceAtLeast(1f)).roundToPx()
    val maxSide = ((width - 2 * FeedbackGap.roundToPx() - 48.dp.roundToPx()) / 2).coerceAtLeast(0)
    val gridWidth = 2 * cell
    val grid = preferGrid && maxSide >= gridWidth
    ActionPanelGeometry(
        if (grid) gridWidth else cell.coerceAtMost(maxSide).coerceAtLeast(ActionHeight.roundToPx()),
        if (grid) 2 * ActionHeight.roundToPx() else ActionHeight.roundToPx(),
        grid,
    )
}

internal val GameAction.icon: Int
    get() = when (this) {
        GameAction.Skip -> R.drawable.ic_action_skip
        GameAction.TextHint -> R.drawable.ic_action_text_hint
        GameAction.ChangeLetter -> R.drawable.ic_action_change_letter
        GameAction.Joker -> R.drawable.ic_action_joker
    }

private val GameAction.label: Int
    get() = when (this) {
        GameAction.Skip -> R.string.action_skip
        GameAction.TextHint -> R.string.action_text_hint
        GameAction.ChangeLetter -> R.string.action_change_letter
        GameAction.Joker -> R.string.action_joker
    }

@Composable
internal fun ActionPanel(sessionId: String, stock: ActionStock, available: Set<GameAction>,
    geometry: ActionPanelGeometry, onAction: (GameAction) -> Unit) {
    val density = LocalDensity.current
    val strings = gameStrings()
    val width = with(density) { geometry.width.toDp() }
    val height = with(density) { geometry.height.toDp() }
    val scale = GameAction.entries.associateWith { action ->
        val pulse = remember(sessionId, action) { Animatable(1f) }
        var previous by remember(sessionId, action) { mutableIntStateOf(stock[action]) }
        LaunchedEffect(sessionId, stock[action]) {
            val increased = stock[action] > previous
            previous = stock[action]
            pulse.snapTo(1f)
            if (increased) {
                pulse.animateTo(1.30f, tween(90))
                pulse.animateTo(1f, tween(240))
            }
        }
        pulse
    }
    val cell: @Composable (GameAction, Modifier, Int) -> Unit = { action, modifier, rowOffset ->
        val enabled = action in available && stock[action] > 0
        Box(modifier.height(ActionHeight).testTag("game-action-${action.name}")
            .semantics {
                contentDescription = strings.text(action.label)
                stateDescription = strings.text(R.string.action_stock, stock[action])
            }.clickable(enabled = enabled, role = Role.Button) { onAction(action) },
            contentAlignment = Alignment.Center) {
            Row(Modifier.offset(y = rowOffset.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(action.icon), null, Modifier.size(28.dp)
                    .graphicsLayer {
                        scaleX = scale.getValue(action).value
                        scaleY = scaleX
                    }.alpha(if (enabled) 1f else .38f))
                Text("x${stock[action]}", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelSmall,
                    maxLines = 1, softWrap = false, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    val panel = Modifier.width(width).height(height)
    if (geometry.grid) {
        Column(panel.testTag("game-actions-grid")) {
            for ((index, row) in GameAction.entries.chunked(2).withIndex()) {
                Row {
                    for (action in row) cell(action, Modifier.weight(1f), if (index == 0) 4 else -4)
                }
            }
        }
    } else {
        Column(panel.testTag("game-actions-carousel").verticalScroll(rememberScrollState())) {
            for (action in GameAction.entries) cell(action, Modifier.fillMaxWidth(), 0)
        }
    }
}

internal val centeredActionStar = SpanStyle(baselineShift = BaselineShift(-.20f))

@Composable
internal fun ActionHistoryRow(index: Int, event: PlayedAction, modifier: Modifier = Modifier, tagged: Boolean = true) {
    val strings = gameStrings()
    val old = event.letter.uppercaseChar().toString()
    val next = event.replacement?.uppercaseChar()?.toString() ?: "*"
    val label = if (event.action == GameAction.Joker) strings.text(R.string.action_joker_history, old)
        else strings.text(R.string.action_letter_history, old, next)
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 4.dp)
        .then(if (tagged) Modifier.testTag("move-action-$index") else Modifier)
        .clearAndSetSemantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.width(24.dp), color = tint.copy(alpha = .55f))
        Icon(painterResource(event.action.icon), null, Modifier.size(20.dp), tint = tint)
        CenteredHistoryGlyph(old, tint)
        Icon(painterResource(R.drawable.ic_action_history_arrow), null, Modifier.size(28.dp), tint = tint)
        CenteredHistoryGlyph(next, tint)
        HorizontalDivider(Modifier.width(24.dp), color = tint.copy(alpha = .55f))
    }
}

@Composable
private fun CenteredHistoryGlyph(glyph: String, tint: Color) {
    val style = MaterialTheme.typography.titleMedium
    val font = LocalFontFamilyResolver.current.resolve(
        style.fontFamily, style.fontWeight ?: FontWeight.Normal, style.fontStyle ?: FontStyle.Normal,
        style.fontSynthesis ?: FontSynthesis.All,
    ).value as Typeface
    val density = LocalDensity.current
    val textSize = with(density) { style.fontSize.toPx() }
    val paint = remember(font, textSize, tint) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = font
            this.textSize = textSize
            color = tint.toArgb()
        }
    }
    // Align the visible ink of the letter and asterisk with the arrow shaft.
    val ink = remember(glyph, paint) { Rect().also { paint.getTextBounds(glyph, 0, glyph.length, it) } }
    val width = with(density) { maxOf(ink.width().toFloat(), paint.measureText(glyph)).toDp() }
    val height = with(density) { ink.height().toDp() }
    Canvas(Modifier.size(width, height)) {
        drawContext.canvas.nativeCanvas.drawText(glyph, center.x - ink.exactCenterX(), center.y - ink.exactCenterY(), paint)
    }
}
