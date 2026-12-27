package com.cosmicpickle.citychain.ui.menu

import com.cosmicpickle.citychain.ui.theme.citiesScreenBackground
import com.cosmicpickle.citychain.ui.theme.LocalCitiesAppearance
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color

import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.ui.localization.GameStrings
import com.cosmicpickle.citychain.ui.localization.gameStrings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import android.content.res.Configuration
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import kotlin.math.roundToInt
import com.cosmicpickle.citychain.ui.components.CitiesTopAppBar
import com.cosmicpickle.citychain.ui.components.shortenWithDots

internal enum class MenuRetry { ReadSettings, WriteSettings, Start }
internal data class MenuNotice(val text: String, val retry: MenuRetry? = null, val retryLabel: String? = null, val retryEnabled: Boolean = true)

/** Presentation only. The production adapter and debug host own state. */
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
    onRetry: (MenuRetry) -> Unit,
    modifier: Modifier = Modifier,
    notices: List<MenuNotice> = emptyList(),
    languageDisplay: String? = null,
    canPreviousLanguage: Boolean = false,
    canNextLanguage: Boolean = false,
    onPreviousLanguage: () -> Unit = {},
    onNextLanguage: () -> Unit = {},
    onAbout: () -> Unit = {},
    canOpenAbout: Boolean = canOpenScores,
    onResumeGame: (() -> Unit)? = null,
    continueSubtitle: String? = null,
    confirmReplacement: Boolean = false,
    onCancelReplacement: () -> Unit = {},
    onReplaceGame: () -> Unit = {},
    resultsTitle: String? = null,
    resultsContent: (@Composable (Dp) -> Unit)? = null,
    resultsThemeToggle: (() -> Unit)? = null,
) {
    val strings = gameStrings()
    if (confirmReplacement) {
        com.cosmicpickle.citychain.ui.completion.GamePromptDialog("replace-game", onCancelReplacement) {
            com.cosmicpickle.citychain.ui.completion.GameDialogTitle(strings.text(R.string.replace_game_prompt))
            com.cosmicpickle.citychain.ui.completion.DialogAction(strings.text(R.string.new_game), true, onReplaceGame, "replace-yes")
            com.cosmicpickle.citychain.ui.completion.DialogAction(strings.text(R.string.cancel), true, onCancelReplacement, "replace-no", secondary = true)
        }
    }
    val horizontalSelectors = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Scaffold(
        modifier = modifier.fillMaxSize().citiesScreenBackground().safeDrawingPadding(),
        containerColor = Color.Transparent,
        topBar = {
            CitiesTopAppBar(resultsTitle ?: strings.text(R.string.game_title),
                onToggleTheme = resultsThemeToggle ?: com.cosmicpickle.citychain.ui.theme.LocalThemeToggle.current)
        },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val availableHeight = maxHeight
            val choices: @Composable () -> Unit = {
                    Column {
                        if (onResumeGame != null) {
                            MenuAction(strings.text(R.string.continue_saved_game), canStart, true, onResumeGame, Modifier.testTag("menu-continue"), subtitle = continueSubtitle)
                            Spacer(Modifier.height(MenuDimensions.gap))
                        }
                        MenuAction(strings.text(R.string.new_game),
                            canStart, onResumeGame == null, onStart, Modifier.testTag("menu-start"))
                        Spacer(Modifier.height(MenuDimensions.gap))
                        val difficultySelector: @Composable (Modifier) -> Unit = { selectorModifier ->
                            MenuArrowSelector(strings.text(R.string.difficulty), difficulty, canPrevious, canNext, onPrevious, onNext,
                                strings.text(R.string.previous_difficulty), strings.text(R.string.next_difficulty), selectorModifier.testTag("menu-difficulty"), horizontalSelectors)
                        }
                        val languageSelector: @Composable (Modifier) -> Unit = { selectorModifier ->
                            MenuArrowSelector(strings.text(R.string.language), languageDisplay ?: strings.text(R.string.language_russian), canPreviousLanguage, canNextLanguage, onPreviousLanguage, onNextLanguage,
                                strings.text(R.string.previous_language), strings.text(R.string.next_language), selectorModifier.testTag("menu-language"), horizontalSelectors)
                        }
                        if (horizontalSelectors) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MenuDimensions.gap)) {
                                difficultySelector(Modifier.weight(1f))
                                languageSelector(Modifier.weight(1f))
                            }
                        } else {
                            difficultySelector(Modifier)
                            Spacer(Modifier.height(MenuDimensions.gap))
                            languageSelector(Modifier)
                        }
                        Spacer(Modifier.height(MenuDimensions.scoresGap))
                        if (horizontalSelectors) {
                            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(MenuDimensions.gap)) {
                                MenuAction(strings.text(R.string.scores), canOpenScores, false, onScores,
                                    Modifier.weight(1f).fillMaxHeight().testTag("menu-scores"))
                                MenuAction(strings.text(R.string.about), canOpenAbout, false, onAbout,
                                    Modifier.weight(1f).fillMaxHeight().testTag("menu-about"))
                            }
                        } else {
                            MenuAction(strings.text(R.string.scores), canOpenScores, false, onScores, Modifier.testTag("menu-scores"))
                            Spacer(Modifier.height(MenuDimensions.gap))
                            MenuAction(strings.text(R.string.about), canOpenAbout, false, onAbout, Modifier.testTag("menu-about"))
                        }
                    }
            }
            if (resultsContent != null) {
                SubcomposeLayout(Modifier.fillMaxSize()) { constraints ->
                    val contentWidth = (constraints.maxWidth - 2 * MenuDimensions.horizontalPadding.roundToPx()).coerceAtLeast(0)
                    val group = subcompose("menu-choices", choices).single().measure(
                        androidx.compose.ui.unit.Constraints(maxWidth = contentWidth))
                    val scoreCenter = (mainMenuGroupTop(constraints.maxHeight, group.height, 24.dp.roundToPx()) / 2f)
                        .roundToInt().toDp()
                    val results = subcompose("results") { resultsContent(scoreCenter) }.single().measure(constraints)
                    layout(constraints.maxWidth, constraints.maxHeight) { results.placeRelative(0, 0) }
                }
            } else {
                // Measure the approved group independently: errors must not recenter its controls.
                Layout(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).testTag("menu-scroll")
                        .heightIn(min = availableHeight).padding(horizontal = MenuDimensions.horizontalPadding),
                    content = {
                        choices()
                        Column {
                        notices.forEach { notice ->
                            Spacer(Modifier.height(12.dp))
                            Text(notice.text, style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                            notice.retry?.let { retry ->
                                TextButton(onClick = { onRetry(retry) }, enabled = notice.retryEnabled, modifier = Modifier.heightIn(min = 48.dp)) {
                                    Text(notice.retryLabel ?: strings.text(R.string.retry))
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
                    val top = mainMenuGroupTop(constraints.minHeight, group.height, verticalPadding)
                    val height = constraints.constrainHeight(top + group.height + messages.height + verticalPadding)
                    layout(constraints.maxWidth, height) {
                        group.placeRelative(0, top)
                        messages.placeRelative(0, top + group.height)
                    }
                }
            }
        }
    }
}

private fun mainMenuGroupTop(availableHeight: Int, groupHeight: Int, minimum: Int): Int =
    maxOf(minimum, ((availableHeight - groupHeight) / 2f).roundToInt())

@Composable
private fun MenuAction(text: String, enabled: Boolean, filled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, subtitle: String? = null) {
    val colors = if (filled) ButtonDefaults.buttonColors() else ButtonDefaults.outlinedButtonColors(containerColor = LocalCitiesAppearance.current.controlContainer, contentColor = MaterialTheme.colorScheme.onSurface)
    Button(onClick, modifier.fillMaxWidth().heightIn(min = MenuDimensions.actionHeight), enabled = enabled,
        shape = LocalCitiesAppearance.current.actionShape, colors = colors,
        border = if (filled) null else BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
        contentPadding = PaddingValues(horizontal = if (subtitle == null) 12.dp else 0.dp, vertical = 12.dp)) {
        if (subtitle == null) {
            Text(text, style = MaterialTheme.typography.headlineSmall)
        } else {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(text, Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.headlineSmall)
                Text(subtitle, Modifier.fillMaxWidth(0.8f), style = MaterialTheme.typography.bodyMedium,
                    color = if (enabled) LocalContentColor.current.copy(alpha = 0.78f) else LocalContentColor.current,
                    textAlign = TextAlign.Center, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun MenuArrowSelector(
    label: String, value: String, previous: Boolean, next: Boolean,
    onPrevious: () -> Unit, onNext: () -> Unit,
    previousDescription: String, nextDescription: String,
    modifier: Modifier = Modifier,
    singleLineValue: Boolean = false,
) {
    Row(modifier.fillMaxWidth().heightIn(min = MenuDimensions.selectorHeight)
        .background(LocalCitiesAppearance.current.controlContainer, LocalCitiesAppearance.current.selectorShape)
        .border(1.5.dp, MaterialTheme.colorScheme.outline, LocalCitiesAppearance.current.selectorShape).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        MenuArrow(false, previous, previousDescription, onPrevious)
        Column(Modifier.weight(1f).padding(vertical = 9.dp).semantics(mergeDescendants = true) {
            stateDescription = value
        }, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (singleLineValue) MenuOptionValue(value, Modifier.testTag("menu-value-$label"))
            else Text(value, style = MaterialTheme.typography.titleMedium)
        }
        MenuArrow(true, next, nextDescription, onNext)
    }
}

@Composable
private fun MenuOptionValue(value: String, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.titleMedium.copy(textAlign = TextAlign.Center)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = constraints.maxWidth
        val display = remember(value, width, style, density, direction, measurer) {
            shortenWithDots(value) { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width <= width }
        }
        Text(display, modifier.fillMaxWidth().semantics { text = AnnotatedString(value) },
            style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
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
