package com.cosmicpickle.citychain.ui.scores

import com.cosmicpickle.citychain.ui.theme.citiesScreenBackground
import com.cosmicpickle.citychain.ui.theme.LocalCitiesAppearance

import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.ui.localization.gameStrings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.cosmicpickle.citychain.data.scores.HighScore
import com.cosmicpickle.citychain.ui.components.CitiesTopAppBar

internal sealed interface HighScoresUiState {
    data object Loading : HighScoresUiState
    data object Error : HighScoresUiState
    data class Ready(val rows: List<HighScore>) : HighScoresUiState
}

/** Receives an already ordered snapshot; it never ranks, truncates or writes records. */
@Composable
internal fun HighScoresContent(
    state: HighScoresUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    personal: HighScoresUiState = HighScoresUiState.Ready(emptyList()),
    onRetryPersonal: () -> Unit = {},
    statistics: com.cosmicpickle.citychain.data.statistics.ChainStatistics? = null,
    onClear: (() -> Unit)? = null,
    resetting: Boolean = false,
    retainedStatistics: StatisticsReads? = null,
) {
    val strings = gameStrings()
    val confirm = rememberSaveable { mutableStateOf(false) }
    if (confirm.value && onClear != null && !resetting) {
        ConfirmAchievementReset(onDismiss = { confirm.value = false }) {
            confirm.value = false
            onClear()
        }
    }
    Scaffold(
        modifier = modifier.fillMaxSize().citiesScreenBackground().safeDrawingPadding(),
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = { CitiesTopAppBar(strings.text(R.string.scores), onBack = onBack,
            onClear = if (onClear == null) null else ({ confirm.value = true })) },
    ) { padding ->
        val titles = listOf(
            strings.text(R.string.scores_statistics),
            strings.text(R.string.scores_personal),
            strings.text(R.string.scores_overall),
        )
        val pager = rememberPagerState { titles.size }
        if (resetting) return@Scaffold
        val listState = rememberLazyListState()
        val personalListState = rememberLazyListState()
        // Start at the newest game once the viewport is measured. Keep the offset across page disposal.
        val chartPosition = rememberSaveable { mutableFloatStateOf(Float.MAX_VALUE) }
        val scope = rememberCoroutineScope()
        val assets = LocalContext.current.applicationContext.assets
        val reads = retainedStatistics ?: remember(scope, statistics, assets) {
            StatisticsReads(scope, statistics) { CountryGeometry.load(assets) }
        }
        Column(Modifier.fillMaxSize().padding(padding)) {
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth().testTag("scores-pager")) { page ->
                Column(Modifier.fillMaxSize()) {
                    Text(
                        titles[page],
                        modifier = Modifier.fillMaxWidth().testTag("scores-title-$page").padding(vertical = 8.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center,
                    )
                    when (page) {
                        0 -> StatisticsPage(reads, chartPosition)
                        1 -> ScorePage(personal, personalListState, onRetryPersonal, "personal-")
                        2 -> ScorePage(state, listState, onRetry, "")
                    }
                }
            }
            Row(Modifier.align(Alignment.CenterHorizontally).selectableGroup()) {
                titles.forEachIndexed { index, title ->
                    val selected = pager.currentPage == index
                    val label = strings.text(R.string.scores_page, title, index + 1, titles.size)
                    Box(
                        Modifier.size(48.dp).testTag("scores-page-$index")
                            .selectable(selected, role = Role.Tab) {
                                scope.launch { pager.animateScrollToPage(index) }
                            }
                            .semantics { contentDescription = label },
                        contentAlignment = Alignment.Center,
                    ) {
                        val color = MaterialTheme.colorScheme.onSurface
                        Box(
                            Modifier.size(10.dp).then(
                                if (selected) Modifier.background(color, CircleShape)
                                else Modifier.border(2.dp, color, CircleShape)
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScorePage(state: HighScoresUiState, listState: LazyListState, onRetry: () -> Unit, tagPrefix: String) {
    val strings = gameStrings()
    when (state) {
        is HighScoresUiState.Ready -> ScoreList(state.rows, listState, tagPrefix, Modifier.fillMaxSize())
        else -> Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (state == HighScoresUiState.Loading) {
                Text(strings.text(R.string.loading_scores), style = MaterialTheme.typography.bodyMedium)
            } else {
                Text(strings.text(R.string.read_scores_failed), style = MaterialTheme.typography.bodyMedium)
                Button(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp), shape = LocalCitiesAppearance.current.actionShape) {
                    Text(strings.text(R.string.retry_scores), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun ScoreList(rows: List<HighScore>, listState: LazyListState, tagPrefix: String, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val valueStyle = MaterialTheme.typography.titleMedium
    val placeStyle = MaterialTheme.typography.bodyMedium
    val gap = 12.dp
    val placePx = rows.indices.maxOfOrNull { measurer.measure("${it + 1}.", placeStyle).size.width } ?: 0
    val reservePx = measurer.measure("ММ…", valueStyle).size.width
    val scoresPx = rows.map { measurer.measure(it.score.toString(), valueStyle).size.width }
    BoxWithConstraints(modifier.padding(horizontal = 28.dp)) {
        val budgetPx = constraints.maxWidth - placePx - reservePx - 2 * with(density) { gap.roundToPx() }
        val columnPx = inlineScoreWidth(scoresPx, budgetPx)
        val placeWidth = with(density) { placePx.toDp() }
        val scoreWidth = with(density) { columnPx.toDp() }
        LazyColumn(Modifier.fillMaxSize().testTag("${tagPrefix}scores-list"), state = listState) {
            // Position identifies a row in this snapshot: duplicate name/score pairs are valid.
            itemsIndexed(rows) { index, score ->
                val inline = scoresPx[index] <= columnPx
                val tag = "${tagPrefix}score"
                val scoreTag = Modifier.testTag("$tag-value-$index")
                Column(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("$tag-$index")
                        .semantics(mergeDescendants = true) {}.padding(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("${index + 1}.", style = placeStyle, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(placeWidth).testTag("$tag-place-$index"))
                        Spacer(Modifier.width(gap))
                        Text(score.playerName, style = valueStyle, maxLines = 1, softWrap = false,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.clipToBounds().weight(1f).testTag("$tag-name-$index"))
                        if (inline) {
                            Spacer(Modifier.width(gap))
                            Text(score.score.toString(), style = valueStyle, textAlign = TextAlign.End,
                                modifier = scoreTag.width(scoreWidth))
                        }
                    }
                    if (!inline) {
                        Text(score.score.toString(), style = valueStyle, textAlign = TextAlign.End,
                            modifier = scoreTag.fillMaxWidth())
                    }
                }
            }
        }
    }
}

// Only scores that fit beside a readable name participate in the shared column.
internal fun inlineScoreWidth(widths: List<Int>, budget: Int): Int =
    widths.maxOfOrNull { if (it <= budget) it else 0 } ?: 0
