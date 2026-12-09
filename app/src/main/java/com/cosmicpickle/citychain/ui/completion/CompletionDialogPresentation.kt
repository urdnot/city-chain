package com.cosmicpickle.citychain.ui.completion

import com.cosmicpickle.citychain.ui.theme.LocalCitiesAppearance

import com.cosmicpickle.citychain.data.scores.ScoreInputIssue
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.Constraints
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.ui.localization.GameStrings
import com.cosmicpickle.citychain.ui.localization.gameStrings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.session.*
import com.cosmicpickle.citychain.ui.label
import com.cosmicpickle.citychain.ui.menu.MenuDesignTheme

/** Presentation only. The caller owns validation, operations and dialog-specific dismissal. */
@Composable
internal fun CompletionDialogPresentation(
    modal: CompletionState,
    difficulty: Difficulty?,
    onName: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onExitAfterFailure: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = gameStrings()
    MenuDesignTheme {
        Dialog(onDismissRequest = onDismiss, properties = DialogProperties(
            dismissOnBackPress = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
        )) {
            com.cosmicpickle.citychain.ui.theme.ThemeSystemBars(com.cosmicpickle.citychain.ui.theme.LocalAppTheme.current)
            val initialFocus = remember { FocusRequester() }
            var initialFocusDone by rememberSaveable(modal.id) { mutableStateOf(false) }
            LaunchedEffect(modal.id) {
                if (!initialFocusDone) { initialFocus.requestFocus(); initialFocusDone = true }
            }
            val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
            BackHandler(enabled = !imeVisible) { CompletionHandoffTrace.emit("dialog-back id=${modal.id}"); onDismiss() }
            Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
                Box(Modifier.size(1.dp).focusRequester(initialFocus).focusTarget())
                // A separate hit surface makes inside scrolling distinct from outside dismissal.
                Box(Modifier.matchParentSize().clickable(
                    interactionSource = null, indication = null, onClickLabel = strings.text(R.string.close_dialog), onClick = onDismiss,
                ))
                GameDialogPanel("completion", modifier, Modifier.onGloballyPositioned {
                    CompletionHandoffTrace.emit("dialog-layout id=${modal.id} bounds=${it.boundsInWindow()}")
                }) {
                    GameDialogTitle(when (modal.kind) {
                        CompletionKind.Exit -> strings.text(R.string.finish_question)
                        CompletionKind.LevelWin -> strings.text(R.string.level_win, difficulty?.let(strings::difficulty).orEmpty())
                        CompletionKind.FullWin -> strings.text(R.string.full_win)
                    })
                    val issueMessage = modal.nameIssue?.let { strings.text(it.messageId()) }
                    NameAndScore(modal, onName, issueMessage)
                    NameFeedback(issueMessage, strings)
                    if (modal.recordSaved) Feedback(strings.text(R.string.record_saved))
                    modal.error?.let { Feedback(strings.text(when (it) {
                        CompletionError.Finalize -> R.string.finalize_failed
                        CompletionError.Save -> R.string.save_failed
                        CompletionError.Dispose -> R.string.dispose_failed
                        CompletionError.Statistics -> R.string.statistics_save_failed
                        CompletionError.SaveRetry -> R.string.save_failed_retry
                        CompletionError.FinalizeRetry -> R.string.finalize_failed_retry
                    }), error = true) }
                    when (modal.phase) {
                        CompletionPhase.Saving -> Feedback(strings.text(R.string.saving_record))
                        CompletionPhase.Finalizing -> Feedback(strings.text(R.string.finalizing_game))
                        else -> Unit
                    }
                    val failed = modal.phase == CompletionPhase.SaveFailed || modal.phase == CompletionPhase.FinalizeFailed
                    if (failed) {
                        DialogAction(strings.text(R.string.retry), true, onRetry, "completion-retry")
                        DialogAction(strings.text(R.string.exit), true, onExitAfterFailure, "completion-exit-after-failure", secondary = true)
                    } else DialogAction(strings.text(if (modal.name.isEmpty()) R.string.exit_without_saving else R.string.save_exit), modal.canDecide, onConfirm, "completion-confirm")
                    if (modal.kind != CompletionKind.FullWin)
                        DialogAction(if (modal.kind == CompletionKind.LevelWin) strings.text(R.string.continue_game) else strings.text(R.string.cancel),
                            modal.canDecide, onDismiss, "completion-dismiss", secondary = true)
                }
            }
        }
    }
}

@Composable
internal fun GameDialogPanel(
    tag: String,
    modifier: Modifier = Modifier,
    frameModifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()
        .windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets.ime)).padding(16.dp),
        contentAlignment = Alignment.Center) {
        val compact = maxHeight < 400.dp
        Surface(modifier.widthIn(max = 560.dp).fillMaxWidth().heightIn(max = maxHeight)
            .then(frameModifier).testTag("$tag-dialog").pointerInput(Unit) { detectTapGestures { } },
            shape = LocalCitiesAppearance.current.dialogShape,
            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
            color = MaterialTheme.colorScheme.surface, shadowElevation = 0.dp) {
            Column(Modifier.testTag("$tag-scroll").verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = if (compact) 12.dp else 20.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 14.dp),
                content = content)
        }
    }
}

