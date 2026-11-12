package com.example.citygame.ui.game

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

internal data class HistoryItemFrame(val index: Int, val offset: Int, val height: Int, val progress: Float) {
    val scale get() = 1f / 1.1f + (1f - 1f / 1.1f) * progress
    val alpha get() = .9f + .1f * progress
}
internal data class HistoryFrame(val mainIndex: Int?, val viewport: Int, val items: List<HistoryItemFrame>)

internal fun historyFrame(items: List<Triple<Int, Int, Int>>, end: Int, distance: Float): HistoryFrame {
    val main = items.minWithOrNull(compareBy<Triple<Int, Int, Int>> { abs(end - it.second - it.third) }.thenByDescending { it.first })
    val nearest = main?.let { abs(end - it.second - it.third) } ?: 0
    return HistoryFrame(main?.first, end, items.map { (index, offset, height) ->
        val relativeDistance = abs(end - offset - height) - nearest
        HistoryItemFrame(index, offset, height, (1f - relativeDistance / distance.coerceAtLeast(1f)).coerceIn(0f, 1f))
    })
}

@Composable
internal fun PositionedCityHistory(sessionId: String, history: List<PlayedCity>, onFrame: ((HistoryFrame) -> Unit)?) = key(sessionId) {
    val list = rememberLazyListState()
    var lastSeenCount by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(history.size) {
        if (history.size > lastSeenCount) { list.scrollToItem(history.lastIndex); lastSeenCount = history.size }
    }
    val density = LocalDensity.current
    val style = MaterialTheme.typography.headlineSmall.copy(fontSize = 28.8.sp, lineHeight = 36.sp, textAlign = TextAlign.Center)
    val measurer = rememberTextMeasurer()
    val single = remember(style, density) { measurer.measure("Город", style).size.height }
    val double = remember(style, density) { measurer.measure("Город\nГород", style).size.height }
    val pad = with(density) { 8.dp.roundToPx() }
    val height = maxOf(single + double + pad * 2, (single + pad) * 3)
    val viewportHeight = with(density) { height.toDp() }
    val color = MaterialTheme.colorScheme.onSurface
    val highlight = MaterialTheme.colorScheme.error
    fun frame(): HistoryFrame {
        val info = list.layoutInfo
        return historyFrame(info.visibleItemsInfo.map { Triple(it.index, it.offset, it.size) }, info.viewportEndOffset, (single + pad).toFloat())
    }
    val observer = rememberUpdatedState(onFrame)
    LaunchedEffect(list, single, pad, onFrame != null) {
        if (observer.value != null) snapshotFlow { frame() }.collect { observer.value?.invoke(it) }
    }
    LazyColumn(Modifier.fillMaxWidth().height(viewportHeight).testTag("game-history"), state = list,
        verticalArrangement = Arrangement.Bottom) {
        itemsIndexed(history, key = { index, _ -> "$sessionId:$index" }) { index, city ->
            Box(Modifier.fillMaxWidth().testTag("move-$index").padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                Text(playedText(city, highlight), Modifier.fillMaxWidth().testTag("move-name-$index").graphicsLayer {
                    val item = frame().items.firstOrNull { it.index == index }
                    val scale = item?.scale ?: (1f / 1.1f)
                    scaleX = scale; scaleY = scale
                    alpha = item?.alpha ?: .9f
                    transformOrigin = TransformOrigin(.5f, 1f)
                }, style = style, color = color)
            }
        }
    }
}
