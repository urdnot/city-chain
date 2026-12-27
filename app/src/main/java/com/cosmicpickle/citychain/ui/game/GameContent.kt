package com.cosmicpickle.citychain.ui.game

import com.cosmicpickle.citychain.ui.theme.citiesScreenBackground
import com.cosmicpickle.citychain.ui.theme.LocalCitiesAppearance
import com.cosmicpickle.citychain.ui.theme.LocalAppTheme
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import androidx.compose.ui.graphics.Brush
import com.cosmicpickle.citychain.ui.theme.hintBulbFill

import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.ui.localization.GameStrings
import com.cosmicpickle.citychain.ui.localization.gameStrings

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.compose.ui.unit.sp
import com.cosmicpickle.citychain.domain.model.LetterRange
import com.cosmicpickle.citychain.domain.model.ActionStock
import com.cosmicpickle.citychain.domain.model.GameAction
import com.cosmicpickle.citychain.domain.model.PlayedAction
import com.cosmicpickle.citychain.session.DraftCursorRequest
import com.cosmicpickle.citychain.ui.components.CitiesTopAppBar
import com.cosmicpickle.citychain.ui.components.CitiesTopAppBarHeight
import com.cosmicpickle.citychain.ui.menu.MenuDesignTheme

internal enum class CityStatus { Capital, RegionalCenter }

internal sealed interface HistoryEntry
internal data class PlayedHistoryAction(val event: PlayedAction) : HistoryEntry

internal data class PlayedCity(
    val playedName: String,
    val letterRange: LetterRange,
    val countryName: String = "—",
    val status: CityStatus? = null,
    val population: Long? = null,
    val cityId: String? = null,
    val independentAnswer: Boolean = false,
) : HistoryEntry {
    val geoNamesUrl: String? = cityId?.takeIf { id ->
        id.all { it in '0'..'9' } && (id.toLongOrNull() ?: 0L) > 0
    }?.let { "https://www.geonames.org/$it/" }
}

internal data class GameContentState(
    val sessionId: String,
    val history: List<HistoryEntry>,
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
    val cursorRequest: DraftCursorRequest? = null,
    val awaitingAiReply: Boolean = false,
    val actionStock: ActionStock? = null,
    val availableActions: Set<GameAction> = emptySet(),
    val letterOptions: List<Char> = emptyList(),
    val temporarilyBlockedActions: Set<GameAction> = emptySet(),
    val survival: com.cosmicpickle.citychain.domain.model.SurvivalState? = null,
    val battle: com.cosmicpickle.citychain.domain.model.BattleState? = null,
)

internal fun playedText(city: PlayedCity, highlight: Color) = AnnotatedString.Builder(city.playedName).apply {
    addStyle(SpanStyle(color = highlight, textDecoration = TextDecoration.Underline), city.letterRange.startInclusive, city.letterRange.endExclusive)
}.toAnnotatedString()

