package com.example.citygame.ui.menu

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.constrainHeight
import kotlin.math.roundToInt

internal enum class MenuRetry { ReadSettings, WriteSettings, Start }
internal data class MenuNotice(val text: String, val retry: MenuRetry? = null, val retryLabel: String = "Повторить", val retryEnabled: Boolean = true)

/** Presentation only. Both the debug host and the eventual production adapter own state. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MainMenuContent(
    difficulty: String,
    canPrevious: Boolean,
    canNext: Boolean,
    canStart: Boolean,
    canOpenScores: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onStart: () -> Unit,
    onScores: () -> Unit,
    onClose: () -> Unit,
    onRetry: (MenuRetry) -> Unit,
    modifier: Modifier = Modifier,
    notices: List<MenuNotice> = emptyList(),
) {
    Scaffold(
        modifier = modifier.fillMaxSize().safeDrawingPadding(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                CenterAlignedTopAppBar(
                    title = { Text("Города", style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() }) },
                    actions = {
                        IconButton(onClick = onClose, modifier = Modifier.size(48.dp)
                            .semantics { contentDescription = "Закрыть приложение" }) {
                            val color = MaterialTheme.colorScheme.onSurface
                            Canvas(Modifier.size(16.dp)) {
                                drawLine(color, Offset(2.dp.toPx(), 2.dp.toPx()), Offset(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()), 1.6.dp.toPx(), StrokeCap.Square)
                                drawLine(color, Offset(size.width - 2.dp.toPx(), 2.dp.toPx()), Offset(2.dp.toPx(), size.height - 2.dp.toPx()), 1.6.dp.toPx(), StrokeCap.Square)
                            }
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                    windowInsets = WindowInsets(0, 0, 0, 0),
                )
                Box(Modifier.fillMaxWidth().height(1.dp).background(Brush.horizontalGradient(
                    listOf(MaterialTheme.colorScheme.surface, Color(0xFFD0D0D0), MaterialTheme.colorScheme.surface))))
            }
        },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val availableHeight = maxHeight
            // Measure the approved group independently: errors must not recenter its controls.
            Layout(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).testTag("menu-scroll")
                    .heightIn(min = availableHeight).padding(horizontal = MenuDimensions.horizontalPadding),
                content = {
                    Column {
                        MenuAction("Старт", canStart, true, onStart, Modifier.testTag("menu-start"))
                        Spacer(Modifier.height(MenuDimensions.gap))
                        MenuArrowSelector("Сложность", difficulty, canPrevious, canNext, onPrevious, onNext,
                            "Предыдущая сложность", "Следующая сложность", Modifier.testTag("menu-difficulty"))
                        Spacer(Modifier.height(MenuDimensions.gap))
                        MenuArrowSelector("Язык", "Русский", false, false, {}, {},
                            "Предыдущий язык", "Следующий язык", Modifier.testTag("menu-language"))
                        Spacer(Modifier.height(MenuDimensions.scoresGap))
                        MenuAction("Рекорды", canOpenScores, false, onScores, Modifier.testTag("menu-scores"))
                    }
                    Column {
                        notices.forEach { notice ->
                            Spacer(Modifier.height(12.dp))
                            Text(notice.text, style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                            notice.retry?.let { retry ->
                                TextButton(onClick = { onRetry(retry) }, enabled = notice.retryEnabled, modifier = Modifier.heightIn(min = 48.dp)) {
                                    Text(notice.retryLabel)
                                }
                            }
                        }
                    }
                },
            ) { children, constraints ->
                val loose = constraints.copy(minHeight = 0)
                val group = children[0].measure(loose)
                val messages = children[1].measure(loose)
                val verticalPadding = 24.dp.roundToPx()
                val top = maxOf(verticalPadding, ((constraints.minHeight - group.height) / 2f).roundToInt())
                val height = constraints.constrainHeight(top + group.height + messages.height + verticalPadding)
                layout(constraints.maxWidth, height) {
                    group.placeRelative(0, top)
                    messages.placeRelative(0, top + group.height)
                }
            }
        }
    }
}

@Composable
private fun MenuAction(text: String, enabled: Boolean, filled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = if (filled) ButtonDefaults.buttonColors() else ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
    Button(onClick, modifier.fillMaxWidth().heightIn(min = MenuDimensions.actionHeight), enabled = enabled,
        shape = RectangleShape, colors = colors,
        border = if (filled) null else BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)) {
        Text(text, style = MaterialTheme.typography.headlineSmall)
    }
}

@Composable
private fun MenuArrowSelector(
    label: String, value: String, previous: Boolean, next: Boolean,
    onPrevious: () -> Unit, onNext: () -> Unit,
    previousDescription: String, nextDescription: String,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth().heightIn(min = MenuDimensions.selectorHeight)
        .border(1.5.dp, MaterialTheme.colorScheme.outline).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        MenuArrow(false, previous, previousDescription, onPrevious)
        Column(Modifier.weight(1f).padding(vertical = 9.dp).semantics(mergeDescendants = true) {
            stateDescription = value
        }, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium)
        }
        MenuArrow(true, next, nextDescription, onNext)
    }
}

@Composable
private fun MenuArrow(right: Boolean, enabled: Boolean, description: String, onClick: () -> Unit) {
    IconButton(onClick, enabled = enabled, modifier = Modifier.size(48.dp).semantics { contentDescription = description }) {
        val color = if (enabled) MaterialTheme.colorScheme.onSurface else
            lerp(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.onSurface, .28f)
        Canvas(Modifier.size(20.dp)) {
            val x1 = if (right) size.width * .35f else size.width * .65f
            val x2 = size.width - x1
            drawLine(color, Offset(x1, size.height * .15f), Offset(x2, size.height * .5f), 2.6.dp.toPx(), StrokeCap.Square)
            drawLine(color, Offset(x2, size.height * .5f), Offset(x1, size.height * .85f), 2.6.dp.toPx(), StrokeCap.Square)
        }
    }
}
