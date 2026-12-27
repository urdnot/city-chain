package com.cosmicpickle.citychain.design

import android.content.Intent
import com.cosmicpickle.citychain.data.statistics.Milestones
import com.cosmicpickle.citychain.data.statistics.LongestName
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.ui.localization.LocalGameLanguage
import com.cosmicpickle.citychain.ui.theme.LocalAppTheme
import com.cosmicpickle.citychain.ui.theme.citiesColors
import java.io.File
import com.cosmicpickle.citychain.ui.menu.MenuDesignTheme
import com.cosmicpickle.citychain.ui.scores.*
import com.cosmicpickle.citychain.session.AndroidGameRuntimeFactory
import com.cosmicpickle.citychain.session.GameViewModelFactory
import com.cosmicpickle.citychain.session.MenuTestHost
import com.cosmicpickle.citychain.session.TestSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class HighScoresPresentationTest {
    @get:Rule val ui = createEmptyComposeRule()

    private fun withHost(fixture: String = "ready", block: (ActivityScenario<HighScoresPrototypeActivity>) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ActivityScenario.launch<HighScoresPrototypeActivity>(Intent(context, HighScoresPrototypeActivity::class.java)
            .putExtra("fixture", fixture).putExtra("page", 1)).use { scenario ->
            ui.onNodeWithText("Достижения").assertExists()
            block(scenario)
        }
    }

    private fun node(tag: String) = ui.onNodeWithTag(tag, useUnmergedTree = true)

    // API 24 has no Compose pixel capture. Read the fixed left margin from the rendered window.
    private fun axisStrip(): IntArray {
        ui.waitForIdle()
        val bounds = node("chain-chart").fetchSemanticsNode().boundsInWindow
        val capture = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("screencap -p")
        val image = android.os.ParcelFileDescriptor.AutoCloseInputStream(capture).use {
            requireNotNull(android.graphics.BitmapFactory.decodeStream(it))
        }
        try {
            val width = with(ui.density) { 16.dp.roundToPx() }
            val height = bounds.height.toInt()
            return IntArray(width * height).also {
                image.getPixels(it, 0, width, bounds.left.toInt(), bounds.top.toInt(), width, height)
            }
        } finally { image.recycle() }
    }

    private fun capturePage(fileName: String) {
        ui.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val dir = File(instrumentation.targetContext.getExternalFilesDir(null), "score-pages")
        dir.mkdirs()
        // Let the pressed indication finish before capturing the rendered frame.
        android.os.SystemClock.sleep(450)
        val capture = instrumentation.uiAutomation.executeShellCommand("screencap -p")
        android.os.ParcelFileDescriptor.AutoCloseInputStream(capture).use { source ->
            File(dir, fileName).outputStream().use { target -> check(source.copyTo(target) > 0) }
        }
    }

    private fun layout(tag: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        node(tag).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }

    private fun chains(
        totals: kotlinx.coroutines.flow.Flow<Map<String, Long>> = kotlinx.coroutines.flow.flowOf(emptyMap()),
        records: () -> kotlinx.coroutines.flow.Flow<Milestones> = { kotlinx.coroutines.flow.flowOf(Milestones()) },
        read: () -> kotlinx.coroutines.flow.Flow<List<Int>>,
    ) =
        object : com.cosmicpickle.citychain.data.statistics.ChainStatistics {
            override fun history() = read()
            override val countries = totals
            override val milestones get() = records()
            override suspend fun append(sessionId: String, length: Int, countries: Map<String, Int>, records: Milestones) =
                error("Opening statistics must never write")
        }

    @Test fun statisticsReservesItsLayoutDuringIndependentReads() = withHost { scenario ->
        val history = CompletableDeferred<List<Int>>()
        val geometry = CompletableDeferred<Unit>()
        val counts = CompletableDeferred<Map<String, Long>>()
        val milestones = CompletableDeferred<Milestones>()
        val repo = chains(flow { emit(counts.await()) }, { flow { emit(milestones.await()) } }) {
            flow { emit(history.await()) }
        }
        val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets
        scenario.onActivity { activity -> activity.setContent {
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            val reads = androidx.compose.runtime.remember(scope) {
                StatisticsReads(scope, repo) {
                    geometry.await()
                    CountryGeometry.load(assets)
                }
            }
            CompositionLocalProvider(LocalAppTheme provides AppThemeMode.Light) {
                MenuDesignTheme { AchievementsContent({}, retainedStatistics = reads, initialPage = 1) }
            }
        } }
        val chart = node("chain-chart").assertContentDescriptionEquals("X — игры, Y — города. Загрузка статистики…")
        val title = node("country-title")
        val frame = node("country-map-frame")
        val loadingHeading = node("milestones-title")
        val loadingMarker = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Загрузка статистики…")
        loadingHeading.assert(loadingMarker)
        val titleBounds = title.fetchSemanticsNode().boundsInRoot
        val frameBounds = frame.fetchSemanticsNode().boundsInRoot
        val chartBounds = chart.fetchSemanticsNode().boundsInRoot
        val milestonesTop = loadingHeading.fetchSemanticsNode().positionInRoot.y
        val axisInk = citiesColors(AppThemeMode.Light).onSurface.toArgb()
        ui.waitUntil(5000) { axisInk in axisStrip() }
        node("country-map").assertDoesNotExist()
        node("country-legend").assertDoesNotExist()
        for (index in 0..5) {
            node("milestone-$index").assertExists()
            node("milestone-value-$index").assertTextEquals("")
        }
        val capture = InstrumentationRegistry.getArguments().getString("captureStatisticsEntry") == "true"
        if (capture) capturePage("statistics-01-loading.png")
        history.complete(listOf(17))
        ui.waitUntil(5000) { chart.fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single().contains("17") }
        assertEquals(chartBounds, chart.fetchSemanticsNode().boundsInRoot)
        assertEquals(titleBounds, title.fetchSemanticsNode().boundsInRoot)
        assertEquals(frameBounds, frame.fetchSemanticsNode().boundsInRoot)
        ui.waitUntil(5000) { axisInk in axisStrip() }
        if (capture) capturePage("statistics-02-chart.png")

        counts.complete(mapOf("PL" to 4L))
        node("country-map").assertDoesNotExist()
        node("country-legend").assertDoesNotExist()
        geometry.complete(Unit)
        ui.waitUntil(5000) { ui.onAllNodesWithTag("country-map").fetchSemanticsNodes().isNotEmpty() }
        node("country-legend").assertContentDescriptionContains("1, 2, 4", substring = true)
        assertEquals(frameBounds, frame.fetchSemanticsNode().boundsInRoot)
        assertEquals(milestonesTop, loadingHeading.fetchSemanticsNode().positionInRoot.y, 1f)
        milestones.complete(Milestones())
        ui.waitUntil(5000) { ui.onAllNodesWithText("Нет рекорда").fetchSemanticsNodes().size == 6 }
        loadingHeading.assert(!loadingMarker)
        if (capture) capturePage("statistics-03-ready.png")
    }

    @Test fun statisticsRetainsResultsAcrossNavigationRotationAndIndependentRetry() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val history = MutableStateFlow(listOf(17))
        val counts = MutableStateFlow(mapOf("PL" to 4L))
        val records = MutableStateFlow(Milestones(chain = 17))
        val failCountries = CompletableDeferred<Unit>()
        val recovered = CompletableDeferred<Unit>()
        var countryReads = 0
        val repo = chains(flow {
            if (++countryReads == 1) {
                emit(counts.value)
                failCountries.await()
                throw java.io.IOException()
            }
            recovered.await()
            counts.collect { emit(it) }
        }, { records }) { history }
        MenuTestHost.factory = GameViewModelFactory(TestSettings, { AndroidGameRuntimeFactory(context) },
            statistics = repo)
        try {
            ActivityScenario.launch(MenuTestHost::class.java).use { scenario ->
                val chart = node("chain-chart")
                val legend = node("country-legend")
                val record = node("milestone-value-0")
                fun assertResults() {
                    chart.assertContentDescriptionContains("17", substring = true)
                    legend.assertContentDescriptionContains("1, 2, 4", substring = true)
                    record.assertTextEquals("17 городов")
                }
                node("menu-scores").performClick()
                node("achievement-page-1").performClick()
                ui.waitUntil(10000) { ui.onAllNodesWithTag("country-legend").fetchSemanticsNodes().size == 1 }
                assertResults()
                assertResults()
                ui.onNodeWithContentDescription("В главное меню").performClick()
                node("menu-scores").performClick()
                node("achievement-page-1").performClick()
                assertResults()
                val capture = InstrumentationRegistry.getArguments().getString("captureStatisticsEntry") == "true"
                if (capture) capturePage("statistics-04-reopen.png")
                scenario.onActivity { it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
                ui.waitUntil(10000) {
                    context.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                }
                assertResults()
                if (capture) capturePage("statistics-05-rotated.png")
                ui.runOnIdle { assertEquals(1, countryReads) }

                failCountries.complete(Unit)
                ui.waitUntil(5000) { ui.onAllNodesWithTag("country-retry").fetchSemanticsNodes().size == 1 }
                assertResults()
                node("country-retry").performScrollTo().performClick()
                assertResults()
                assertEquals(2, ui.runOnIdle { countryReads })
                counts.value = mapOf("PL" to 16L)
                recovered.complete(Unit)
                ui.waitUntil(5000) {
                    legend.fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single().contains("16")
                }
                chart.assertContentDescriptionContains("17", substring = true)
                record.assertTextEquals("17 городов")
            }
        } finally { MenuTestHost.factory = null }
    }

    @Test fun milestoneReadFailureCanRetryWithoutChangingPage() = withHost { scenario ->
        var attempts = 0
        val repo = chains(records = { kotlinx.coroutines.flow.flow {
            if (++attempts == 1) throw java.io.IOException()
            emit(Milestones(chain = 21))
        } }) { kotlinx.coroutines.flow.flowOf(listOf(21)) }
        scenario.onActivity { it.setContent {
            MenuDesignTheme { AchievementsContent({}, statistics = repo, initialPage = 1) }
        } }
        node("milestones-retry").performScrollTo().performClick()
        node("milestone-value-0").assertTextEquals("21 город")
        node("milestone-value-1").assertTextEquals("Нет рекорда")
        node("scores-title-0").assertExists()
    }

    @Test fun milestonesAcrossLanguagesAndThemes() = withHost { scenario ->
        val data = kotlinx.coroutines.flow.MutableStateFlow(Milestones())
        val language = androidx.compose.runtime.mutableStateOf(GameLanguage.Russian)
        val repo = chains(kotlinx.coroutines.flow.flowOf(mapOf("RU" to 24L)), { data }) {
            kotlinx.coroutines.flow.flowOf(listOf(35, 40, 87))
        }
        scenario.onActivity { it.setContent {
            val lang = language.value
            val theme = when (lang) {
                GameLanguage.Russian -> AppThemeMode.Light
                GameLanguage.English -> AppThemeMode.Dark
                else -> AppThemeMode.Notebook
            }
            CompositionLocalProvider(LocalGameLanguage provides lang, LocalAppTheme provides theme,
                LocalDensity provides Density(LocalDensity.current.density, if (lang == GameLanguage.Ukrainian) 1.6f else 1f)) {
                MenuDesignTheme { AchievementsContent({}, statistics = repo, initialPage = 1) }
            }
        } }
        for (i in 0..5) node("milestone-value-$i").assertTextEquals("Нет рекорда")
        val name = "Петропавловск-Камчатский"
        data.value = Milestones(87, 800000000, 24, LongestName("1", "ru", name, 23), 1452, 38572.7)
        val capture = InstrumentationRegistry.getArguments().getString("captureScores") == "true"
        for (lang in listOf(GameLanguage.Russian, GameLanguage.English, GameLanguage.Ukrainian)) {
            ui.runOnIdle { language.value = lang }
            val expected = when (lang) {
                GameLanguage.English -> listOf("Personal records", "87 cities", "0.8 s", "24 countries")
                GameLanguage.Ukrainian -> listOf("Особисті рекорди", "87 міст", "0,8 с", "24 країни")
                else -> listOf("Личные рекорды", "87 городов", "0,8 с", "24 страны")
            }
            node("milestones-title").performScrollTo().assertTextEquals(expected.first())
                .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
            for (i in 0..2) node("milestone-value-$i").assertTextEquals(expected[i + 1])
            node("milestone-value-3").assertTextEquals(name)
            val spelling = layout("milestone-value-3")
            assertFalse("$lang layout $spelling", spelling.hasVisualOverflow)
            val title = node("milestones-title").fetchSemanticsNode()
            val chart = node("chain-title").fetchSemanticsNode()
            val map = node("country-title").fetchSemanticsNode()
            assertEquals(chart.positionInRoot.x, title.positionInRoot.x, 1f)
            assertEquals(map.positionInRoot.x + map.size.width, title.positionInRoot.x + title.size.width, 1f)
            for (tag in listOf("country-legend", "chain-chart")) {
                val above = node(tag).fetchSemanticsNode()
                assertTrue(above.positionInRoot.y + above.size.height <= title.positionInRoot.y)
            }
            assertEquals(layout("chain-title").layoutInput.style.fontSize, layout("milestones-title").layoutInput.style.fontSize)
            if (capture) {
                node("milestone-5").performScrollTo()
                node("milestones-title").performScrollTo()
                capturePage("milestones-top-" + lang.code + ".png")
            }
            node("milestone-5").performScrollTo().assertIsDisplayed()
            for (i in 1..5) assertTrue(node("milestone-$i").fetchSemanticsNode().positionInRoot.y >
                node("milestone-" + (i - 1)).fetchSemanticsNode().positionInRoot.y)
            assertTrue(node("milestone-5").fetchSemanticsNode().boundsInRoot.bottom <=
                node("statistics-page").fetchSemanticsNode().boundsInRoot.bottom + 1)
            if (capture) capturePage("milestones-end-" + lang.code + ".png")
        }
        node("milestone-5").performTouchInput { swipeLeft() }
        node("achievement-page-1").assertIsSelected()
    }

    @Test fun countryMapAcrossLanguagesThemesAndGestures() = withHost { scenario ->
        val totals = kotlinx.coroutines.flow.MutableStateFlow(emptyMap<String, Long>())
        val repo = chains(totals) { kotlinx.coroutines.flow.flowOf(listOf(5, 10, 3)) }
        val selected = androidx.compose.runtime.mutableStateOf(GameLanguage.English)
        val capture = InstrumentationRegistry.getArguments().getString("captureCountries") == "true"
        scenario.onActivity { it.setContent {
            val lang = selected.value
            val theme = when (lang) {
                GameLanguage.Russian -> AppThemeMode.Dark
                GameLanguage.Ukrainian -> AppThemeMode.Notebook
                else -> AppThemeMode.Light
            }
            CompositionLocalProvider(LocalGameLanguage provides lang, LocalAppTheme provides theme,
                LocalDensity provides Density(LocalDensity.current.density, if (lang == GameLanguage.Ukrainian) 1.6f else 1f)) {
                MenuDesignTheme { AchievementsContent({}, statistics = repo, initialPage = 1) }
            }
        } }
        fun map() = node("country-map")
        fun awaitMap() = ui.waitUntil(15000) {
            ui.onAllNodesWithTag("country-map", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        awaitMap()
        node("country-legend").performScrollTo()
        map().assert(hasContentDescription("No cities named without hints yet.", substring = true))
        fun awaitLegend(expected: String) {
            ui.waitUntil(5000) {
                node("country-legend").fetchSemanticsNode().config[SemanticsProperties.ContentDescription]
                    .single().contains(expected)
            }
            node("country-legend").performScrollTo()
        }
        node("country-legend").assertContentDescriptionEquals("Gray means 0 answers.")
        if (capture) capturePage("countries-empty.png")
        totals.value = mapOf("AU" to 1L)
        awaitLegend("Scale marks in answers: 1.")
        if (capture) capturePage("countries-one.png")
        // A leader without a drawable contour still changes the scale for Australia.
        totals.value = mapOf("AU" to 1L, "ZZ" to 16L)
        awaitLegend("1, 4, 9, 16.")
        if (capture) capturePage("countries-unmapped.png")
        totals.value = mapOf("AU" to Long.MAX_VALUE)
        awaitLegend(Long.MAX_VALUE.toString())
        if (capture) capturePage("countries-long.png")
        totals.value = mapOf("US" to 1L, "CA" to 5L, "BR" to 10L, "AR" to 50L, "AU" to 500L,
            "JP" to 80L, "CN" to 25L, "IN" to 40L, "UA" to 100L, "DE" to 30L, "FR" to 14L,
            "RU" to 6L, "ZA" to 70L, "EG" to 9L, "ID" to 65L, "XK" to 2L)
        ui.waitUntil(5000) {
            !map().fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single().contains("No cities")
        }
        for ((language, title) in listOf(GameLanguage.English to "Cities by country",
            GameLanguage.Russian to "Города по странам", GameLanguage.Ukrainian to "Міста за країнами")) {
            ui.runOnIdle { selected.value = language }
            awaitMap()
            node("country-title").performScrollTo().assertTextEquals(title)
                .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
            if (capture) capturePage("countries-top-" + language.code + ".png")
            val legend = node("country-legend").performScrollTo().assertIsDisplayed()
            awaitLegend("1, 31, 125, 281, 500")
            legend.assert(!hasContentDescription("100+", substring = true))
            assertTrue(legend.fetchSemanticsNode().boundsInRoot.bottom <=
                node("statistics-page").fetchSemanticsNode().boundsInRoot.bottom + 1)
            if (capture) capturePage("countries-" + language.code + ".png")
            map().performScrollTo().assertHasNoClickAction()
            val before = map().fetchSemanticsNode().boundsInRoot
            assertEquals(before.width / 2f, before.height, 2f)
            map().performTouchInput {
                val near = androidx.compose.ui.geometry.Offset(width * .08f, 0f)
                val far = androidx.compose.ui.geometry.Offset(width * .30f, 0f)
                pinch(center - near, center + near, center - far, center + far)
                doubleClick()
            }
            node("scores-title-0").assertExists()
            assertEquals(before, map().fetchSemanticsNode().boundsInRoot)
            map().performTouchInput { swipeLeft() }
            node("achievement-page-1").assertIsSelected()
        }
        awaitMap()
        totals.value = mapOf("AU" to Long.MAX_VALUE)
        awaitLegend(Long.MAX_VALUE.toString())
        if (capture) capturePage("countries-large-font.png")
        totals.value = emptyMap()
        awaitLegend("Сірий означає 0 відповідей.")
        node("country-legend").performScrollTo().performTouchInput { swipeLeft() }
        node("achievement-page-1").assertIsSelected()
    }

    @Test fun geometryIsCachedAndMalformedInputRejected() {
        val geometry = CountryGeometry
        val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets
        kotlinx.coroutines.runBlocking {
            val shapes = geometry.load(assets)
            assertSame(shapes, geometry.load(assets))
            assertTrue(shapes.any { it.code == "XK" && !it.path.isEmpty })
            assertTrue(shapes.any { it.code == "ID" && !it.path.isEmpty })
        }
        assertTrue(runCatching { geometry.parse(org.json.JSONObject("{}")) }.isFailure)
    }

    @Test fun rotationKeepsStatisticsSelected() = withHost("long-history") { scenario ->
        node("chain-title").assertIsDisplayed()
        fun firstGame(): Int {
            val description = node("chain-chart").fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
            return Regex("""(\d+)–\d+""").find(description)!!.groupValues[1].toInt()
        }
        node("chain-chart").performSemanticsAction(SemanticsActions.ScrollBy) { it(-4000f, 0f) }
        val anchor = firstGame()
        assertTrue(anchor in 2..499)
        var initialLandscape = false
        scenario.onActivity {
            initialLandscape = it.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        }
        // Finish in the original orientation so the next activity is not recreated during setup.
        for (landscape in listOf(!initialLandscape, initialLandscape)) {
            scenario.onActivity {
                it.requestedOrientation = if (landscape) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                    else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            ui.waitUntil(15000) {
                var ready = false
                scenario.onActivity {
                    val view = it.window.decorView
                    ready = view.hasWindowFocus() && view.width > 0 && view.height > 0 &&
                        (view.width > view.height) == landscape
                }
                ready
            }
            val first = node("chain-title").fetchSemanticsNode().positionInRoot
            val second = node("country-title").fetchSemanticsNode().positionInRoot
            assertTrue(if (landscape) first.x < second.x else first.y < second.y)
            node("milestones-title").performScrollTo().assertIsDisplayed()
            node("chain-title").performScrollTo()
            node("scores-title-0").assertExists()
            assertEquals(anchor, firstGame())
        }
    }

    @Test fun statisticsSectionsFollowOrientationAndKeepCountryTotalsWithEmptyHistory() = withHost { scenario ->
        val repo = chains(kotlinx.coroutines.flow.flowOf(mapOf("US" to 7L))) {
            kotlinx.coroutines.flow.flowOf(emptyList())
        }
        var landscape = false
        scenario.onActivity { activity ->
            landscape = activity.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            activity.setContent {
                MenuDesignTheme { AchievementsContent({}, statistics = repo, initialPage = 1) }
            }
        }
        ui.waitUntil(15000) {
            listOf("chain-chart", "country-legend").all { tag ->
                ui.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().size == 1
            }
        }
        node("chain-chart").assertContentDescriptionEquals("X — игры, Y — города. Нет завершённых партий")
        val size = layout("scores-title-0").layoutInput.style.fontSize.value * .9f
        for (tag in listOf("chain-title", "country-title")) {
            val heading = layout(tag)
            assertEquals(size, heading.layoutInput.style.fontSize.value, .01f)
            assertFalse(heading.hasVisualOverflow)
            node(tag).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        }
        val left = node("chain-title").fetchSemanticsNode()
        val right = node("country-title").fetchSemanticsNode()
        assertEquals(left.size.width.toFloat(), right.size.width.toFloat(), 1f)
        if (landscape) {
            for (tag in listOf("chain-title", "country-title")) {
                node(tag).assert(hasAnyAncestor(SemanticsMatcher.expectValue(SemanticsProperties.IsTraversalGroup, true)))
            }
            fun bottom(tag: String) = node(tag).fetchSemanticsNode().run { positionInRoot.y + this.size.height }
            val chartHeight = bottom("chain-chart") - left.positionInRoot.y
            val mapHeight = bottom("country-legend") - right.positionInRoot.y
            assertEquals(right.positionInRoot.y + maxOf(0f, (mapHeight - chartHeight) / 2),
                left.positionInRoot.y, 1f)
            assertTrue(left.positionInRoot.x + left.size.width < right.positionInRoot.x)
        } else {
            assertEquals(left.positionInRoot.x, right.positionInRoot.x, 1f)
            assertTrue(left.positionInRoot.y < right.positionInRoot.y)
        }
        node("country-legend").performScrollTo().assertIsDisplayed()
            .assert(hasContentDescription("7", substring = true))
        node("scores-title-0").assertExists()
    }

    @Test fun chartScrollScaleAndThemes() = withHost { scenario ->
        val repo = chains(kotlinx.coroutines.flow.flowOf(mapOf("US" to 25L, "BR" to 10L, "PL" to 5L))) {
            kotlinx.coroutines.flow.flowOf(List(500) { if (it == 499) 100 else it % 17 })
        }
        for ((language, theme) in listOf(GameLanguage.English to AppThemeMode.Light,
            GameLanguage.Russian to AppThemeMode.Dark, GameLanguage.Ukrainian to AppThemeMode.Notebook)) {
            scenario.onActivity { activity -> activity.setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalGameLanguage provides language, LocalAppTheme provides theme,
                    LocalDensity provides Density(density.density, if (language == GameLanguage.Ukrainian) 2f else 1f)) {
                    MenuDesignTheme { AchievementsContent({}, statistics = repo, initialPage = 1) }
                }
            } }
            val (title, oldCaption) = when (language) {
                GameLanguage.English -> "Results history" to "Chain"
                GameLanguage.Ukrainian -> "Історія результатів" to "Ланцюжок"
                else -> "История результатов" to "Цепочка"
            }
            ui.onNodeWithText(oldCaption).assertDoesNotExist()
            node("chain-title").assertTextEquals(title)
                .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
            fun assertCenteredTitle() {
                val text = layout("chain-title")
                assertEquals(layout("scores-title-0").layoutInput.style.fontSize.value * .9f,
                    text.layoutInput.style.fontSize.value, .01f)
                assertFalse(text.hasVisualOverflow)
                val titleLeft = node("chain-title").fetchSemanticsNode().positionInRoot.x
                val chartCenter = node("chain-chart").fetchSemanticsNode().boundsInRoot.center.x
                for (line in 0 until text.lineCount) {
                    val center = (text.getLineLeft(line) + text.getLineRight(line)) / 2f
                    assertEquals(chartCenter, titleLeft + center, 1f)
                }
            }
            assertCenteredTitle()
            node("chain-title").performScrollTo()
            if (InstrumentationRegistry.getArguments().getString("captureScores") == "true")
                capturePage("results-" + language.code + ".png")
            val chart = node("chain-chart").performScrollTo().assertIsDisplayed()
            val bounds = chart.fetchSemanticsNode().boundsInRoot
            val viewport = node("statistics-page").fetchSemanticsNode().boundsInRoot
            assertTrue(bounds.bottom <= viewport.bottom)
            chart.assertHeightIsAtLeast(160.dp)
            fun description() = chart.fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
            val axes = when (language) {
                GameLanguage.English -> "X — games, Y — cities."
                GameLanguage.Ukrainian -> "X — ігри, Y — міста."
                else -> "X — игры, Y — города."
            }
            assertTrue(description(), description().startsWith(axes))
            assertTrue(description(), description().endsWith("100"))
            if (InstrumentationRegistry.getArguments().getString("captureScores") == "true")
                capturePage("chain-" + language.code + ".png")
            val fixedAxis = axisStrip()
            chart.performTouchInput { swipeRight() }
            node("scores-title-0").assertExists()
            val range = Regex("""(\d+)–(\d+)""").find(description())!!.groupValues
            val last = range[2].toInt()
            assertTrue(last < 500)
            val peak = (range[1].toInt()..last).maxOf { (it - 1) % 17 }
            assertTrue(description(), description().endsWith(" $peak"))
            assertCenteredTitle()
            chart.performSemanticsAction(SemanticsActions.ScrollBy) { it(-100000f, 0f) }
            assertTrue(description(), description().contains(" 1–"))
            assertTrue(description().startsWith(axes))
            assertEquals(bounds, chart.fetchSemanticsNode().boundsInRoot)
            assertArrayEquals(fixedAxis, axisStrip())
            if (InstrumentationRegistry.getArguments().getString("captureScores") == "true")
                capturePage("first-" + language.code + ".png")
            chart.performTouchInput { swipeRight() }
            node("scores-title-0").assertExists()
            assertTrue(description(), description().contains(" 1–"))
            chart.performSemanticsAction(SemanticsActions.ScrollBy) { it(100000f, 0f) }
            assertTrue(description(), description().endsWith("100"))
            // When the page viewport is shorter than the chart, expose the X caption by scrolling vertically.
            val chartNode = chart.fetchSemanticsNode()
            if (chartNode.boundsInRoot.height + 1f < chartNode.size.height) {
                chart.performTouchInput { swipeUp() }
                ui.waitForIdle()
                node("milestones-title").performScrollTo()
                chart.performScrollTo()
                val bottom = chart.fetchSemanticsNode()
                assertEquals(bottom.positionInRoot.y + bottom.size.height, bottom.boundsInRoot.bottom, 1f)
                if (InstrumentationRegistry.getArguments().getString("captureScores") == "true")
                    capturePage("bottom-" + language.code + ".png")
            }
        }
    }

    @Test fun valuesAboveBarsReplaceAxisMaximumAndGuide() = withHost { scenario ->
        val history = kotlinx.coroutines.flow.MutableStateFlow(listOf(12345, 24690, 0))
        val repo = chains { history }
        scenario.onActivity { it.setContent {
            CompositionLocalProvider(LocalAppTheme provides AppThemeMode.Light) {
                MenuDesignTheme { AchievementsContent({}, statistics = repo, initialPage = 1) }
            }
        } }
        ui.waitUntil(15000) {
            ui.onAllNodesWithTag("chain-chart", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        val chart = node("chain-chart").performScrollTo()
        chart.assert(hasContentDescription("12345, 24690, 0", substring = true))
        if (InstrumentationRegistry.getArguments().getString("captureScores") == "true")
            capturePage("short.png")
        // API 24 requires a window screenshot. Wait for the rendered frame.
        ui.waitUntil(5000) {
            val b = chart.fetchSemanticsNode().boundsInWindow
            val capture = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("screencap -p")
            val bitmap = android.os.ParcelFileDescriptor.AutoCloseInputStream(capture).use {
                requireNotNull(android.graphics.BitmapFactory.decodeStream(it))
            }
            try {
                fun ink(left: Float, right: Float, top: Float, bottom: Float): Boolean {
                    for (y in (b.top + top * b.height).toInt() until (b.top + bottom * b.height).toInt())
                        for (x in (b.left + left * b.width).toInt() until (b.left + right * b.width).toInt())
                            if (android.graphics.Color.red(bitmap.getPixel(x, y)) < 180) return true
                    return false
                }
                // Numbers above the half-height, tallest and zero bars, plus both fixed captions.
                ink(.10f, .30f, .44f, .53f) && ink(.4f, .6f, .07f, .15f) &&
                    ink(.74f, .90f, .82f, .90f) && ink(0f, .045f, .10f, .29f) &&
                    ink(.75f, .97f, .93f, 1f)
            } finally { bitmap.recycle() }
        }
    }

    @Test fun statisticsReadRetryIsIndependent() = withHost { scenario ->
        var attempts = 0
        val repo = chains { kotlinx.coroutines.flow.flow {
            if (++attempts == 1) throw java.io.IOException()
            emit(listOf(0))
        } }
        scenario.onActivity { it.setContent {
            MenuDesignTheme { AchievementsContent({}, statistics = repo, initialPage = 1) }
        } }
        node("chain-title").assertTextEquals("История результатов")
        val failure = "Не удалось прочитать статистику"
        ui.waitUntil(10000) { ui.onAllNodesWithText(failure).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText(failure).performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Повторить").performScrollTo().performClick()
        node("chain-chart").assertContentDescriptionEquals("X — игры, Y — города. Длины цепочек: 0. Партии 1–1 из 1. Максимум 0")
    }

    @Test fun backInvokesNavigation() = withHost { scenario ->
        lateinit var host: HighScoresPrototypeActivity
        scenario.onActivity { host = it }
        ui.onNodeWithContentDescription("В главное меню").performClick()
        ui.waitUntil(5000) { host.isFinishing }
        assertEquals("Back", host.lastEvent)
    }

}