/** Pure presentation: callbacks own all accepted moves, hints and logical input gates. */
@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
internal fun GameContent(
    state: GameContentState,
    onDraft: (String) -> Unit,
    onSubmit: () -> Unit,
    onHint: () -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    imeOverride: Boolean? = null,
    onHistoryFrame: ((HistoryFrame) -> Unit)? = null,
    onEditorInfo: ((Int, Int) -> Unit)? = null,
    resize: StableImeController? = null,
    resizeViewportPx: Int? = null,
    motionOverride: ImeMotion? = null,
    scoreGains: List<com.cosmicpickle.citychain.session.ScoreGainEvent> = emptyList(),
    onScoreGainFinished: (com.cosmicpickle.citychain.session.ScoreGainEvent) -> Unit = {},
    onScorePopupFrame: ((ScorePopupFrame) -> Unit)? = null,
    onCityHint: (() -> Unit)? = null,
    hintCostPoints: Int = 0,
    booster: com.cosmicpickle.citychain.domain.scoring.ScoreBooster? = null,
    boosterClock: () -> Long = System::nanoTime,
    scoreTarget: Long? = null,
    pendingGain: com.cosmicpickle.citychain.session.ScoreGainEvent? = null,
    dialogVisible: Boolean = false,
    paused: Boolean = false,
    onPauseToggle: (() -> Unit)? = null,
    onEditorPosition: ((Int, Int, Boolean) -> Unit)? = null,
    onAction: (GameAction) -> Unit = {},
    onActionLetter: (Char) -> Unit = {},
    onDismissLetters: () -> Unit = {},
    revisedLandscapeLayout: Boolean = false,
    revisedLandscapeToolbar: Boolean = false,
    urgentSeconds: Int = 10,
) {
    val strings = gameStrings()
    if (com.cosmicpickle.citychain.diagnostics.StartupProfiling.enabled) LaunchedEffect(state.sessionId) {
        withFrameNanos { }
        withFrameNanos { }
        com.cosmicpickle.citychain.diagnostics.StartupProfiling.mark("game_frame_ready")
    }
    if (com.cosmicpickle.citychain.diagnostics.StartupProfiling.enabled) LaunchedEffect(state.sessionId, state.canEdit) {
        if (state.canEdit) {
            withFrameNanos { }
            withFrameNanos { }
            com.cosmicpickle.citychain.diagnostics.StartupProfiling.mark("game_editor_frame_ready")
        }
    }
    MenuDesignTheme {
        val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        val battleStatusMetrics = if (landscape) BattleStatusMetrics.Ordinary else BattleStatusMetrics.Portrait
        val density = LocalDensity.current
        var viewportBounds by remember { mutableStateOf(Rect.Zero) }
        var inputTop by remember { mutableStateOf<Float?>(null) }
        var inputCaptionTop by remember { mutableStateOf<Float?>(null) }
        val goal = scoreTarget ?: androidx.compose.ui.res.integerResource(R.integer.victory_easy_score).toLong()
        val latest = pendingGain ?: scoreGains.lastOrNull()
        val scoreProgress = scoreBarProgress(state.score, goal, latest)
        val healthProgress = battleHealthProgress(state.battle)
        val barStyle = scoreBarStyle()
        val title = strings.text(R.string.score_bar_title)
        val scoreStyle = scoreTextStyle(MaterialTheme.typography.headlineSmall)
        val inputLabel = state.requiredLetter?.let { strings.text(R.string.city_on_letter, it) } ?: strings.text(R.string.city_name)
        val quotedLetter = state.requiredLetter?.let { strings.text(R.string.city_caption_letter, it) }
        val accessibleInputLabel = if (state.requiredLetter == "*") strings.text(R.string.action_joker_input) else inputLabel
        val palette = MaterialTheme.colorScheme
        val inputDim = controlDim(state.sessionId,
            if (state.awaitingAiReply) ControlAppearance.TemporarilyBlocked else ControlAppearance.Ready, reset = paused)
        val actionDimming = state.actionStock?.let { stock ->
            GameAction.entries.associateWith { action ->
                key(action) {
                    val target = when {
                        stock[action] == 0 -> ControlAppearance.Unavailable
                        action in state.availableActions -> ControlAppearance.Ready
                        action in state.temporarilyBlockedActions -> ControlAppearance.TemporarilyBlocked
                        else -> ControlAppearance.Unavailable
                    }
                    controlDim(state.sessionId, target, reset = paused)
                }
            }
        }.orEmpty()
        val inputColor = palette.onSurface.copy(alpha = 1f - .62f * inputDim)
        val fadedOutline = palette.onSurface.copy(alpha = .38f)
        val outlineColor = lerp(palette.outline, fadedOutline, inputDim)
        val captionColor = palette.onSurfaceVariant.copy(alpha = if (paused) .38f else inputColor.alpha)
        val fieldContainer = LocalCitiesAppearance.current.controlContainer.takeUnless { it.alpha == 0f }
            ?: MaterialTheme.colorScheme.surface
        val inputLabelStyle = MaterialTheme.typography.labelMedium
        // A wide sample letter keeps the scale stable when the required letter changes.
        val sizingLabel = strings.text(R.string.city_on_letter, "W")
        val labelMeasurer = rememberTextMeasurer(cacheSize = 64)
        val messageStyle = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 24.sp)
        val hintTargetWidth = 48.dp
        val hintFrameWidth = 40.dp
        val inputGap = 8.dp
        // The centered frame already contributes the trailing half of the touch padding.
        fun Density.hintGapPx(): Int =
            inputGap.roundToPx() - (hintTargetWidth.roundToPx() - hintFrameWidth.roundToPx()) / 2
        val cityStyle = historyCityStyle()
        val captionStyle = MaterialTheme.typography.bodyMedium
        val retryStyle = MaterialTheme.typography.labelLarge
        val rawMessage = state.hint?.let { strings.text(R.string.city_hint, it) } ?: state.message
        // More than two mandatory breaks cannot fit in three lines at any font size.
        val message = if (!landscape && rawMessage.count { it == '\n' } >= FeedbackLines)
            rawMessage.replace('\n', ' ') else rawMessage
        val retryText = strings.text(R.string.retry_action)
        fun textHeight(text: String, style: TextStyle, width: Int, at: Density) =
            labelMeasurer.measure(text, style, constraints = Constraints(maxWidth = width), density = at).size.height
        fun labelClearance(at: Density) = textHeight(inputLabel, inputLabelStyle, Constraints.Infinity, at) / 2f
        fun fieldHeight(at: Density) = with(at) {
            maxOf(OutlinedTextFieldDefaults.MinHeight.roundToPx(),
                textHeight("Город", messageStyle, Constraints.Infinity, at) + 2 * 16.dp.roundToPx())
        }
        // Reserve space for the clear action even with an empty draft so typing cannot change scale.
        fun editorFits(at: Density, width: Int): Boolean = with(at) {
            val hintWidth = if (onCityHint == null) 0 else hintTargetWidth.roundToPx() + hintGapPx()
            val editor = width - hintWidth - fieldHeight(at) - inputGap.roundToPx()
            val label = labelMeasurer.measure(sizingLabel, inputLabelStyle, softWrap = false, density = at)
            // Match CityInputCaption's outer and inner padding, allowing for pixel rounding.
            val captionWidth = label.size.width + 2 * (12.dp.roundToPx() + 4.dp.roundToPx()) + 1
            // Keep a usable text area beside the clear target and field padding.
            val side = feedbackSide(scoreStyle.lineHeight.roundToPx())
            editor >= maxOf(captionWidth, (48.dp + 48.dp + 32.dp).roundToPx()) && width - 2 * side >= 48.dp.roundToPx()
        }
        val amountText = groupedScore(state.score) + " / " + groupedScore(goal)
        fun labels(width: Int, at: Density) = labelMeasurer.barLabels(width, at, barStyle, title, amountText)
        fun heartsHeight(at: Density) = with(at) {
            if (state.survival == null) 0 else SurvivalHeartSize.roundToPx() + SurvivalHeartsGap.roundToPx()
        }
        fun statusHeight(width: Int, at: Density) = if (state.battle != null) with(at) {
            ordinaryBattleBand(state.battle, width.toDp(), battleStatusMetrics).height.roundToPx()
        }
            else labels(width, at).height + heartsHeight(at)
        fun saved(width: Int, at: Density) = if (state.battle != null) 0 else (labels(width, at).saved - heartsHeight(at)).coerceAtLeast(0)
        fun feedbackRowHeight(width: Int, at: Density, grid: Boolean, landscape: Boolean): Int = with(at) {
            val ring = feedbackRingSize(width, scoreStyle.lineHeight.roundToPx())
            val panel = if (state.actionStock != null) actionPanelGeometry(width, grid, this, revisedLandscapeLayout) else null
            val space = (width - 2 * (panel?.width ?: ring) - 2 * FeedbackGap.roundToPx()).coerceAtLeast(0)
            val status = if (state.statusMessage.isEmpty()) 0 else textHeight(state.statusMessage, messageStyle, space, at)
            val feedback = if (landscape) maxOf(48.dp.roundToPx(),
                textHeight("A\nA", messageStyle, Constraints.Infinity, at),
                textHeight(message, messageStyle, space, at))
            else labelMeasurer.feedbackHeight(messageStyle, at)
            val retry = if (state.showRetry || state.canRetry) {
                val padding = ButtonDefaults.TextButtonContentPadding
                val innerWidth = (space - (padding.calculateLeftPadding(LayoutDirection.Ltr) +
                    padding.calculateRightPadding(LayoutDirection.Ltr)).roundToPx()).coerceAtLeast(0)
                maxOf(48.dp.roundToPx(), textHeight(retryText, retryStyle, innerWidth, at) +
                    padding.calculateTopPadding().roundToPx() + padding.calculateBottomPadding().roundToPx())
            } else 0
            maxOf(panel?.height ?: ring, ring, status + feedback + retry)
        }
        fun portraitSectionHeights(width: Int, at: Density, grid: Boolean) = listOf(
            2 * historyPairHeight(labelMeasurer, cityStyle, captionStyle, at),
            statusHeight(width, at),
            feedbackRowHeight(width, at, grid, landscape = false),
            labelClearance(at).roundToInt() + fieldHeight(at),
        )
        // The opening gate has already closed the game keyboard. Further insets belong to the dialog.
        val gameIme = if (dialogVisible) false else imeOverride
        val ime = gameIme ?: (WindowInsets.ime.getBottom(density) > 0)
        val revisedLandscape = landscape && revisedLandscapeLayout
        val landscapeIme = if (!revisedLandscape || dialogVisible) ImePhase.Closed else
            (motionOverride ?: gameIme?.let { ImeMotion(if (it) 1 else 0, if (it) 1 else 0, if (it) 1 else 0) }
                ?: ImeMotion(WindowInsets.ime.getBottom(density), WindowInsets.imeAnimationSource.getBottom(density),
                    WindowInsets.imeAnimationTarget.getBottom(density))).phase
        var summaryRequested by remember(state.sessionId, revisedLandscape) { mutableStateOf(false) }
        val lastCityIndex = if (revisedLandscape) state.history.indexOfLast { it is PlayedCity } else -1
        val lastCity = state.history.getOrNull(lastCityIndex) as? PlayedCity
        val compact = summaryRequested && lastCity != null && landscapeIme != ImePhase.Closed
        val compactFeedback = compact && revisedLandscapeToolbar
        val combinedFeedback = listOf(state.statusMessage, message).filter(String::isNotEmpty).joinToString("\n")
        var feedbackOrigin by remember(state.sessionId) { mutableStateOf<Pair<String, Boolean>?>(null) }
        val announceFeedback = !revisedLandscapeToolbar ||
            feedbackOrigin?.let { (text, inToolbar) -> text != combinedFeedback || inToolbar == compactFeedback } != false
        if (revisedLandscapeToolbar) {
            LaunchedEffect(state.sessionId, combinedFeedback) {
                feedbackOrigin = combinedFeedback to compactFeedback
            }
        }
        var toolbarMessageOverflows by remember(compactFeedback, combinedFeedback) { mutableStateOf(false) }
        val landscapeKeyboard = rememberSaveable { mutableStateOf(false) }
        val inheritedKeyboard = remember(landscape) { !landscape && landscapeKeyboard.value }
        SideEffect { landscapeKeyboard.value = landscape && ime }
        val focus = remember(state.sessionId) { FocusRequester() }
        var inputFocused by remember { mutableStateOf(false) }
        var editorScrollRequest by remember(state.sessionId) { mutableIntStateOf(0) }
        var editor by rememberSaveable(state.sessionId, stateSaver = TextFieldValue.Saver) {
            mutableStateOf(TextFieldValue(state.draft))
        }
        var consumedCursorRequest by rememberSaveable(state.sessionId) { mutableLongStateOf(-1L) }
        val request = state.cursorRequest
        val newRequest = request != null && request.id != consumedCursorRequest
        val fieldValue = if (newRequest && request.sessionId == state.sessionId && request.text == state.draft)
            TextFieldValue(state.draft, TextRange(request.start, request.end))
        else editor.copy(text = state.draft)
        SideEffect {
            if (editor != fieldValue) editor = fieldValue
            if (newRequest) consumedCursorRequest = request.id
        }
        fun retainFocus() { if (ime) focus.requestFocus() }
        val keyboard = LocalSoftwareKeyboardController.current
        val focusManager = LocalFocusManager.current
        LaunchedEffect(paused, request?.id) {
            if (paused) {
                keyboard?.hide()
                focusManager.clearFocus(force = true)
            } else if (newRequest && request.openIme && state.canEdit) {
                focus.requestFocus()
                keyboard?.show()
            }
        }
        LaunchedEffect(fieldValue.selection, ime, paused) {
            if (!paused) onEditorPosition?.invoke(fieldValue.selection.start, fieldValue.selection.end, ime)
        }
        val pausedLabel = strings.text(R.string.game_paused)
        val letterChoiceActive = state.letterOptions.isNotEmpty() && !paused
        val dimmed = if (paused) Modifier.alpha(.75f) else Modifier
        val pausedBody = if (paused) Modifier
            .focusProperties { onEnter = { cancelFocusChange() } }.focusGroup()
            .clearAndSetSemantics { contentDescription = pausedLabel }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            } else Modifier
        fun submit() { if (state.canSubmit && !letterChoiceActive) { retainFocus(); onSubmit() } }
        fun applyHint() {
            retainFocus()
            onHint()
            if (compactFeedback) editorScrollRequest++
        }
        val expandedToolbarHeight = if (compactFeedback && state.battle != null) BattleToolbarHeight else if (compactFeedback) LandscapeFeedbackToolbarHeight +
            if (state.survival != null) SurvivalToolbarExtraHeight else 0.dp else CitiesTopAppBarHeight
        val destruction = if (state.battle != null) {
            val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
            val configuration = LocalConfiguration.current
            val keyboardVisible = WindowInsets.ime.getBottom(density) > 0
            remember(state.sessionId, configuration, compact, keyboardVisible, lifecycle) {
                ShieldDestruction(state.battle.removed)
            }.takeIf { lifecycle.isAtLeast(Lifecycle.State.STARTED) }?.also { effect ->
                SideEffect { effect.applyRemoval(state.battle.removed) }
            }
        } else null
        ShieldDestructionHost(destruction, modifier.fillMaxSize().citiesScreenBackground()
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))) {
            CitiesTopAppBar(strings.text(R.string.game_title), onBack = onBack, paused = paused, onPauseToggle = onPauseToggle,
                titleContent = if (compact && state.battle != null && state.survival != null) {
                    {
                        CompactBattleSummary(lastCity, state.history.lastOrNull() as? PlayedHistoryAction, state.battle,
                            state.survival, state.score, { healthProgress.value }, combinedFeedback,
                            if (state.hint != null && state.canEdit) ::applyHint else null, announceFeedback,
                            booster, boosterClock, urgentSeconds, { toolbarMessageOverflows = it })
                    }
                } else if (compact) {
                    {
                        LandscapeSummary(lastCity, state.score, goal, scoreProgress,
                            action = if (compactFeedback) state.history.lastOrNull() as? PlayedHistoryAction else null,
                            feedback = combinedFeedback.takeIf { compactFeedback },
                            announceFeedback = announceFeedback,
                            survival = state.survival, booster = booster, clock = boosterClock, urgentSeconds = urgentSeconds,
                            applyHint = if (compactFeedback && state.hint != null && state.canEdit) ::applyHint else null,
                            onFeedbackOverflow = { toolbarMessageOverflows = it })
                    }
                } else state.battle?.let { battle -> { BattleAttackTitle(battle, Modifier.fillMaxWidth()) } },
                expandedHeight = expandedToolbarHeight)
            GameViewport(Modifier.weight(1f).then(pausedBody), dialogVisible, { viewportBounds = it }) { shortSide, fullHeight ->
                val viewport = resizeViewportPx?.coerceIn(1, constraints.maxHeight) ?: constraints.maxHeight
                val ordinaryViewport = viewport + if (compactFeedback) with(density) {
                    expandedToolbarHeight.roundToPx() - CitiesTopAppBarHeight.roundToPx()
                } else 0
                val controller = resize ?: remember { StableImeController(com.cosmicpickle.citychain.data.settings.MemoryImeLayoutCache()) }
                val bodyPadding = if (state.actionStock != null && maxWidth < 400.dp) 20.dp else 28.dp
                val preferActionGrid = maxHeight >= 340.dp
                val language = strings.language
                val referenceWidth = remember(language, cityStyle, captionStyle, labelMeasurer, density) {
                    labelMeasurer.portraitReferenceWidth(language, cityStyle, captionStyle, density)
                }
                val ordinaryWidth = with(density) {
                    (constraints.maxWidth - 2 * bodyPadding.roundToPx() - 16.dp.roundToPx()).coerceAtLeast(0)
                }
                val historyWidth = landscapeHistoryWidth(ordinaryWidth, revised = true)
                var stableHeight by remember(state.sessionId, historyWidth) { mutableIntStateOf(ordinaryViewport) }
                if (revisedLandscape && (landscapeIme == ImePhase.Closed || landscapeIme == ImePhase.Opened)) {
                    SideEffect { stableHeight = ordinaryViewport }
                }
                val historyDensity = if (revisedLandscape && historyWidth > referenceWidth) {
                    val available = with(density) {
                        stableHeight - fieldHeight(this) - labelClearance(this).roundToInt() - 3 * 8.dp.roundToPx()
                    }
                    val fitted = fittingContentWidth(historyWidth, referenceWidth, null) { candidate ->
                        val at = Density(density.density * (historyWidth.toFloat() / candidate), density.fontScale)
                        2 * historyPairHeight(labelMeasurer, cityStyle, captionStyle, at) <= available &&
                            labelMeasurer.portraitReferenceWidth(language, cityStyle, captionStyle, at) <= historyWidth
                    }
                    Density(density.density * (historyWidth.toFloat() / fitted), density.fontScale)
                } else density
                val sections: @Composable () -> Unit = {
                        val sectionDensity = LocalDensity.current
                        val labelHalfHeight = with(sectionDensity) { labelClearance(this).toDp() }
                        val inputFrameHeight = with(sectionDensity) { fieldHeight(this).toDp() }
                        if (revisedLandscape) {
                            CompositionLocalProvider(LocalDensity provides historyDensity) {
                                PositionedCityHistory(state.sessionId, state.history, dimmed, onFrame = onHistoryFrame)
                            }
                        } else {
                            PositionedCityHistory(state.sessionId, state.history, dimmed,
                                fadeTop = state.survival != null && !landscape,
                                topCut = { controller.historyFadeCut }, onFrame = onHistoryFrame)
                        }
                        if (compact) Spacer(Modifier) else if (state.battle != null && state.survival != null) {
                            BattleStatus(state.battle, state.survival, state.score, { healthProgress.value }, dimmed,
                                portrait = !landscape, metrics = battleStatusMetrics)
                        } else Column(Modifier.fillMaxWidth()) {
                            ScoreBar(state.score, goal, scoreProgress, dimmed, ::labels)
                            state.survival?.let {
                                Spacer(Modifier.height(SurvivalHeartsGap))
                                SurvivalHearts(it, dimmed)
                            }
                        }
                        val feedback: @Composable () -> Unit = {
                            Column(Modifier.fillMaxWidth().testTag("game-feedback"), horizontalAlignment = Alignment.CenterHorizontally) {
                                if (compactFeedback) {
                                    if (toolbarMessageOverflows) {
                                        Text(combinedFeedback, Modifier.fillMaxWidth().clearAndSetSemantics {},
                                            style = messageStyle, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center)
                                    }
                                } else {
                                    val announcement = if (announceFeedback) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier
                                    if (state.statusMessage.isNotEmpty()) Text(state.statusMessage, announcement, style = messageStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                                    val hint = state.hint
                                    val hintAction = if (hint == null) Modifier else Modifier.clickable(
                                        enabled = state.canEdit, onClickLabel = strings.text(R.string.apply_hint), onClick = ::applyHint
                                    )
                                    val target = Modifier.fillMaxWidth()
                                        .testTag(if (hint == null) "game-message" else "game-hint")
                                        .then(announcement)
                                        .then(hintAction)
                                    val color = if (paused) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                    if (!landscape) {
                                        val height = labelMeasurer.feedbackHeight(messageStyle, sectionDensity)
                                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                                            val width = constraints.maxWidth
                                            val style = remember(message, messageStyle, width, height, sectionDensity, labelMeasurer) {
                                                labelMeasurer.fitFeedback(message, messageStyle, width, height, sectionDensity)
                                            }
                                            Text(message, target.height(with(sectionDensity) { height.toDp() })
                                                .wrapContentHeight(Alignment.CenterVertically),
                                                style = style, color = color, textAlign = TextAlign.Center, maxLines = FeedbackLines)
                                        }
                                    } else {
                                        val twoLines = labelMeasurer.measure("A\nA", messageStyle, density = sectionDensity).size.height
                                        Text(message, target.heightIn(min = maxOf(48.dp, with(sectionDensity) { twoLines.toDp() }))
                                            .wrapContentHeight(Alignment.CenterVertically),
                                            style = messageStyle, color = color, textAlign = TextAlign.Center)
                                    }
                                }
                                if (state.showRetry || state.canRetry) TextButton(onClick = onRetry, enabled = state.canRetry, modifier = Modifier.heightIn(min = 48.dp)) { Text(retryText) }
                            }
                        }
                        ChainFeedbackRow(state.history.count { it is PlayedCity }, scoreStyle,
                            booster.takeUnless { compact && state.survival != null }, boosterClock, dimmed,
                            state.actionStock, state.availableActions, preferActionGrid, state.sessionId, onAction,
                            actionDimming, fixedActionGrid = revisedLandscapeLayout, urgentSeconds = urgentSeconds, feedback = feedback)
                        Row(Modifier.fillMaxWidth().testTag("game-input-row"),
                            verticalAlignment = Alignment.Top) {
                          if (onCityHint != null) {
                              val description = strings.text(R.string.city_hint_cost, hintCostPoints)
                              val appearance = LocalCitiesAppearance.current
                              Box(dimmed.padding(top = labelHalfHeight)
                                  .width(hintTargetWidth).height(inputFrameHeight)
                                  .testTag("city-hint").semantics { contentDescription = description }
                                  .clickable(enabled = state.canSubmit, role = Role.Button, onClick = onCityHint),
                                  contentAlignment = Alignment.Center) {
                                  Box(Modifier.width(hintFrameWidth).fillMaxHeight()
                                      .background(appearance.controlContainer, appearance.actionShape)
                                      .border(OutlinedTextFieldDefaults.FocusedBorderThickness, inputColor, appearance.actionShape)
                                      .testTag("city-hint-frame"), contentAlignment = Alignment.Center) {
                                      // Fade the composite once so the overlapping fill and outline dim together.
                                      Box(Modifier.size(36.dp).alpha(inputColor.alpha)) {
                                          Icon(painterResource(R.drawable.ic_hint_bulb_fill), null,
                                              Modifier.matchParentSize(), tint = hintBulbFill(LocalAppTheme.current))
                                          Icon(painterResource(R.drawable.ic_hint_bulb), null,
                                              Modifier.matchParentSize(), tint = MaterialTheme.colorScheme.onSurface)
                                      }
                                  }
                              }
                              Spacer(Modifier.width(with(sectionDensity) { hintGapPx().toDp() }))
                          }
                          CityKeyboardPolicy(true, onEditorInfo, canEdit = state.canEdit) {
                            Box(Modifier.weight(1f)) {
                              OutlinedTextField(fieldValue, { value -> if (state.canEdit) {
                                  editor = value
                                  if (value.text != state.draft) onDraft(value.text)
                              } },
                                Modifier.fillMaxWidth().padding(top = labelHalfHeight).height(inputFrameHeight)
                                    .onGloballyPositioned { inputTop = it.positionInRoot().y }
                                    .focusRequester(focus).onFocusChanged { inputFocused = it.isFocused }
                                    .testTag("city-input").semantics {
                                        if (!state.canEdit) disabled()
                                        contentDescription = accessibleInputLabel
                                        stateDescription = if (state.canEdit) strings.text(R.string.editing_city) else strings.text(R.string.editing_city_unavailable)
                                    },
                                textStyle = messageStyle,
                                enabled = !paused,
                                singleLine = true, shape = LocalCitiesAppearance.current.inputShape,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done,
                                    autoCorrectEnabled = false),
                                keyboardActions = KeyboardActions(onDone = { submit() }),
                                trailingIcon = { if (state.draft.isNotEmpty()) IconButton(onClick = { if (state.canEdit) { retainFocus(); onDraft("") } }, enabled = state.canEdit,
                                    colors = IconButtonDefaults.iconButtonColors().let { colors ->
                                        val color = lerp(colors.contentColor, colors.disabledContentColor, inputDim)
                                        colors.copy(contentColor = color, disabledContentColor = if (paused) colors.disabledContentColor else color)
                                    },
                                    modifier = Modifier.size(48.dp).semantics { contentDescription = strings.text(R.string.clear_city) }) { Text("×", style = MaterialTheme.typography.headlineSmall) } },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = fieldContainer,
                                    unfocusedContainerColor = fieldContainer,
                                    disabledContainerColor = fieldContainer,
                                    focusedTextColor = inputColor, unfocusedTextColor = inputColor,
                                    focusedBorderColor = lerp(palette.primary, fadedOutline, inputDim),
                                    unfocusedBorderColor = outlineColor))
                              // A fixed caption masks only its section of the outline. It never
                              // changes position with focus, text or IME; the editor owns its accessible name.
                              CityInputCaption(inputLabel, quotedLetter, state.requiredLetter,
                                  Modifier.align(Alignment.TopStart).then(
                                      if (state.actionStock != null) Modifier.onGloballyPositioned {
                                          inputCaptionTop = it.positionInRoot().y
                                      } else Modifier
                                  ), color = captionColor)
                            }
                          }
                          Spacer(Modifier.width(inputGap))
                          Box(dimmed.padding(top = labelHalfHeight)) {
                            val shape = LocalCitiesAppearance.current.actionShape
                            val gradient = LocalAppTheme.current == AppThemeMode.Notebook
                            val background = if (gradient) {
                                val brush = remember { Brush.verticalGradient(listOf(Color(0xFF487EA9), Color(0xFF173E68))) }
                                Modifier.clip(shape).drawWithContent {
                                    drawRect(brush, alpha = 1f - inputDim)
                                    drawContent()
                                }
                            } else Modifier
                            FilledIconButton(onClick = { submit() }, enabled = state.canSubmit, shape = shape,
                                colors = IconButtonDefaults.filledIconButtonColors().let { colors ->
                                    val activeColor = if (gradient) Color.Transparent else colors.containerColor
                                    val color = lerp(activeColor, colors.disabledContainerColor, inputDim)
                                    colors.copy(containerColor = color, disabledContainerColor = color)
                                },
                                modifier = Modifier.size(inputFrameHeight).then(background).testTag("city-submit").semantics { contentDescription = strings.text(R.string.submit_city) }) {
                                val color = lerp(palette.onPrimary, fadedOutline, inputDim)
                                Canvas(Modifier.size(20.dp)) {
                                    drawPath(Path().apply { moveTo(size.width * .2f, 0f); lineTo(size.width, size.height / 2); lineTo(size.width * .2f, size.height); close() }, color)
                                }
                            }
                          }
                        }
                }
                val bodyModifier = Modifier.fillMaxWidth().padding(horizontal = bodyPadding)
                val motion = motionOverride ?: gameIme?.let { ImeMotion(if (it) 1 else 0, if (it) 1 else 0, if (it) 1 else 0) }
                if (landscape) {
                    LandscapeGameLayout(viewport, ime, inputFocused, bodyModifier, ::saved,
                        revised = revisedLandscape, imePhase = landscapeIme, compact = compact,
                        editorScrollRequest = editorScrollRequest,
                        ordinaryScoreHeight = { statusHeight(it, density) },
                        ordinaryViewport = ordinaryViewport,
                        requiresFullStatus = state.battle != null,
                        ordinaryFeedbackHeight = if (compactFeedback) {
                            { feedbackRowHeight(it, density, preferActionGrid, landscape = true) }
                        } else null,
                        tail = if (lastCity != null && landscapeIme != ImePhase.Closed) {
                            {
                                CompositionLocalProvider(LocalDensity provides historyDensity) {
                                    HistoryCityPair(lastCityIndex, lastCity, cityStyle,
                                        { HistoryFrame(null, 0, emptyList()) }, tagged = false)
                                    Column {
                                        for (entry in state.history.drop(lastCityIndex + 1)) {
                                            if (entry is PlayedHistoryAction) {
                                                ActionHistoryRow(0, entry.event, tagged = false)
                                            }
                                        }
                                    }
                                }
                            }
                        } else null,
                        onCompact = { summaryRequested = it }, content = sections)
                } else {
                    StableImeLayout(controller, viewport, bodyModifier, motion, referenceWidth,
                        { width, density -> portraitSectionHeights(width, density, preferActionGrid) },
                        rotationHeight = fullHeight.takeIf { inheritedKeyboard },
                        fitsReference = { scale, width ->
                            val at = Density(density.density * scale, density.fontScale)
                            editorFits(at, width) &&
                                labelMeasurer.portraitReferenceWidth(language, cityStyle, captionStyle, at) <= width
                        },
                        saved = ::saved, fadeHistoryUnderHeader = state.survival != null,
                        content = sections)
                }
                ScoreGainOverlay(scoreGains, { inputTop?.minus(viewportBounds.top) },
                    onScoreGainFinished, Modifier.matchParentSize().then(dimmed), shortSide, onScorePopupFrame)
                ActionLetterDialog(state.letterOptions.takeIf { letterChoiceActive }.orEmpty(), maxWidth, maxHeight, ime,
                    captionTop = with(density) { inputCaptionTop?.minus(viewportBounds.top)?.toDp() },
                    canRestoreIme = state.canEdit, paused = paused,
                    onHideIme = { keyboard?.hide() },
                    onRestoreIme = { focus.requestFocus(); keyboard?.show() },
                    onLetter = onActionLetter, onDismiss = onDismissLetters)
            }
        }
    }
}

