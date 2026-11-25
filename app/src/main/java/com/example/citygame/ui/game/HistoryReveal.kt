package com.example.citygame.ui.game

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

internal class HistoryReveal(val ticket: HistoryTicket, val oldIndices: List<Int>) {
    val visibility = MutableTransitionState(false)
    val frames = mutableStateMapOf<Int, Triple<Int, Int, Int>>()
}

@Composable
internal fun HistoryRevealLayer(scene: HistoryReveal, history: List<PlayedCity>, style: TextStyle,
    frame: () -> HistoryFrame, viewport: () -> LayoutCoordinates?, modifier: Modifier = Modifier) {
    fun position(index: Int) = Modifier.onGloballyPositioned { row ->
        viewport()?.takeIf { it.isAttached && row.isAttached }?.let { root ->
            scene.frames[index] = Triple(index, root.localPositionOf(row, Offset.Zero).y.roundToInt(), row.size.height)
        }
    }
    Column(modifier.fillMaxWidth().wrapContentHeight(Alignment.Bottom, unbounded = true)) {
        scene.oldIndices.forEach { index ->
            key(index) { HistoryCityPair(index, history[index], style, frame, position(index)) }
        }
        AnimatedVisibility(scene.visibility,
            enter = fadeIn(historyFadeInSpec) + expandVertically(historyPlacementSpec, Alignment.Bottom, clip = false),
            exit = ExitTransition.None) {
            HistoryCityPair(scene.ticket.index, history[scene.ticket.index], style, frame, position(scene.ticket.index))
        }
    }
}

@Composable
internal fun HistoryCityPair(index: Int, city: PlayedCity, style: TextStyle, frame: () -> HistoryFrame,
    modifier: Modifier = Modifier, tagged: Boolean = true) {
    fun Modifier.tag(value: String) = if (tagged) testTag(value) else this
    Box(modifier.fillMaxWidth().tag("move-$index").padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.graphicsLayer {
            val item = frame().items.firstOrNull { it.index == index }
            val scale = item?.scale ?: (1f / 1.1f)
            scaleX = scale; scaleY = scale
            alpha = item?.alpha ?: .9f
            transformOrigin = TransformOrigin(.5f, 1f)
        }, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(playedText(city, MaterialTheme.colorScheme.error), Modifier.fillMaxWidth().tag("move-name-$index"),
                style = style, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(4.dp))
            CountryCaption(city.countryName, Modifier.tag("move-caption-$index"))
        }
    }
}
