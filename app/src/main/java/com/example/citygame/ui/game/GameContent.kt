package com.example.citygame.ui.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.citygame.domain.model.LetterRange
import com.example.citygame.ui.components.CitiesTopAppBar
import com.example.citygame.ui.menu.MenuDesignTheme

internal data class PlayedCity(val playedName: String, val letterRange: LetterRange)

internal data class GameContentState(
    val sessionId: String,
    val history: List<PlayedCity>,
    val score: Long,
    val draft: String = "",
    val requiredLetter: String? = null,
    val message: String = "",
    val hint: String? = null,
    val canEdit: Boolean = true,
    val canSubmit: Boolean = true,
    val canRetry: Boolean = false,
    val showRetry: Boolean = false,
    val statusMessage: String = "",
)

internal fun playedText(city: PlayedCity, highlight: Color) = AnnotatedString.Builder(city.playedName).apply {
    addStyle(SpanStyle(color = highlight, textDecoration = TextDecoration.Underline), city.letterRange.startInclusive, city.letterRange.endExclusive)
}.toAnnotatedString()

@Composable
private fun PlayedHistory(sessionId: String, history: List<PlayedCity>, modifier: Modifier = Modifier) = key(sessionId) {
    val list = rememberLazyListState()
    var lastSeenCount by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(history.size) {
        if (history.size > lastSeenCount) {
            list.scrollToItem(history.lastIndex)
            lastSeenCount = history.size
        }
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val highlight = MaterialTheme.colorScheme.error
        val foreground = MaterialTheme.colorScheme.onSurface
        val background = MaterialTheme.colorScheme.background
        val style = MaterialTheme.typography.headlineSmall.copy(fontSize = 28.8.sp, lineHeight = 36.sp, textAlign = TextAlign.Center)
        val width = constraints.maxWidth
        val height = remember(history, width, density.fontScale, style) {
            maxOf(measurer.measure("Город", style).size.height,
                history.maxOfOrNull { measurer.measure(playedText(it, highlight), style, constraints = Constraints(maxWidth = width)).size.height } ?: 0)
        }
        val row = with(density) { height.toDp() } + 8.dp
        LazyColumn(Modifier.fillMaxWidth().height(row * 2).testTag("game-history"), state = list) {
            itemsIndexed(history, key = { index, _ -> "$sessionId:$index" }) { index, city ->
                val previous = index < history.lastIndex
                val cityStyle = if (previous) style.copy(fontSize = 25.92.sp, lineHeight = 32.4.sp) else style
                val cityColor = if (previous) lerp(foreground, background, .1f) else foreground
                val letterColor = if (previous) lerp(highlight, background, .1f) else highlight
                Box(Modifier.fillMaxWidth().height(row).testTag("move-$index").padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                    Text(playedText(city, letterColor), Modifier.fillMaxWidth().testTag("move-name-$index"), style = cityStyle, color = cityColor)
                }
            }
        }
    }
}

