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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.ui.theme.LocalCitiesSemanticColors
import com.cosmicpickle.citychain.domain.model.ActionStock
import com.cosmicpickle.citychain.domain.model.GameAction
import com.cosmicpickle.citychain.domain.model.PlayedAction
import com.cosmicpickle.citychain.ui.localization.gameStrings

private val ActionHeight = 48.dp

internal data class ActionPanelGeometry(val width: Int, val height: Int, val grid: Boolean)

internal fun actionPanelGeometry(width: Int, preferGrid: Boolean, density: Density,
    fixedGrid: Boolean = false): ActionPanelGeometry = with(density) {
    val cell = (48.dp * fontScale.coerceAtLeast(1f)).roundToPx()
    val maxSide = ((width - 2 * FeedbackGap.roundToPx() - 48.dp.roundToPx()) / 2).coerceAtLeast(0)
    val gridWidth = 2 * cell
    val grid = fixedGrid || preferGrid && maxSide >= gridWidth
    val fittedGridWidth = gridWidth.coerceAtMost(maxSide).coerceAtLeast(2 * ActionHeight.roundToPx())
    ActionPanelGeometry(
        if (grid) fittedGridWidth else cell.coerceAtMost(maxSide).coerceAtLeast(ActionHeight.roundToPx()),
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
    geometry: ActionPanelGeometry, dimming: Map<GameAction, Float>, onAction: (GameAction) -> Unit,
    fixedGrid: Boolean = false) {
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
            val label = "x${stock[action]}"
            val labelStyle = MaterialTheme.typography.labelSmall
            val icon: @Composable (Dp) -> Unit = { size ->
                Icon(painterResource(action.icon), null, Modifier.size(size)
                    .graphicsLayer {
                        scaleX = scale.getValue(action).value
                        scaleY = scaleX
                    }.testTag("game-action-icon-${action.name}").alpha(1f - .62f * dimming.getValue(action)))
            }
            val counter: @Composable () -> Unit = {
                Text(label, Modifier.clearAndSetSemantics {}, style = labelStyle,
                    maxLines = 1, softWrap = false, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val stacked = fixedGrid && with(density) {
                28.dp.roundToPx() + rememberTextMeasurer().measure(label, labelStyle).size.width > geometry.width / 2
            }
            if (stacked) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) { icon(20.dp); counter() }
            } else {
                Row(Modifier.offset(y = rowOffset.dp), verticalAlignment = Alignment.CenterVertically) {
                    icon(28.dp)
                    counter()
                }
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
internal fun ActionHistoryRow(index: Int, event: PlayedAction, modifier: Modifier = Modifier, tagged: Boolean = true,
    compact: Boolean = false) {
    val strings = gameStrings()
    val old = event.letter.uppercaseChar().toString()
    val next = event.replacement?.uppercaseChar()?.toString() ?: "*"
    val lost = event.origin == com.cosmicpickle.citychain.domain.model.HistoryActionOrigin.LifeLost
    val label = if (lost) strings.text(R.string.survival_lost_history, old)
        else if (event.action == GameAction.Joker) strings.text(R.string.action_joker_history, old)
        else strings.text(R.string.action_letter_history, old, next)
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    val accent = if (compact) LocalCitiesSemanticColors.current.historyLetter else tint
    val lineWidth = if (compact) 14.dp else 24.dp
    val tag = if (compact) "landscape-summary-action" else "move-action-$index"
    Row(modifier.fillMaxWidth().then(if (compact) Modifier else Modifier.padding(vertical = 8.dp, horizontal = 4.dp))
        .then(if (tagged) Modifier.testTag(tag) else Modifier)
        .clearAndSetSemantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.width(lineWidth), color = tint.copy(alpha = .55f))
        val iconSize = Modifier.size(if (compact) 16.dp else 20.dp)
        if (lost) {
            SurvivalHeart(iconSize, broken = true)
        } else {
            Icon(painterResource(event.action.icon), null, iconSize, tint = tint)
        }
        CenteredHistoryGlyph(old, tint, compact)
        Icon(painterResource(R.drawable.ic_action_history_arrow), null, Modifier.size(if (compact) 18.dp else 28.dp), tint = tint)
        CenteredHistoryGlyph(next, accent, compact)
        HorizontalDivider(Modifier.width(lineWidth), color = tint.copy(alpha = .55f))
    }
}

@Composable
private fun CenteredHistoryGlyph(glyph: String, tint: Color, compact: Boolean) {
    val style = MaterialTheme.typography.titleMedium
    val font = LocalFontFamilyResolver.current.resolve(
        style.fontFamily, style.fontWeight ?: FontWeight.Normal, style.fontStyle ?: FontStyle.Normal,
        style.fontSynthesis ?: FontSynthesis.All,
    ).value as Typeface
    val density = LocalDensity.current
    val textSize = with(density) {
        if (compact) style.fontSize.toPx().coerceAtMost(19.dp.toPx()) else style.fontSize.toPx()
    }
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
