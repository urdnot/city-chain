package com.example.citygame.ui.scores

import com.example.citygame.ui.theme.citiesScreenBackground
import com.example.citygame.ui.theme.LocalCitiesAppearance

import com.example.citygame.R
import com.example.citygame.ui.localization.gameStrings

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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.citygame.data.scores.HighScore
import com.example.citygame.ui.components.CitiesTopAppBar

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
) {
    val strings = gameStrings()
    Scaffold(
        modifier = modifier.fillMaxSize().citiesScreenBackground().safeDrawingPadding(),
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = { CitiesTopAppBar(strings.text(R.string.scores), onBack = onBack) },
    ) { padding ->
        val titles = listOf(strings.text(R.string.scores_overall), strings.text(R.string.scores_personal))
        val pager = rememberPagerState { titles.size }
        val listState = rememberLazyListState()
        val scope = rememberCoroutineScope()
        Column(Modifier.fillMaxSize().padding(padding)) {
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth().testTag("scores-pager")) { page ->
                Column(Modifier.fillMaxSize()) {
                    Text(
                        titles[page],
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center,
                    )
                    if (page == 0) OverallScores(state, listState, onRetry)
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
private fun OverallScores(state: HighScoresUiState, listState: LazyListState, onRetry: () -> Unit) {
    val strings = gameStrings()
    when (state) {
        is HighScoresUiState.Ready -> ScoreList(state.rows, listState, Modifier.fillMaxSize())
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
private fun ScoreList(rows: List<HighScore>, listState: LazyListState, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val valueStyle = MaterialTheme.typography.titleMedium
    val placeStyle = MaterialTheme.typography.bodyMedium
    // Shared widths preserve the same column edges even for differently sized values.
    val placeWidth = with(density) { measurer.measure("${rows.size}.", placeStyle).size.width.toDp() }
    val scoreWidth = with(density) { (rows.maxOfOrNull { measurer.measure(it.score.toString(), valueStyle).size.width } ?: 0).toDp() }
    val nameWidth = with(density) { (rows.maxOfOrNull { measurer.measure(it.playerName, valueStyle).size.width } ?: 0).toDp() }
    BoxWithConstraints(modifier.padding(horizontal = 28.dp)) {
        val stacked = placeWidth + 24.dp + nameWidth + scoreWidth > maxWidth
        LazyColumn(Modifier.fillMaxSize().testTag("scores-list"), state = listState) {
            // Position identifies a row in this snapshot: duplicate name/score pairs are valid.
            itemsIndexed(rows) { index, score ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("score-$index")
                    .semantics(mergeDescendants = true) {}.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("${index + 1}.", style = placeStyle, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(placeWidth).testTag("score-place-$index"))
                    Spacer(Modifier.width(12.dp))
                    if (stacked) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(score.playerName, style = valueStyle, maxLines = 1, softWrap = false,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.clipToBounds().fillMaxWidth().testTag("score-name-$index"))
                            Text(score.score.toString(), style = valueStyle, textAlign = TextAlign.End,
                                modifier = Modifier.fillMaxWidth().testTag("score-value-$index"))
                        }
                    } else {
                        Text(score.playerName, style = valueStyle, maxLines = 1, softWrap = false,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.clipToBounds().weight(1f).testTag("score-name-$index"))
                        Spacer(Modifier.width(12.dp))
                        Text(score.score.toString(), style = valueStyle, textAlign = TextAlign.End,
                            modifier = Modifier.width(scoreWidth).testTag("score-value-$index"))
                    }
                }
            }
        }
    }
}