/** Pure presentation: callbacks own all accepted moves, hints and logical input gates. */
@Composable
internal fun GameContent(
    state: GameContentState,
    onDraft: (String) -> Unit,
    onSubmit: () -> Unit,
    onHint: () -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    imeOverride: Boolean? = null,
    onLayout: (GameLayoutInfo) -> Unit = {},
    presentation: GamePresentation = GamePresentation.ApprovedStage16,
    onCorrectionLayout: ((CorrectionPlacement) -> Unit)? = null,
    onHistoryFrame: ((HistoryFrame) -> Unit)? = null,
    onEditorInfo: ((Int, Int) -> Unit)? = null,
) {
    MenuDesignTheme {
        val corrected = presentation == GamePresentation.CorrectionPreview
        val density = LocalDensity.current
        var inputFrameHeight by remember { mutableStateOf(56.dp) }
        var closedPlacement by remember(state.sessionId) { mutableStateOf<CorrectionPlacement?>(null) }
        val inputLabel = state.requiredLetter?.let { "Город на '$it'" } ?: "Название города"
        val inputLabelStyle = MaterialTheme.typography.labelMedium
        val labelMeasurer = rememberTextMeasurer()
        val labelHeight = remember(inputLabel, inputLabelStyle, density) {
            labelMeasurer.measure(inputLabel, inputLabelStyle).size.height
        }
        val labelHalfHeight = with(density) { labelHeight.toDp() / 2 }
        val ime = imeOverride ?: (WindowInsets.ime.getBottom(density) > 0)
        val focus = remember(state.sessionId) { FocusRequester() }
        val bring = remember(state.sessionId) { BringIntoViewRequester() }
        var focused by remember(state.sessionId) { mutableStateOf(false) }
        var info by remember { mutableStateOf<GameLayoutInfo?>(null) }
        val outer = key(state.sessionId) { rememberScrollState() }
        // This scroll only reveals the existing editor; it never opens the keyboard or requests focus.
        LaunchedEffect(info, ime, focused) {
            if (ime && focused && info?.scrollable == true) bring.bringIntoView()
        }
        fun retainFocus() { if (ime) focus.requestFocus() }
        fun submit() { if (state.canSubmit) { retainFocus(); onSubmit() } }
        Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().imePadding()) {
            CitiesTopAppBar("Города", onClose, onBack = onBack)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().testTag("game-viewport")) {
                val viewport = constraints.maxHeight
                Layout(
                    modifier = Modifier.fillMaxWidth().verticalScroll(outer).padding(horizontal = 28.dp)
                        .testTag("game-body").semantics { stateDescription = info?.mode?.name ?: "Measuring" },
                    content = {
                        if (corrected) PositionedCityHistory(state.sessionId, state.history, onHistoryFrame)
                        else PlayedHistory(state.sessionId, state.history)
                        Box(Modifier.fillMaxWidth()) {
                            Text(state.score.toString(), Modifier.fillMaxWidth().testTag("game-score").semantics {
                                contentDescription = "Очки: ${state.score}"
                            }, style = MaterialTheme.typography.headlineSmall.copy(fontSize = 44.8.sp, lineHeight = 56.sp), textAlign = TextAlign.Center)
                        }
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            val messageStyle = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 24.sp)
                            if (state.statusMessage.isNotEmpty()) Text(state.statusMessage, style = messageStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                            if (state.hint != null) {
                                Text("Может это '${state.hint}'?", Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("game-hint")
                                    .clickable(enabled = state.canEdit, onClickLabel = "Подставить город") { retainFocus(); onHint() }
                                    .padding(vertical = 12.dp), style = messageStyle, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                            } else {
                                Text(state.message, Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("game-message")
                                    .padding(vertical = 12.dp), style = messageStyle, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                            }
                            if (state.showRetry || state.canRetry) TextButton(onClick = onRetry, enabled = state.canRetry, modifier = Modifier.heightIn(min = 48.dp)) { Text("Повторить действие") }
                        }
                        Row(Modifier.fillMaxWidth().bringIntoViewRequester(bring), horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = if (corrected) Alignment.Top else Alignment.CenterVertically) {
                          CityKeyboardPolicy(corrected, onEditorInfo) {
                            Box(Modifier.weight(1f)) {
                              OutlinedTextField(state.draft, { if (state.canEdit) onDraft(it) },
                                Modifier.fillMaxWidth().padding(top = labelHalfHeight).onSizeChanged {
                                    if (corrected) inputFrameHeight = with(density) { it.height.toDp() }.coerceAtLeast(48.dp)
                                }.focusRequester(focus).onFocusChanged { focused = it.isFocused }
                                    .testTag("city-input").semantics {
                                        contentDescription = inputLabel
                                        stateDescription = if (state.canEdit) "Ввод города" else "Ввод города недоступен"
                                    },
                                textStyle = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 24.sp),
                                singleLine = true, shape = RectangleShape,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done,
                                    autoCorrectEnabled = if (corrected) false else null),
                                keyboardActions = KeyboardActions(onDone = { submit() }),
                                trailingIcon = { if (state.draft.isNotEmpty()) IconButton(onClick = { if (state.canEdit) { retainFocus(); onDraft("") } }, enabled = state.canEdit,
                                    modifier = Modifier.size(48.dp).semantics { contentDescription = "Очистить город" }) { Text("×", style = MaterialTheme.typography.headlineSmall) } },
                                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.outline))
                              // A fixed caption masks only its section of the outline. It never
                              // changes position/colour with focus, text or IME; the editor owns its accessible name.
                              Text(inputLabel, Modifier.align(Alignment.TopStart).padding(start = 12.dp)
                                  .background(MaterialTheme.colorScheme.background).padding(horizontal = 4.dp)
                                  .clearAndSetSemantics { testTag = "city-input-label" },
                                  style = inputLabelStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                          }
                          Box(Modifier.padding(top = if (corrected) labelHalfHeight else 0.dp)) {
                            FilledIconButton(onClick = { submit() }, enabled = state.canSubmit, shape = RectangleShape,
                                modifier = Modifier.size(if (corrected) inputFrameHeight else 48.dp).testTag("city-submit").semantics { contentDescription = "Подтвердить город" }) {
                                val color = if (state.canSubmit) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface.copy(alpha = .38f)
                                Canvas(Modifier.size(20.dp)) {
                                    drawPath(Path().apply { moveTo(size.width * .2f, 0f); lineTo(size.width, size.height / 2); lineTo(size.width * .2f, size.height); close() }, color)
                                }
                            }
                          }
                        }
                    },
                ) { children, constraints ->
                    val sizes = children.map { it.measure(Constraints(maxWidth = constraints.maxWidth)) }
                    val placement = if (corrected) correctionPlacement(ime, viewport, sizes.map { it.height },
                        24.dp.roundToPx(), 8.dp.roundToPx(), closedPlacement) else null
                    if (placement != null) {
                        if (!ime && closedPlacement != placement) closedPlacement = placement
                        onCorrectionLayout?.invoke(placement)
                    }
                    val measured = placement?.info ?: gameLayoutInfo(ime, viewport, sizes.map { it.height }, 24.dp.roundToPx(), 8.dp.roundToPx())
                    // Publishing geometry does not select/replace composition slots, especially the editor.
                    if (info != measured) { info = measured; onLayout(measured) }
                    val gap = if (measured.mode == GameLayoutMode.Full) 24.dp.roundToPx() else 8.dp.roundToPx()
                    layout(constraints.maxWidth, maxOf(viewport, measured.contentHeight)) {
                        var y = gap
                        sizes.forEachIndexed { index, child ->
                            if (index != 1 || measured.scoreVisible) {
                                child.placeRelative(0, placement?.offsets?.get(index) ?: y)
                                y += child.height + gap
                            }
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun GameReadyPreview() {
    GameContent(GameContentState("preview", listOf(PlayedCity("Волгоград", LetterRange(8, 9)), PlayedCity("Днепр", LetterRange(4, 5))), 1000, requiredLetter = "р", message = "Молодец!"), {}, {}, {}, {}, {}, {})
}

@Preview(showBackground = true, fontScale = 2f)
@Composable
private fun GameLargePreview() {
    GameContent(GameContentState("preview", emptyList(), Long.MAX_VALUE, hint = "Петропавловск-Камчатский"), {}, {}, {}, {}, {}, {})
}
