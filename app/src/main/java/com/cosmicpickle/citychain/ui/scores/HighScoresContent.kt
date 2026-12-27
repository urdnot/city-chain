package com.cosmicpickle.citychain.ui.scores

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.data.statistics.ChainStatistics
import com.cosmicpickle.citychain.data.statistics.AchievementDefinition
import com.cosmicpickle.citychain.data.statistics.placeholderAchievements
import com.cosmicpickle.citychain.ui.components.CitiesTopAppBar
import com.cosmicpickle.citychain.ui.localization.gameStrings
import com.cosmicpickle.citychain.ui.theme.citiesScreenBackground
import kotlinx.coroutines.launch

@Composable
internal fun AchievementsContent(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    statistics: ChainStatistics? = null,
    onClear: (() -> Unit)? = null,
    resetting: Boolean = false,
    retainedStatistics: StatisticsReads? = null,
    progressDefinitions: List<AchievementDefinition> = placeholderAchievements,
    initialPage: Int = 0,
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
        val chartPosition = rememberSaveable { mutableFloatStateOf(Float.MAX_VALUE) }
        val scope = rememberCoroutineScope()
        val assets = LocalContext.current.applicationContext.assets
        val reads = retainedStatistics ?: remember(scope, statistics, assets) {
            StatisticsReads(scope, statistics) { CountryGeometry.load(assets) }
        }
        val pager = rememberPagerState(initialPage = initialPage) { 2 }
        val progressScroll = rememberScrollState()
        val statisticsScroll = rememberScrollState()
        LaunchedEffect(reads) { reads.start() }
        Column(Modifier.fillMaxSize().padding(padding)) {
            val labels = listOf(strings.text(R.string.progress_title), strings.text(R.string.scores_statistics))
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth().testTag("achievements-pager"),
                userScrollEnabled = !resetting) { page ->
                Column(Modifier.fillMaxSize()) {
                    PageHeading(labels[page], if (page == 0) "progress-title" else "scores-title-0")
                    if (!resetting) {
                        when (page) {
                            0 -> ProgressPage(reads.progress, progressScroll, definitions = progressDefinitions)
                            1 -> StatisticsPage(reads, chartPosition, statisticsScroll)
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().selectableGroup().testTag("achievement-page-indicators"),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                labels.forEachIndexed { index, label ->
                    val selected = pager.currentPage == index
                    val ink = MaterialTheme.colorScheme.onSurface
                    Box(Modifier.size(48.dp).testTag("achievement-page-$index")
                        .selectable(selected, enabled = !resetting, role = Role.Tab) {
                            scope.launch { pager.animateScrollToPage(index) }
                        }.semantics { contentDescription = label },
                        contentAlignment = Alignment.Center) {
                        Canvas(Modifier.size(10.dp)) {
                            if (selected) drawCircle(ink)
                            else drawCircle(ink, radius = size.minDimension / 2 - 1.dp.toPx(),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PageHeading(title: String, tag: String) {
    Text(title, Modifier.fillMaxWidth().testTag(tag).padding(vertical = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
}
