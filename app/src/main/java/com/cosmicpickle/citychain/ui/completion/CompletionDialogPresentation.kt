package com.cosmicpickle.citychain.ui.completion

import android.content.res.Configuration
import com.cosmicpickle.citychain.ui.theme.LocalCitiesAppearance

import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.ui.localization.gameStrings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.session.*
import com.cosmicpickle.citychain.ui.menu.MenuDesignTheme

/** Presentation only. The caller owns validation, operations and dialog-specific dismissal. */
@Composable
internal fun CompletionDialogPresentation(
    modal: CompletionState,
    difficulty: Difficulty?,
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
                    CompletionHandoffTrace.dialogLayout(modal.id, it.boundsInWindow())
                }) {
                    if (modal.kind == CompletionKind.LevelWin || modal.kind == CompletionKind.FullWin) {
                        val availableHeight = LocalConfiguration.current.screenHeightDp.dp
                        val crownSize = if (availableHeight < 400.dp) availableHeight * .18f else availableHeight * .28f
                        Icon(
                            painterResource(if (modal.battleVictory) R.drawable.ic_win_trophy else R.drawable.ic_win_crown),
                            contentDescription = null,
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                                .size(crownSize.coerceIn(56.dp, 144.dp))
                                .testTag(if (modal.battleVictory) "completion-battle-trophy" else "completion-crown"),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    val finalizing = modal.phase == CompletionPhase.Finalizing
                    when (modal.kind) {
                        CompletionKind.Exit -> ExitDialogTitle(finalizing)
                        CompletionKind.LevelWin -> GameDialogTitle(
                            if (modal.battleVictory) strings.text(R.string.battle_level_win)
                            else strings.text(R.string.level_win, difficulty?.let(strings::difficulty).orEmpty())
                        )
                        CompletionKind.FullWin -> GameDialogTitle(strings.text(R.string.full_win))
                        CompletionKind.Defeat -> GameDialogTitle(strings.text(R.string.game_finished))
                    }
                    CompletionScore(modal.score)
                    modal.error?.let { Feedback(strings.text(when (it) {
                        CompletionError.Finalize -> R.string.finalize_failed
                        CompletionError.Intent -> R.string.finalize_failed
                        CompletionError.Dispose -> R.string.dispose_failed
                        CompletionError.Statistics -> R.string.statistics_save_failed
                        CompletionError.FinalizeRetry -> R.string.finalize_failed_retry
                    }), error = true) }
                    if (modal.kind != CompletionKind.Exit && finalizing) {
                        Feedback(strings.text(R.string.finalizing_game))
                    }
                    CompletionActions(modal, onConfirm, onDismiss, onRetry, onExitAfterFailure,
                        Modifier.align(Alignment.CenterHorizontally))
                }
            }
        }
    }
}

@Composable
private fun ExitDialogTitle(finalizing: Boolean) {
    val strings = gameStrings()
    val question = strings.text(R.string.finish_question)
    val status = strings.text(R.string.finalizing_game)
    val style = MaterialTheme.typography.titleLarge
    // Measure both translations at the actual width. Only the current title is placed and announced.
    Layout(content = {
        Text(if (finalizing) status else question, Modifier.fillMaxWidth().semantics {
            heading()
            if (finalizing) liveRegion = LiveRegionMode.Polite
        }, style = style, textAlign = TextAlign.Center)
        Text(if (finalizing) question else status, Modifier.fillMaxWidth().clearAndSetSemantics {},
            style = style, textAlign = TextAlign.Center)
    }) { children, constraints ->
        val title = children[0].measure(constraints)
        val height = maxOf(title.height, children[1].measure(constraints).height)
        layout(title.width, height) { title.placeRelative(0, (height - title.height) / 2) }
    }
}

@Composable
private fun CompletionActions(modal: CompletionState, onConfirm: () -> Unit, onDismiss: () -> Unit,
    onRetry: () -> Unit, onExitAfterFailure: () -> Unit, modifier: Modifier) {
    val strings = gameStrings()
    val failed = modal.phase == CompletionPhase.IntentFailed || modal.phase == CompletionPhase.FinalizeFailed
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val hasDismiss = modal.kind == CompletionKind.Exit || modal.kind == CompletionKind.LevelWin
    val dismissText = strings.text(if (modal.kind == CompletionKind.LevelWin) R.string.continue_after_victory else R.string.cancel)
    val primaryText = strings.text(if (failed) R.string.retry else R.string.exit)
    val primaryTag = if (failed) "completion-retry" else "completion-confirm"
    val primaryAction = if (failed) onRetry else onConfirm
    val secondaryText = if (failed) strings.text(R.string.exit) else dismissText
    val secondaryTag = if (failed) "completion-exit-after-failure" else "completion-dismiss"
    val secondaryAction = if (failed) onExitAfterFailure else onDismiss
    val paired = failed || hasDismiss
    val enabled = failed || modal.canDecide
    Column(modifier.widthIn(max = if (landscape && paired) 440.dp else 260.dp).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (landscape && paired) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DialogAction(primaryText, enabled, primaryAction, primaryTag,
                    modifier = Modifier.weight(1f).fillMaxHeight(), compact = true)
                DialogAction(secondaryText, enabled, secondaryAction, secondaryTag, secondary = true,
                    modifier = Modifier.weight(1f).fillMaxHeight(), compact = true)
            }
        } else {
            DialogAction(primaryText, enabled, primaryAction, primaryTag, compact = true)
            if (paired) DialogAction(secondaryText, enabled, secondaryAction, secondaryTag, secondary = true, compact = true)
        }
        if (failed && hasDismiss && modal.canDecide) {
            DialogAction(dismissText, true, onDismiss, "completion-dismiss", secondary = true, compact = true)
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
private fun CompletionScore(score: Long) {
    val strings = gameStrings()
    Text(score.toString(), Modifier.fillMaxWidth().testTag("completion-score")
        .clearAndSetSemantics { contentDescription = strings.text(R.string.score_description, score.toString()) },
        style = MaterialTheme.typography.headlineSmall.copy(fontSize = 28.sp, lineHeight = 36.sp),
        textAlign = TextAlign.Center)
}

@Composable
private fun Feedback(text: String, error: Boolean = false) {
    Text(text, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun DialogAction(text: String, enabled: Boolean, onClick: () -> Unit, tag: String, secondary: Boolean = false,
    modifier: Modifier = Modifier, compact: Boolean = false) {
    val style = if (compact) MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 24.sp)
        else MaterialTheme.typography.titleMedium
    val padding = if (compact) PaddingValues(horizontal = 12.dp, vertical = 6.dp) else ButtonDefaults.ContentPadding
    val buttonModifier = modifier.fillMaxWidth().heightIn(min = if (compact) 48.dp else 56.dp).testTag(tag)
    if (secondary) OutlinedButton(onClick, buttonModifier, enabled, shape = LocalCitiesAppearance.current.actionShape,
        contentPadding = padding,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        border = BorderStroke(1.5.dp, if (enabled) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface.copy(alpha = .38f))) {
        Text(text, style = style, textAlign = TextAlign.Center)
    } else Button(onClick, buttonModifier, enabled, shape = LocalCitiesAppearance.current.actionShape, contentPadding = padding) {
        Text(text, style = style, textAlign = TextAlign.Center)
    }
}
