package com.cosmicpickle.citychain.ui.game

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive

internal data class HistoryItemFrame(val index: Int, val offset: Int, val height: Int, val progress: Float) {
    val scale get() = 1f / 1.1f + (1f - 1f / 1.1f) * progress
    val alpha get() = .9f + .1f * progress
}
internal data class HistoryFrame(val mainIndex: Int?, val viewport: Int, val items: List<HistoryItemFrame>,
    val phase: HistoryPhase = HistoryPhase.Idle, val presentedCount: Int = 0)

internal fun historyFrame(items: List<Triple<Int, Int, Int>>, end: Int, distance: Float): HistoryFrame {
    val main = items.minWithOrNull(compareBy<Triple<Int, Int, Int>> { abs(end - it.second - it.third) }.thenByDescending { it.first })
    val nearest = main?.let { abs(end - it.second - it.third) } ?: 0
    return HistoryFrame(main?.first, end, items.map { (index, offset, height) ->
        val relativeDistance = abs(end - offset - height) - nearest
        HistoryItemFrame(index, offset, height, (1f - relativeDistance / distance.coerceAtLeast(1f)).coerceIn(0f, 1f))
    })
}

@Composable
internal fun historyCityStyle() =
    MaterialTheme.typography.headlineSmall.copy(fontSize = 28.8.sp, lineHeight = 36.sp, textAlign = TextAlign.Center)

internal fun historyPairHeight(measurer: TextMeasurer, cityStyle: TextStyle,
    captionStyle: TextStyle, density: Density): Int {
    val city = measurer.measure("Город", cityStyle, density = density).size.height
    val caption = measurer.captionHeight(captionStyle, density)
    return city + caption + 3 * with(density) { historyGap.roundToPx() }
}

@Composable
internal fun PositionedCityHistory(sessionId: String, history: List<HistoryEntry>, modifier: Modifier = Modifier,
    fadeTop: Boolean = false, topCut: () -> Int = { 0 }, onFrame: ((HistoryFrame) -> Unit)?) = key(sessionId) {
    val list = rememberLazyListState()
    val presentation = remember { HistoryPresentation(history) }
    SideEffect { presentation.accept(history) }
    val generation = presentation.generation
    var positionedGeneration by rememberSaveable { mutableIntStateOf(-1) }
    var reveal by remember(generation) { mutableStateOf<HistoryReveal?>(null) }
    val dragged by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(presentation, generation, list) {
        suspend fun layout(count: Int) {
            snapshotFlow { list.layoutInfo }.first { it.totalItemsCount == count }
            // Avoid re-entering measurement from a layoutInfo notification.
            withFrameNanos { }
        }
        layout(presentation.presentedCount)
        if (positionedGeneration != generation) {
            if (presentation.presentedCount > 0) list.scrollToItem(presentation.presentedCount - 1)
            positionedGeneration = generation
        }
        while (currentCoroutineContext().isActive) {
            snapshotFlow { presentation.presentedCount < presentation.accepted.size && !dragged && !list.isScrollInProgress }.first { it }
            val ticket = presentation.begin() ?: continue
            try {
                if (presentation.presentedCount > 0 && list.canScrollForward) {
                    list.animateScrollToItem(presentation.presentedCount - 1)
                    val info = list.layoutInfo
                    val tail = info.visibleItemsInfo.lastOrNull()
                    val offset = ((tail?.size ?: 0) - info.viewportEndOffset).coerceAtLeast(0)
                    if (offset > 0 && tail?.offset != -offset)
                        list.animateScrollToItem(presentation.presentedCount - 1, offset)
                }
            } catch (cancelled: CancellationException) {
                if (!currentCoroutineContext().isActive) throw cancelled
                presentation.finish(ticket) // A gesture won the scroll's mutation mutex.
                continue
            }
            if (!presentation.isCurrent(ticket)) continue
            val scene = HistoryReveal(ticket, list.layoutInfo.visibleItemsInfo
                .filter { it.offset + it.size > 0 && it.offset < list.layoutInfo.viewportEndOffset }.map { it.index })
            reveal = scene
            presentation.reveal(ticket)
            withFrameNanos { }
            scene.visibility.targetState = true
            val interruptedByGesture = snapshotFlow {
                when {
                    dragged -> true
                    scene.visibility.isIdle && scene.visibility.currentState -> false
                    else -> null
                }
            }.filterNotNull().first()
            presentation.commit(ticket)
            layout(presentation.presentedCount)
            if (!interruptedByGesture && !dragged) {
                val offset = ((scene.frames[ticket.index]?.third ?: 0) - list.layoutInfo.viewportEndOffset).coerceAtLeast(0)
                list.scrollToItem(ticket.index, offset)
            }
            withFrameNanos { }
            reveal = null
            presentation.finish(ticket)
        }
    }
    val density = LocalDensity.current
    val style = historyCityStyle()
    val measurer = rememberTextMeasurer()
    val captionStyle = MaterialTheme.typography.bodyMedium
    val pairHeight = remember(measurer, style, captionStyle, density) { historyPairHeight(measurer, style, captionStyle, density) }
    val height = pairHeight * 2
    val stride = pairHeight
    val viewportHeight = with(density) { height.toDp() }
    val viewport = remember { arrayOfNulls<LayoutCoordinates>(1) }
    fun frame(): HistoryFrame {
        val info = list.layoutInfo
        val scene = reveal
        val items = scene?.frames?.values?.takeIf { it.isNotEmpty() }?.toList()
            ?: info.visibleItemsInfo.map { Triple(it.index, it.offset, it.size) }
        return historyFrame(items, height, stride.toFloat()).copy(phase = presentation.phase, presentedCount = presentation.presentedCount)
    }
    val observer = rememberUpdatedState(onFrame)
    val currentFrame = rememberUpdatedState(::frame)
    LaunchedEffect(list, stride, onFrame != null) {
        if (observer.value != null) snapshotFlow { currentFrame.value() }.collect { observer.value?.invoke(it) }
    }
    val edge = if (fadeTop) Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val cut = topCut().coerceAtLeast(0)
            val clipped = reveal?.frames?.values?.takeIf { it.isNotEmpty() }?.any { it.second < cut && it.second + it.third > cut }
                ?: list.layoutInfo.visibleItemsInfo.any { it.offset < cut && it.offset + it.size > cut }
            if (clipped) {
                val fadeHeight = 8.dp.toPx().coerceAtMost(size.height - cut)
                if (fadeHeight > 0f) drawRect(
                    Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = cut.toFloat(), endY = cut + fadeHeight),
                    blendMode = BlendMode.DstIn,
                )
            }
        } else Modifier
    Box(modifier.fillMaxWidth().height(viewportHeight).clipToBounds().then(edge).onGloballyPositioned { viewport[0] = it }) {
        LazyColumn(Modifier.fillMaxSize().testTag("game-history").graphicsLayer { alpha = if (reveal == null) 1f else 0f }
            .then(if (reveal != null) Modifier.clearAndSetSemantics {} else Modifier), state = list,
            verticalArrangement = Arrangement.Bottom) {
            items(presentation.presentedCount, key = { "$sessionId:$it" }) { index ->
                HistoryRow(index, presentation.accepted[index], style, ::frame, tagged = reveal == null)
            }
        }
        reveal?.let { scene ->
            HistoryRevealLayer(scene, presentation.accepted, style, ::frame, { viewport[0] }, Modifier.align(Alignment.BottomCenter))
        }
    }
}