@Composable
internal fun GamePromptDialog(tag: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
    )) {
        com.cosmicpickle.citychain.ui.theme.ThemeSystemBars(com.cosmicpickle.citychain.ui.theme.LocalAppTheme.current)
        val dismiss by rememberUpdatedState(onDismiss)
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { dismiss() } })
            val trace = if (CompletionHandoffTrace.sink == null) Modifier else Modifier.onGloballyPositioned {
                CompletionHandoffTrace.emit("prompt-layout tag=$tag bounds=${it.boundsInWindow()}")
            }
            GameDialogPanel(tag, frameModifier = trace, content = content)
        }
    }
}

@Composable
internal fun GameDialogTitle(text: String) = GameDialogTitle(AnnotatedString(text))

@Composable
internal fun GameDialogTitle(text: AnnotatedString) {
    Text(text, Modifier.fillMaxWidth().semantics { heading() },
        style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
}

@Composable
private fun NameAndScore(modal: CompletionState, onName: (String) -> Unit, issueMessage: String?) {
    val strings = gameStrings()
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val scoreStyle = MaterialTheme.typography.headlineSmall.copy(fontSize = 28.sp, lineHeight = 36.sp)
    val scoreWidth = with(density) { measurer.measure(modal.score.toString(), scoreStyle).size.width.toDp() }
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("completion-name-score")) {
        val widths = nameScoreWidths(with(density) { maxWidth.roundToPx() },
            with(density) { (scoreWidth + 2.dp).roundToPx() }, with(density) { 16.dp.roundToPx() },
            with(density) { (144.dp * fontScale).roundToPx() })
        val stacked = widths.stacked
        val name: @Composable (Modifier) -> Unit = { fieldModifier ->
            OutlinedTextField(modal.name, onName, fieldModifier.clipToBounds().heightIn(min = 56.dp).testTag("record-name")
                .semantics {
                    contentDescription = strings.text(R.string.record_name)
                    if (issueMessage != null) error(issueMessage)
                }, enabled = modal.canDecide, isError = issueMessage != null,
                singleLine = true, shape = LocalCitiesAppearance.current.inputShape,
                textStyle = MaterialTheme.typography.titleMedium,
                placeholder = { Text(strings.text(R.string.enter_name), style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, autoCorrectEnabled = false),
                trailingIcon = if (modal.name.isNotEmpty()) ({
                    IconButton(onClick = { onName("") }, enabled = modal.canDecide,
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("record-name-clear")
                            .semantics { contentDescription = strings.text(R.string.clear_name) }) {
                        Text("×", style = MaterialTheme.typography.titleLarge)
                    }
                }) else null,
                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.outline))
        }
        val score: @Composable (Modifier) -> Unit = { scoreModifier ->
            Text(modal.score.toString(), scoreModifier.testTag("completion-score")
                .clearAndSetSemantics { contentDescription = strings.text(R.string.score_description, modal.score.toString()) },
                style = scoreStyle, textAlign = TextAlign.Center)
        }
        if (stacked) Column(Modifier.semantics { stateDescription = "stacked" }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            name(Modifier.fillMaxWidth()); score(Modifier.fillMaxWidth())
        } else Row(Modifier.fillMaxWidth().semantics { stateDescription = "row" },
            verticalAlignment = Alignment.CenterVertically) {
            name(Modifier.width(with(density) { widths.field.toDp() }))
            Spacer(Modifier.weight(1f).widthIn(min = 16.dp))
            score(Modifier.width(scoreWidth + 2.dp))
        }
    }
}

private fun ScoreInputIssue.messageId() = when (this) {
    ScoreInputIssue.EmptyName -> R.string.record_name_empty
    ScoreInputIssue.NameTooLong -> R.string.record_name_long
    ScoreInputIssue.ExcessDiacritics -> R.string.record_name_marks
    ScoreInputIssue.InvalidName, ScoreInputIssue.NegativeScore -> R.string.invalid_record_name
}

@Composable
private fun NameFeedback(message: String?, strings: GameStrings) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodyMedium
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = constraints.maxWidth
        val height = remember(measurer, style, strings, width) {
            ScoreInputIssue.entries.maxOf { issue ->
                measurer.measure(strings.text(issue.messageId()), style, constraints = Constraints(maxWidth = width)).size.height
            }
        }
        Box(Modifier.heightIn(min = with(LocalDensity.current) { height.toDp() })) {
            if (message != null) Feedback(message, error = true)
        }
    }
}

@Composable
private fun Feedback(text: String, error: Boolean = false) {
    Text(text, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun DialogAction(text: String, enabled: Boolean, onClick: () -> Unit, tag: String, secondary: Boolean = false) {
    val style = MaterialTheme.typography.titleMedium
    val modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag(tag)
    if (secondary) OutlinedButton(onClick, modifier, enabled, shape = LocalCitiesAppearance.current.actionShape,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        border = BorderStroke(1.5.dp, if (enabled) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface.copy(alpha = .38f))) {
        Text(text, style = style, textAlign = TextAlign.Center)
    } else Button(onClick, modifier, enabled, shape = LocalCitiesAppearance.current.actionShape) {
        Text(text, style = style, textAlign = TextAlign.Center)
    }
}
