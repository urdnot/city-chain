package com.cosmicpickle.citychain.ui.game

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.text
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.ui.localization.gameStrings
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.AnnotatedString
import kotlin.math.roundToInt

internal class HistoryReveal(val ticket: HistoryTicket, val oldIndices: List<Int>) {
    val visibility = MutableTransitionState(false)
    val frames = mutableStateMapOf<Int, Triple<Int, Int, Int>>()
}

@Composable
internal fun HistoryRevealLayer(scene: HistoryReveal, history: List<HistoryEntry>, style: TextStyle,
    frame: () -> HistoryFrame, viewport: () -> LayoutCoordinates?, modifier: Modifier = Modifier) {
    fun position(index: Int) = Modifier.onGloballyPositioned { row ->
        viewport()?.takeIf { it.isAttached && row.isAttached }?.let { root ->
            scene.frames[index] = Triple(index, root.localPositionOf(row, Offset.Zero).y.roundToInt(), row.size.height)
        }
    }
    Column(modifier.fillMaxWidth().wrapContentHeight(Alignment.Bottom, unbounded = true)) {
        scene.oldIndices.forEach { index ->
            key(index) { HistoryRow(index, history[index], style, frame, position(index)) }
        }
        AnimatedVisibility(scene.visibility,
            enter = fadeIn(historyFadeInSpec) + expandVertically(historyPlacementSpec, Alignment.Bottom, clip = false),
            exit = ExitTransition.None) {
            HistoryRow(scene.ticket.index, history[scene.ticket.index], style, frame, position(scene.ticket.index))
        }
    }
}

@Composable
internal fun HistoryRow(index: Int, entry: HistoryEntry, style: TextStyle, frame: () -> HistoryFrame,
    modifier: Modifier = Modifier, tagged: Boolean = true) {
    when (entry) {
        is PlayedCity -> HistoryCityPair(index, entry, style, frame, modifier, tagged)
        is PlayedHistoryAction -> ActionHistoryRow(index, entry.event, modifier, tagged)
    }
}

@Composable
internal fun HistoryCityPair(index: Int, city: PlayedCity, style: TextStyle, frame: () -> HistoryFrame,
    modifier: Modifier = Modifier, tagged: Boolean = true) {
    fun Modifier.tag(value: String) = if (tagged) testTag(value) else this
    // During reveal only the visible copy owns the gesture and accessibility action.
    val request = LocalHistoryLinkRequest.current
    val url = city.geoNamesUrl
    val open: (() -> Unit)? = if (tagged && url != null && request != null) ({ request(url) }) else null
    val label = if (open != null) gameStrings().text(R.string.history_open_geonames) else null
    val playerLabel = if (city.independentAnswer) {
        gameStrings().text(R.string.history_player_move)
    } else null
    Box(modifier.fillMaxWidth().tag("move-$index"), contentAlignment = Alignment.Center) {
        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
            if (playerLabel != null) text = AnnotatedString(playerLabel)
            if (open != null) onLongClick(label) {
                open()
                true
            }
        }.graphicsLayer {
            val item = frame().items.firstOrNull { it.index == index }
            val scale = item?.scale ?: (1f / 1.1f)
            scaleX = scale; scaleY = scale
            alpha = item?.alpha ?: .9f
            transformOrigin = TransformOrigin(.5f, 1f)
        }, horizontalAlignment = Alignment.CenterHorizontally) {
            HistoryDetails(city, style, open) { part -> Modifier.tag("move-$part-$index") }
        }
    }
}