// Measure below the app bar before consuming IME insets. Only the inner viewport shrinks.
@Composable
private fun GameViewport(
    modifier: Modifier,
    dialogVisible: Boolean,
    onBounds: (Rect) -> Unit,
    content: @Composable BoxWithConstraintsScope.(Dp, Int) -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val shortSide = minOf(maxWidth, maxHeight)
        val fullHeight = constraints.maxHeight
        val viewport = Modifier.fillMaxSize().let { if (dialogVisible) it else it.imePadding() }
        BoxWithConstraints(viewport.testTag("game-viewport")
            .onGloballyPositioned { onBounds(it.boundsInRoot()) }) {
            content(shortSide, fullHeight)
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun GameReadyPreview() {
    GameContent(GameContentState("preview", listOf(PlayedCity("Волгоград", LetterRange(8, 9), "Россия"), PlayedCity("Днепр", LetterRange(4, 5), "Украина")), 1000, requiredLetter = "р", message = "Молодец!"), {}, {}, {}, {}, {})
}

@Preview(showBackground = true, fontScale = 2f)
@Composable
private fun GameLargePreview() {
    GameContent(GameContentState("preview", emptyList(), Long.MAX_VALUE, hint = "Петропавловск-Камчатский"), {}, {}, {}, {}, {})
}
