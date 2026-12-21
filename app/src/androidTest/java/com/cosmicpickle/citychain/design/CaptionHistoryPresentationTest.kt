package com.cosmicpickle.citychain.design

import com.cosmicpickle.citychain.ui.completion.CompletionImeMonitor
import com.cosmicpickle.citychain.ui.completion.ImeObservation

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import kotlin.math.ceil
import kotlin.math.roundToInt
import android.graphics.Bitmap
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.font.FontWeight
import com.cosmicpickle.citychain.data.settings.HistoryLinkSettings
import com.cosmicpickle.citychain.session.HistoryLinks
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.ui.localization.LocalGameLanguage
import com.cosmicpickle.citychain.ui.localization.GameStrings
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.ui.theme.LocalAppTheme
import com.cosmicpickle.citychain.ui.theme.citiesColors
import com.cosmicpickle.citychain.ui.theme.citiesSemanticColors
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.domain.model.LetterRange
import com.cosmicpickle.citychain.domain.model.City
import com.cosmicpickle.citychain.domain.model.CityNames
import com.cosmicpickle.citychain.domain.model.Move
import com.cosmicpickle.citychain.domain.model.Player
import com.cosmicpickle.citychain.ui.game.*
import com.cosmicpickle.citychain.ui.menu.MenuDesignTheme
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class CaptionHistoryPresentationTest {
    @Test fun historyConfirmationCancelsOrOpensExactlyOnce() = host { scenario ->
        val opened = mutableListOf<String>()
        val handler = object : UriHandler {
            override fun openUri(uri: String) { opened.add(uri) }
        }
        var writes = 0
        val settings = object : HistoryLinkSettings {
            override suspend fun skipsHistoryConfirmation() = writes > 0
            override suspend fun rememberHistoryConfirmation() { writes++ }
        }
        val city = mutableStateOf(PlayedCity("City", LetterRange(0, 1), "US", cityId = "123"))
        val hidden = ImeObservation(known = true, settled = true)
        var hides = 0
        var animating = true
        val monitor = CompletionImeMonitor().apply {
            update(hidden.copy(visible = true, bottom = 300), "editor")
            hideKeyboard = {
                hides++
                update(if (animating) hidden.copy(animations = 1) else hidden, "hide")
            }
        }
        scenario.onActivity { activity -> activity.setContent {
            val scope = rememberCoroutineScope()
            val links = remember { HistoryLinks(scope, settings) }
            CompositionLocalProvider(LocalUriHandler provides handler) {
                MenuDesignTheme {
                    HistoryLinkHost(links, monitor) { _, _ ->
                        HistoryCityPair(0, city.value, historyCityStyle(), { HistoryFrame(0, 0, emptyList()) })
                    }
                }
            }
        } }
        val action = SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)
        fun request() = ui.onNode(action).performSemanticsAction(SemanticsActions.OnLongClick)
        val check = ui.onNodeWithTag("history-link-remember")
        val open = ui.onNodeWithTag("history-link-open")
        val url = "https://www.geonames.org/123/"
        repeat(3) { attempt ->
            request()
            if (attempt == 0) {
                ui.runOnIdle { assertEquals(1, hides) }
                open.assertDoesNotExist()
                shell("input keyevent 4")
                ui.waitUntil(5000) { hides > 1 }
                open.assertDoesNotExist()
                ui.runOnIdle {
                    animating = false
                    monitor.update(hidden, "settled")
                }
            }
            check.assertIsOff().performClick()
            check.assertIsOn()
            val text = ui.onNodeWithText(url, substring = true)
            val title = text.fetchSemanticsNode().config[SemanticsProperties.Text].single()
            val bold = title.spanStyles.single { it.item.fontWeight == FontWeight.Bold }
            assertEquals(url, title.text.substring(bold.start, bold.end))
            text.performTouchInput { click() }
            open.assertExists()
            when (attempt) {
                0 -> node("history-link-cancel").performScrollTo().performClick()
                1 -> shell("input keyevent 4")
                else -> shell("input tap 5 150")
            }
            ui.waitUntil(5000) { ui.onAllNodesWithTag("history-link-dialog").fetchSemanticsNodes().isEmpty() }
            assertEquals(0, writes)
            assertTrue(opened.isEmpty())
        }
        node("move-name-0").performTouchInput { longClick() }
        check.assertIsOff()
        open.performScrollTo().performClick()
        ui.runOnIdle { assertEquals(listOf(url), opened) }
        request()
        check.performClick()
        ui.runOnIdle { city.value = city.value.copy(cityId = "456") }
        open.performScrollTo().performClick()
        ui.runOnIdle { assertEquals(1, writes) }
        val beforeDirect = hides
        request()
        ui.runOnIdle { assertEquals(beforeDirect, hides) }
        ui.runOnIdle { assertEquals(listOf(url, url, "https://www.geonames.org/456/"), opened) }
        open.assertDoesNotExist()
        ui.runOnIdle { city.value = city.value.copy(cityId = "0") }
        ui.onAllNodes(action).assertCountEquals(0)
        val beforeInvalid = opened.toList()
        node("move-hold-0").assertDoesNotExist()
        node("move-name-0").performTouchInput { longClick() }
        ui.runOnIdle { assertEquals(beforeInvalid, opened) }
    }

    @Test fun geoNamesUsesTitleFrameAndPreservesMergedAction() = host { scenario ->
        val opened = mutableListOf<String>()
        val city = PlayedCity("New Amsterdam", LetterRange(0, 1), "NL", CityStatus.Capital, 12000, "123")
        scenario.onActivity { activity -> activity.setContent {
            CompositionLocalProvider(LocalHistoryLinkRequest provides { url -> opened.add(url); Unit }) {
                MenuDesignTheme {
                    Box(Modifier.width(190.dp)) {
                        HistoryCityPair(0, city, historyCityStyle(), { HistoryFrame(0, 0, emptyList()) })
                    }
                }
            }
        } }
        node("move-name-0").performTouchInput { click() }
        node("move-name-0").performTouchInput { down(center); cancel() }
        for (part in listOf("caption", "population", "people", "country")) {
            node("move-$part-0").performTouchInput { longClick() }
        }
        ui.runOnIdle { assertTrue(opened.isEmpty()) }
        node("move-name-0").performTouchInput { longClick() }
        node("move-name-line-1-0").performTouchInput { longClick() }
        node("move-status-0").performTouchInput { longClick() }
        val mark = node("move-status-0").fetchSemanticsNode().boundsInRoot
        val title = node("move-name-0").fetchSemanticsNode().boundsInRoot
        val item = node("move-0").fetchSemanticsNode().boundsInRoot
        val gap = androidx.compose.ui.geometry.Offset((mark.right + title.left) / 2, mark.center.y)
        node("move-0").performTouchInput { longClick(gap - item.topLeft) }
        node("move-0").performTouchInput { longClick(androidx.compose.ui.geometry.Offset(1f, gap.y - item.top)) }
        val action = SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)
        ui.onAllNodes(action).assertCountEquals(1)
        ui.onNode(action).assertTextContains(city.playedName).assertTextContains("NL")
            .performSemanticsAction(SemanticsActions.OnLongClick)
        ui.runOnIdle { assertEquals(List(5) { "https://www.geonames.org/123/" }, opened) }
    }

    @Test fun independentMoveUsesSameMarkerForEveryStatusOnNarrowRows() = host { scenario ->
        val city = mutableStateOf(PlayedCity("New Amsterdam", LetterRange(0, 1),
            "NL", cityId = "123", independentAnswer = true))
        val opened = mutableListOf<String>()
        scenario.onActivity { activity -> activity.setContent {
            CompositionLocalProvider(
                LocalGameLanguage provides GameLanguage.English,
                LocalHistoryLinkRequest provides { url -> opened.add(url); Unit },
            ) {
                MenuDesignTheme {
                    Box(Modifier.width(150.dp)) {
                        HistoryCityPair(0, city.value, historyCityStyle(), { HistoryFrame(0, 0, emptyList()) })
                    }
                }
            }
        } }
        fun bounds(part: String) = node("move-$part-0").fetchSemanticsNode().boundsInRoot
        val marker = bounds("player-marker")
        val title = bounds("name")
        assertEquals(title.center.y, marker.center.y, 1f)
        node("move-name-line-1-0").assertExists()
        val action = SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)
        val playerLabel = GameStrings(ins.targetContext, GameLanguage.English)
            .text(com.cosmicpickle.citychain.R.string.history_player_move)
        ui.onNode(action).assertTextContains(playerLabel).assertTextContains(city.value.playedName)
        ui.onAllNodes(hasText(playerLabel)).assertCountEquals(1)
        node("move-player-marker-0").performTouchInput { longClick() }
        node("move-name-0").performTouchInput { longClick() }
        for (status in CityStatus.entries) {
            ui.runOnIdle { city.value = city.value.copy(status = status) }
            val icon = bounds("status")
            assertEquals(marker, bounds("player-marker"))
            assertEquals(title, bounds("name"))
            assertEquals(marker.center.x, icon.center.x, 1f)
            assertEquals(marker.center.y, icon.center.y, 1f)
            assertTrue(icon.width * kotlin.math.sqrt(2f) < marker.width)

            ui.runOnIdle { city.value = city.value.copy(independentAnswer = false) }
            node("move-player-marker-0").assertDoesNotExist()
            ui.onAllNodes(hasText(playerLabel)).assertCountEquals(0)
            assertEquals(icon.width, bounds("status").width, 1f)
            ui.runOnIdle { city.value = city.value.copy(independentAnswer = true) }
        }
        ui.runOnIdle { assertEquals(List(2) { "https://www.geonames.org/123/" }, opened) }
    }

    @Test fun administrativeIconIsWhiteOnlyOnPlayerMarkerAcrossThemes() = host { scenario ->
        val language = GameLanguage.English
        val ordinary = City("123", mapOf(language to CityNames("Amsterdam")), countryCode = "NL")
        val answer = Move(Player.Human, ordinary, language, 'm', LetterRange(8, 9))
        val move = mutableStateOf(answer)
        val theme = mutableStateOf(AppThemeMode.Light)
        val focusedRow = HistoryFrame(0, 0, listOf(HistoryItemFrame(0, 0, 0, 1f)))
        scenario.onActivity { activity -> activity.setContent {
            CompositionLocalProvider(LocalAppTheme provides theme.value, LocalGameLanguage provides language) {
                MenuDesignTheme {
                    Box(Modifier.width(250.dp).background(MaterialTheme.colorScheme.surface)) {
                        HistoryCityPair(0, move.value.toPlayedCity(), historyCityStyle().copy(fontSize = 42.sp),
                            { focusedRow })
                    }
                }
            }
        } }

        fun assertPainted(tag: String, expected: Int, reason: String) {
            val item = node(tag).assertIsDisplayed().fetchSemanticsNode()
            val origin = item.layoutInfo.coordinates.localToScreen(Offset.Zero)
            ins.uiAutomation.waitForIdle(250, 5000)
            val image = screen()
            try {
                val left = origin.x.roundToInt()
                val top = origin.y.roundToInt()
                val center = image.getPixel(left + item.size.width / 2, top + item.size.height / 2)
                val found = (top until top + item.size.height).any { y ->
                    (left until left + item.size.width).any { x -> image.getPixel(x, y) == expected }
                }
                assertTrue("$reason at ($left, $top), expected ${expected.toUInt().toString(16)}, center ${center.toUInt().toString(16)}", found)
            } finally { image.recycle() }
        }

        for (mode in AppThemeMode.entries) {
            ui.runOnIdle { theme.value = mode; move.value = answer }
            node("move-status-0").assertDoesNotExist()
            assertPainted("move-player-marker-0", citiesSemanticColors(mode).playerMoveMarker.toArgb(), "$mode plain marker")
            for (code in listOf("PPLC", "PPLA")) {
                val administrative = answer.copy(city = City(ordinary.id, ordinary.names, countryCode = "NL", featureCode = code))
                ui.runOnIdle { move.value = administrative }
                node("move-player-marker-0").assertIsDisplayed()
                assertPainted("move-status-0", android.graphics.Color.WHITE, "$mode $code independent answer")
                for (unmarked in listOf(administrative.copy(player = Player.App), administrative.copy(usedCityHint = true))) {
                    ui.runOnIdle { move.value = unmarked }
                    node("move-player-marker-0").assertDoesNotExist()
                    assertPainted("move-status-0", citiesColors(mode).onSurface.toArgb(), "$mode $code unmarked icon")
                }
            }
        }
    }

    @Test fun holdContourFollowsGestureClockAndResetsAcrossThemes() = host { scenario ->
        val theme = mutableStateOf(AppThemeMode.Light)
        val timeout = mutableStateOf(500L)
        var requests = 0
        scenario.onActivity { activity -> activity.setContent {
            val system = androidx.compose.ui.platform.LocalViewConfiguration.current
            val duration = timeout.value
            val configuration = remember(system, duration) {
                object : androidx.compose.ui.platform.ViewConfiguration by system {
                    override val longPressTimeoutMillis = duration
                }
            }
            CompositionLocalProvider(LocalAppTheme provides theme.value,
                androidx.compose.ui.platform.LocalViewConfiguration provides configuration) {
                MenuDesignTheme {
                    val city = if (theme.value == AppThemeMode.Light)
                        PlayedCity("Rome", LetterRange(0, 1), "IT")
                    else PlayedCity("New Amsterdam", LetterRange(0, 1), "NL", CityStatus.Capital)
                    Box(Modifier.width(190.dp).background(MaterialTheme.colorScheme.surface)) {
                        HistoryDetails(city, historyCityStyle(), { requests++ }) { Modifier.testTag(it) }
                    }
                }
            }
        } }
        fun pixels(): IntArray {
            val b = node("hold").fetchSemanticsNode().boundsInWindow
            lateinit var result: IntArray
            scenario.onActivity { activity ->
                val view = activity.window.decorView
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(android.graphics.Canvas(bitmap))
                val w = b.width.roundToInt()
                val h = b.height.roundToInt()
                result = IntArray(w * h)
                bitmap.getPixels(result, 0, w, b.left.roundToInt(), b.top.roundToInt(), w, h)
                bitmap.recycle()
            }
            return result
        }
        for (mode in AppThemeMode.entries) {
            ui.runOnIdle { theme.value = mode; timeout.value = if (mode == AppThemeMode.Dark) 1200L else 500L }
            val hold = node("hold")
            val initial = pixels()
            val bounds = hold.fetchSemanticsNode().boundsInWindow
            val start = requests
            ui.mainClock.autoAdvance = false
            try {
                hold.performTouchInput { down(center) }
                ui.mainClock.advanceTimeBy(timeout.value / 4)
                val first = pixels()
                val quarter = first.indices.count { first[it] != initial[it] }
                assertTrue("Partial perimeter in $mode", quarter > 0)
                ui.mainClock.advanceTimeBy(timeout.value / 3)
                val later = pixels()
                assertTrue("Growing perimeter in $mode", later.indices.count { later[it] != initial[it] } > quarter)
                val width = bounds.width.roundToInt()
                val height = bounds.height.roundToInt()
                val margin = (8 * ins.targetContext.resources.displayMetrics.density).roundToInt()
                for (y in margin until height - margin) for (x in margin until width - margin) {
                    assertEquals("Frame painted over title in $mode", initial[y * width + x], later[y * width + x])
                }
                val ink = com.cosmicpickle.citychain.ui.theme.citiesSemanticColors(mode).historyLink.toArgb()
                assertTrue("Themed stroke in $mode", later.indices.any { later[it] == ink && initial[it] != ink })
                assertEquals(bounds, hold.fetchSemanticsNode().boundsInWindow)
                assertEquals(start, requests)
                hold.performTouchInput { up() }
                ui.mainClock.advanceTimeByFrame()
                assertArrayEquals(initial, pixels())
                hold.performTouchInput { down(center) }
                ui.mainClock.advanceTimeBy(timeout.value + 100)
                assertEquals(start + 1, requests)
                ui.mainClock.advanceTimeBy(timeout.value)
                hold.performTouchInput { up() }
                assertEquals(start + 1, requests)
            } finally { ui.mainClock.autoAdvance = true }
        }
    }
    @Test fun geoNamesFollowsHistoryThroughScrollAndReveal() = host { scenario ->
        val opened = mutableListOf<String>()
        val history = mutableStateOf((1..8).map {
            PlayedCity("City", LetterRange(0, 1), "US", cityId = it.toString())
        })
        var phase = HistoryPhase.Idle
        scenario.onActivity { activity -> activity.setContent {
            CompositionLocalProvider(LocalHistoryLinkRequest provides { url -> opened.add(url); Unit }) {
                MenuDesignTheme { PositionedCityHistory("links", history.value) { phase = it.phase } }
            }
        } }
        node("move-name-7").performTouchInput { longClick() }
        node("move-name-7").performTouchInput { swipe(center, center + androidx.compose.ui.geometry.Offset(0f, 350f), 250) }
        node("move-name-7").assertIsNotDisplayed()
        node("game-history").performScrollToIndex(0)
        node("move-name-0").performTouchInput { longClick() }
        node("game-history").performScrollToIndex(7)
        ui.mainClock.autoAdvance = false
        try {
            ui.runOnIdle { history.value = history.value + history.value.last().copy(playedName = "Next", cityId = "9") }
            ui.mainClock.advanceTimeUntil(3000) { phase == HistoryPhase.Reveal }
            ui.mainClock.advanceTimeBy(96)
            val withAction = SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)
            ui.onNode(hasText("Next") and withAction).performSemanticsAction(SemanticsActions.OnLongClick)
            ui.runOnIdle { assertEquals(HistoryPhase.Reveal, phase) }
        } finally {
            ui.mainClock.autoAdvance = true
        }
        ui.runOnIdle {
            assertEquals(listOf("8", "1", "9").map { "https://www.geonames.org/$it/" }, opened)
            assertEquals(9, history.value.size)
        }
    }

    @Test fun unavailableBrowserReportsFailureOnce() {
        var failures = 0
        openHistoryLink("https://www.geonames.org/616052/", {
            throw android.content.ActivityNotFoundException()
        }) { failures++ }
        assertEquals(1, failures)
    }

    @Test fun externalMarkPreservesLayoutAndOnlyPaintsFreeSpace() = host { scenario ->
        val mode = mutableStateOf(AppThemeMode.Light)
        val scale = mutableStateOf(1f)
        val linked = mutableStateOf(false)
        val name = mutableStateOf("Andorra la Vella")
        val tight = mutableStateOf(false)
        scenario.onActivity { activity -> activity.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalAppTheme provides mode.value,
                LocalDensity provides Density(density.density, scale.value)) {
                MenuDesignTheme {
                    val style = historyCityStyle()
                    val exact = rememberTextMeasurer().measure(name.value, style, softWrap = false).size.width
                    val width = if (tight.value) with(LocalDensity.current) { exact.toDp() } else 150.dp
                    Box(Modifier.width(width).background(MaterialTheme.colorScheme.surface).testTag("sample")) {
                        val city = PlayedCity(name.value, LetterRange(0, 1), "AD")
                        HistoryDetails(city, style, if (linked.value) ({}) else null) { Modifier.testTag(it) }
                    }
                }
            }
        } }
        fun sample(): Bitmap {
            ui.waitForIdle()
            lateinit var result: Bitmap
            scenario.onActivity { activity ->
                val view = activity.window.decorView
                result = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(android.graphics.Canvas(result))
            }
            return result
        }
        fun compare(expected: String) {
            ui.runOnIdle { linked.value = false }
            var lastTag = "name"
            var line = 1
            while (ui.onAllNodesWithTag("name-line-$line", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()) {
                lastTag = "name-line-${line++}"
            }
            val before = layout(lastTag)
            val bounds = node("sample").fetchSemanticsNode().boundsInWindow
            val label = node(lastTag).fetchSemanticsNode().boundsInWindow
            val last = before.lineCount - 1
            if (!tight.value) {
                assertTrue(line > 1)
                assertEquals("Vella", before.layoutInput.text.text)
            }
            val end = label.left + before.getLineRight(last)
            val plain = sample()
            ui.runOnIdle { linked.value = true }
            val after = layout(lastTag)
            assertEquals(bounds, node("sample").fetchSemanticsNode().boundsInWindow)
            assertEquals(label, node(lastTag).fetchSemanticsNode().boundsInWindow)
            assertEquals(before.size, after.size)
            assertEquals((0..last).map { before.getLineEnd(it) }, (0 until after.lineCount).map { after.getLineEnd(it) })
            val marked = sample()
            try {
                val bg = citiesColors(mode.value).surface.toArgb()
                var changes = 0
                for (y in bounds.top.roundToInt() until bounds.bottom.roundToInt())
                    for (x in bounds.left.roundToInt() until bounds.right.roundToInt()) {
                        val original = plain.getPixel(x, y)
                        if (original == marked.getPixel(x, y)) continue
                        assertEquals("Overlapping ink at $x,$y", bg, original)
                        if (expected == "right") {
                            assertTrue(x >= end.toInt())
                            assertTrue(y >= (label.top + before.getLineTop(last)).toInt())
                        } else assertTrue(x < ceil(end.toDouble()).toInt())
                        changes++
                    }
                assertEquals("$expected, ${mode.value}, ${scale.value}, ${name.value}", expected != "hidden", changes > 0)
            } finally { plain.recycle(); marked.recycle() }
        }
        for (theme in AppThemeMode.entries) for (font in listOf(1f, 1.5f)) {
            ui.runOnIdle { mode.value = theme; scale.value = font }
            compare("right")
        }
        ui.runOnIdle { tight.value = true; name.value = "TEST—" }
        compare("above")
        ui.runOnIdle { name.value = "TESTÉ" }
        compare("hidden")
    }
    @Test fun regionalMetadataAcrossThemesLanguagesAndLargeText() = host { scenario ->
        val mode = mutableStateOf(AppThemeMode.Light)
        val locale = mutableStateOf("ru")
        val names = mapOf("ru" to "Львов", "en" to "Lviv", "uk" to "Львів")
        val context = ins.targetContext
        fun resources(code: String) = context.createConfigurationContext(
            android.content.res.Configuration(context.resources.configuration).apply {
                setLocale(java.util.Locale.forLanguageTag(code))
            }).resources
        scenario.onActivity { activity -> activity.setContent {
            val density = LocalDensity.current
            val name = names.getValue(locale.value)
            CompositionLocalProvider(LocalAppTheme provides mode.value,
                LocalGameLanguage provides GameLanguage.entries.first { it.code == locale.value },
                LocalDensity provides Density(density.density, 1.5f)) {
                MenuDesignTheme {
                    Box(Modifier.width(180.dp).background(MaterialTheme.colorScheme.surface)) {
                        HistoryCityPair(0, PlayedCity(name, LetterRange(0, 1), "UA",
                            CityStatus.RegionalCenter, 999999), historyCityStyle(), { HistoryFrame(0, 0, listOf(HistoryItemFrame(0, 0, 0, 1f))) })
                    }
                }
            }
        } }
        for ((code, name) in names) for (theme in AppThemeMode.entries) {
            ui.runOnIdle { locale.value = code; mode.value = theme }
            val res = resources(code)
            ui.onNode(hasText(name)).assertTextEquals(res.getString(com.cosmicpickle.citychain.R.string.history_region),
                name, "UA", res.getString(com.cosmicpickle.citychain.R.string.history_population, "999999"))
            val number = layout("move-population-0")
            val cityStyle = layout("move-name-0").layoutInput.style
            val caption = layout("move-caption-0")
            val style = caption.layoutInput.style
            assertEquals(style.fontSize, number.layoutInput.style.fontSize)
            assertEquals(style.lineHeight, number.layoutInput.style.lineHeight)
            with(number.layoutInput.density) {
                for ((part, size) in listOf("status" to (cityStyle.fontSize * .5f),
                    "people" to style.fontSize, "country" to style.fontSize)) {
                    val icon = node("move-$part-0").fetchSemanticsNode().size
                    assertEquals(size.roundToPx(), icon.width)
                    assertEquals(icon.width, icon.height)
                }
            }
            assertEquals("990K,", number.layoutInput.text.text)
            assertFalse("$code $theme ${number.size}, paragraph ${number.multiParagraph.width} x ${number.multiParagraph.height}",
                number.hasVisualOverflow)
            val background = citiesColors(theme).surface.toArgb()
            checkBaseline(number, caption, background)
            assertEquals(citiesColors(theme).onSurfaceVariant, number.layoutInput.style.color)
            assertTrue(ColorUtils.calculateContrast(number.layoutInput.style.color.toArgb(), background) >= 4.5)
            val faded = ColorUtils.compositeColors(ColorUtils.setAlphaComponent(
                number.layoutInput.style.color.toArgb(), 230), background)
            assertTrue(ColorUtils.calculateContrast(faded, background) >= 4.5)
        }
    }

    // API 24 can letterbox UiAutomation screenshots after rotation. Use display coordinates.
    private fun screen() = ParcelFileDescriptor.AutoCloseInputStream(
        ins.uiAutomation.executeShellCommand("screencap -p")
    ).use { requireNotNull(android.graphics.BitmapFactory.decodeStream(it)) }

    private fun checkBaseline(number: TextLayoutResult, caption: TextLayoutResult, background: Int) {
        fun box(part: String) = node("move-$part-0").fetchSemanticsNode().boundsInWindow
        val baseline = box("population").top + number.firstBaseline
        assertEquals(baseline, box("caption").top + caption.firstBaseline, 1f)
        ins.uiAutomation.waitForIdle(250, 5000)
        val image = screen()
        try {
            for (part in listOf("people", "country")) {
                val rect = box(part)
                // Compare visible ink, ignoring nearly transparent antialiasing pixels.
                val bottom = (rect.top.roundToInt() until rect.bottom.roundToInt()).last { y ->
                    (rect.left.roundToInt() until rect.right.roundToInt()).any { x ->
                        ColorUtils.calculateContrast(image.getPixel(x, y), background) >= 1.5
                    }
                } + 1
                assertEquals("$part visible bottom", baseline, bottom.toFloat(), 1f)
            }
        } finally { image.recycle() }
    }

    @Test fun metadataMovesTogetherAndRestoresWithoutDuplicateSpeech() = host { scenario ->
        val width = mutableStateOf(300.dp)
        val city = mutableStateOf(PlayedCity("Вена", LetterRange(3, 4), "Австрия", CityStatus.Capital, 1999999))
        scenario.onActivity { activity -> activity.setContent {
            MenuDesignTheme {
                Box(Modifier.width(width.value)) {
                    HistoryCityPair(0, city.value, historyCityStyle(), { HistoryFrame(null, 0, emptyList()) })
                }
            }
        } }
        fun bounds(part: String) = node("move-$part-0").fetchSemanticsNode().boundsInRoot
        fun checkRows() {
            assertTrue(bounds("status").right <= bounds("name").left)
            assertTrue(bounds("name").bottom <= bounds("population").top)
            assertTrue(bounds("people").right <= bounds("population").left)
            assertTrue(bounds("population").right <= bounds("country").left)
            assertTrue(bounds("country").right <= bounds("caption").left)
            assertEquals((bounds("status").left + bounds("name").right) / 2,
                (bounds("people").left + bounds("caption").right) / 2, 1f)
        }
        checkRows()
        assertEquals("1.9M,", layout("move-population-0").layoutInput.text.text)
        assertTrue(layout("move-name-0").layoutInput.text.spanStyles.any { it.start == 3 && it.end == 4 })
        val strings = GameStrings(ins.targetContext, GameLanguage.Russian)
        val status = strings.text(com.cosmicpickle.citychain.R.string.history_capital)
        val count = strings.text(com.cosmicpickle.citychain.R.string.history_population, "1999999")
        ui.onNode(hasText("Вена") and hasText("Австрия")).assertTextEquals(status, "Вена", count, "Австрия")
        val density = layout("move-name-0").layoutInput.density
        val parts = listOf("people", "population", "country", "caption")
        val exact = parts.sumOf { node("move-$it-0").fetchSemanticsNode().size.width } +
            with(density) { 3 * 4.dp.roundToPx() }
        ui.runOnIdle { width.value = with(density) { exact.toDp() } }
        checkRows()
        assertEquals("Австрия", layout("move-caption-0").layoutInput.text.text)
        ui.runOnIdle { width.value = with(density) { (exact - 1).toDp() } }
        checkRows()
        assertEquals("Вена", layout("move-name-0").layoutInput.text.text)
        assertTrue(layout("move-caption-0").layoutInput.text.text.endsWith("..."))
        assertEquals("1.9M,", layout("move-population-0").layoutInput.text.text)
        ui.onNode(hasText("Вена")).assertTextEquals(status, "Вена", count, "Австрия")
        node("move-caption-0").assertTextEquals("Австрия")
        // Verify what Android exposes to screen readers when the visible country is shortened.
        ins.uiAutomation.waitForIdle(250, 5000)
        val accessible = mutableListOf<String>()
        fun collect(node: AccessibilityNodeInfo) {
            node.text?.let { accessible.add(it.toString()) }
            node.contentDescription?.let { accessible.add(it.toString()) }
            for (i in 0 until node.childCount) node.getChild(i)?.let(::collect)
        }
        collect(requireNotNull(ins.uiAutomation.rootInActiveWindow))
        for (value in listOf(status, "Вена", count, "Австрия")) {
            assertEquals("Android accessibility tree: $accessible", 1,
                Regex(Regex.escape(value)).findAll(accessible.joinToString()).count())
        }
        capture("population-wrapped")
        ui.runOnIdle { width.value = 300.dp }
        checkRows()
        assertEquals("Австрия", layout("move-caption-0").layoutInput.text.text)
        val longName = "Петропавловск-Камчатский"
        ui.runOnIdle {
            city.value = city.value.copy(playedName = longName,
                letterRange = LetterRange(longName.lastIndex, longName.length))
        }
        ui.onNode(hasText(longName)).assertTextEquals(status, longName, count, "Австрия")
        assertTrue(bounds("population").top >= bounds("name").bottom)
        assertTrue(bounds("caption").top >= bounds("name-line-1").bottom)
        capture("population-long-name")
        ui.runOnIdle {
            city.value = PlayedCity("Вена", LetterRange(3, 4), "Австрия")
        }
        listOf("status", "population", "people").forEach { node("move-$it-0").assertDoesNotExist() }
        node("move-country-0").assertExists()
        ui.onNode(hasText("Вена")).assertTextEquals("Вена", "Австрия")
    }

    @Test fun fullReferenceMatchesRenderedBoundaryInEveryCatalogue() = host { scenario ->
        val language = mutableStateOf(GameLanguage.Russian)
        val reduction = mutableStateOf(0)
        scenario.onActivity { activity -> activity.setContent {
            MenuDesignTheme {
                val name = requireNotNull(language.value.portraitReference)
                val style = historyCityStyle()
                val density = LocalDensity.current
                val width = rememberTextMeasurer().portraitReferenceWidth(language.value, style,
                    MaterialTheme.typography.bodyMedium, density)
                Box(Modifier.requiredWidth(with(density) { (width - reduction.value).toDp() })) {
                    HistoryCityPair(0, PlayedCity(name, LetterRange(name.lastIndex, name.length),
                        language.value.referenceCountry, CityStatus.Capital, AndorraPopulation, independentAnswer = true),
                        style, { HistoryFrame(null, 0, emptyList()) })
                }
            }
        } }
        for (catalogue in listOf(GameLanguage.Russian, GameLanguage.English, GameLanguage.Ukrainian)) {
            val name = requireNotNull(catalogue.portraitReference)
            val boundary = name.indexOfLast { it == ' ' || it == '-' }
            ui.runOnIdle { language.value = catalogue; reduction.value = 0 }
            assertEquals(name, layout("move-name-0").layoutInput.text.text)
            assertEquals(catalogue.referenceCountry, layout("move-caption-0").layoutInput.text.text)
            assertEquals("20K,", layout("move-population-0").layoutInput.text.text)
            node("move-name-line-1-0").assertDoesNotExist()
            ui.runOnIdle { reduction.value = 1 }
            val first = name.substring(0, boundary + 1).trimEnd()
            assertEquals(first, layout("move-name-0").layoutInput.text.text)
            val last = layout("move-name-line-1-0").layoutInput.text
            assertEquals(name.substring(boundary + 1), last.text)
            assertTrue(last.spanStyles.any { it.start == last.length - 1 && it.end == last.length })
            ui.onAllNodes(hasText(name)).assertCountEquals(1)
            ui.runOnIdle { reduction.value = 0 }
            assertEquals(name, layout("move-name-0").layoutInput.text.text)
            node("move-name-line-1-0").assertDoesNotExist()
        }
    }

    @Test fun singleWordKeepsTheGameLetterAndItsNeighborsTogetherWithoutMarker() = host { scenario ->
        val city = PlayedCity("Ярославль", LetterRange(7, 8), "Россия", cityId = "468902")
        var opens = 0
        scenario.onActivity { activity -> activity.setContent {
            MenuDesignTheme {
                val style = historyCityStyle()
                val width = rememberTextMeasurer().measure(city.playedName, style, softWrap = false).size.width
                Box(Modifier.requiredWidth(with(LocalDensity.current) { (width - 1).toDp() })) {
                    HistoryDetails(city, style, { opens++ }) { Modifier.testTag(it) }
                }
            }
        } }
        assertEquals("Яросла", layout("name").layoutInput.text.text)
        val last = layout("name-line-1").layoutInput.text
        assertEquals("вль", last.text)
        assertTrue(last.spanStyles.any { it.start == 1 && it.end == 2 })
        node("name").assertTextEquals(city.playedName)
        node("name-line-1").performTouchInput { longClick() }
        ui.runOnIdle { assertEquals(1, opens) }
    }

    @Test fun populationOnNewAndOlderMoves() = host { scenario ->
        val mode = mutableStateOf(AppThemeMode.Light)
        val scale = mutableStateOf(1f)
        val capital = PlayedCity("Вена", LetterRange(3, 4), "Австрия", CityStatus.Capital, 1999999)
        val regional = PlayedCity("Львов", LetterRange(4, 5), "Украина", CityStatus.RegionalCenter, 710000)
        scenario.onActivity { activity ->
            activity.snapshot = activity.snapshot.copy(history = listOf(capital))
            activity.setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalAppTheme provides mode.value,
                    LocalDensity provides Density(density.density, scale.value)) {
                    GameContent(activity.snapshot, {}, {}, {}, {}, {}, resize = activity.resizeModel!!.controller)
                }
            }
        }
        node("move-population-0").assertIsDisplayed()
        val originalDensity = layout("move-name-0").layoutInput.density.density
        scenario.onActivity { it.snapshot = it.snapshot.copy(history = listOf(capital, regional)) }
        ui.waitForIdle()
        assertEquals(originalDensity, layout("move-name-1").layoutInput.density.density, .001f)
        for (font in listOf(1f, 1.5f)) for (theme in AppThemeMode.entries) {
            ui.runOnIdle { scale.value = font; mode.value = theme }
            ui.waitForIdle()
            node("move-people-1").assertIsDisplayed()
            assertEquals("710K,", layout("move-population-1").layoutInput.text.text)
            assertEquals(citiesColors(theme).onSurfaceVariant, layout("move-population-1").layoutInput.style.color)
            capture("population-$theme-$font", font)
            node("game-history").performScrollToIndex(0)
            node("move-people-0").assertIsDisplayed()
            node("game-history").performScrollToIndex(1)
        }
    }

    @get:Rule val ui=createEmptyComposeRule()
    private val ins get()=InstrumentationRegistry.getInstrumentation()
    private fun node(tag:String)=ui.onNodeWithTag(tag,useUnmergedTree=true)
    private fun host(fixture:String="three-lines",block:(ActivityScenario<GamePrototypeActivity>)->Unit) {
        ActivityScenario.launch<GamePrototypeActivity>(Intent(ins.targetContext,GamePrototypeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION).putExtra("fixture",fixture)).use {
            node("city-input").assertExists(); ui.waitForIdle(); block(it)
        }
    }
    private fun shell(command:String)=ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(command)).bufferedReader().use{it.readText()}
    private fun capture(name:String,fontScale:Float=1f) {
        ins.waitForIdleSync(); SystemClock.sleep(600)
        val root=File(ins.targetContext.getExternalFilesDir(null),"country-caption-evidence").apply{mkdirs()}
        val image = screen()
        try { File(root,"$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) } }
        finally { image.recycle() }
        val d=ins.targetContext.resources.displayMetrics
        File(root,"$name.json").writeText(JSONObject().put("api",Build.VERSION.SDK_INT).put("widthPx",d.widthPixels)
            .put("heightPx",d.heightPixels).put("dpi",d.densityDpi).put("fontScale",fontScale).put("controlled",true).toString(2))
        shell("mkdir -p /data/local/tmp/country-caption-evidence")
        for(ext in listOf("png","json")) shell("cp ${root.absolutePath}/$name.$ext /data/local/tmp/country-caption-evidence/$name.$ext")
    }
    private fun layout(tag: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        node(tag).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }
    @Test fun longCountryReflowsByWidthAndFontScaleWithFullAccessibleText()=host("country-long") { s ->
        val full = "Южная Георгия и Южные Сандвичевы о-ва"
        node("move-caption-1").assertTextEquals(full)
        val initial = layout("move-caption-1")
        val input = initial.layoutInput
        val measured = androidx.compose.ui.text.TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
        val expected = com.cosmicpickle.citychain.ui.components.shortenWithDots(full) {
            measured.measure(it, input.style, softWrap = false).size.width <= initial.size.width
        }
        assertEquals(expected, input.text.text)
        ui.onAllNodes(hasText("Грютвикен") and hasText(full)).assertCountEquals(1)
        capture("long-country-normal")
        val width = mutableStateOf(200)
        val scale = mutableStateOf(1f)
        s.onActivity { a -> a.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale.value)) {
                MenuDesignTheme { Box(Modifier.requiredWidth(width.value.dp)) { CountryCaption(full, null) { Modifier.testTag(it) } } }
            }
        } }
        ui.waitForIdle()
        val narrow = layout("caption")
        val shown = narrow.layoutInput.text.text
        assertTrue(shown.endsWith("...")); assertFalse(shown.contains('…'))
        assertEquals(1, narrow.lineCount); assertFalse(narrow.didOverflowWidth)
        node("caption").assertTextEquals(full)
        assertEquals(1, node("caption").fetchSemanticsNode().config[SemanticsProperties.Text].size)
        // Verify maximal prefix using the actual Android paragraph/font, not a character-count approximation.
        var nextWidth = 0
        s.onActivity { a -> a.setContent {
            val d = LocalDensity.current
            nextWidth = rememberTextMeasurer().measure(full.take(shown.length - 3 + 1) + "...",
                narrow.layoutInput.style, softWrap = false).size.width
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale.value)) {
                MenuDesignTheme { Box(Modifier.requiredWidth(width.value.dp)) { CountryCaption(full, null) { Modifier.testTag(it) } } }
            }
        } }
        ui.waitForIdle(); assertTrue(nextWidth > narrow.size.width)
        ui.runOnIdle { width.value = 355 }; ui.waitForIdle()
        assertEquals(full, layout("caption").layoutInput.text.text)
        ui.runOnIdle { scale.value = 2f }; ui.waitForIdle()
        assertTrue(layout("caption").layoutInput.text.text.endsWith("..."))
        assertEquals(narrow.layoutInput.style.fontSize, layout("caption").layoutInput.style.fontSize)
        node("caption").assertTextEquals(full)
        s.onActivity { a -> a.setContent {
            val d=LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density,2f)) {
                GameContent(GameFixtures.state("country-long"),{},{},{},{},{},resize=a.resizeModel!!.controller,
                    resizeViewportPx=500,motionOverride=ImeMotion(1000,1000,1000))
            }
        } }
        ui.waitForIdle(); node("game-history").performScrollTo(); node("game-history").performScrollToIndex(1)
        assertTrue(layout("move-caption-1").layoutInput.text.text.endsWith("..."))
        node("move-caption-1").assertTextEquals(full)
        capture("long-country-large-font",2f)
    }
    @Test fun twoPairsAndEmptySingleStatesUseMeasuredHeightAndMergedText()=host { s ->
        val viewport=node("game-history").fetchSemanticsNode().boundsInRoot
        val first=node("move-1").fetchSemanticsNode().boundsInRoot
        val last=node("move-2").fetchSemanticsNode().boundsInRoot
        assertEquals(viewport.height,first.height+last.height,1f)
        assertTrue(first.top>=viewport.top-1 && last.bottom<=viewport.bottom+1)
        node("move-0").assertIsNotDisplayed()
        node("move-caption-1").assertTextEquals("Россия")
        node("move-caption-2").assertTextEquals("Украина")
        ui.onAllNodes(hasText("Днепр") and hasText("Украина")).assertCountEquals(1)
        val layout=mutableListOf<TextLayoutResult>()
        node("move-caption-2").performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layout)}
        assertEquals(14f,layout.single().layoutInput.style.fontSize.value,0f)
        assertEquals(20f,layout.single().layoutInput.style.lineHeight.value,0f)
        val faded=ColorUtils.compositeColors(ColorUtils.setAlphaComponent(0xff646464.toInt(),230),0xffececec.toInt())
        assertTrue(ColorUtils.calculateContrast(faded,0xffececec.toInt())>=4.5)
        capture("two-pairs-closed")
        for(count in listOf(0,1,2)) {
            s.onActivity { it.snapshot=GameFixtures.state("three-lines").copy(sessionId="count-$count",history=GameFixtures.state("three-lines").history.takeLast(count)) }
            ui.waitForIdle()
            assertEquals(viewport.height,node("game-history").fetchSemanticsNode().boundsInRoot.height,1f)
            if(count==0) node("move-caption-0").assertDoesNotExist()
            else node("move-caption-${count-1}").assertIsDisplayed()
        }
    }
    @Test fun manualScrollMessageAndAppendPreserveHistoryAndLetterRange()=host("history-scroll") { s ->
        node("game-history").performScrollToIndex(0); ui.waitForIdle()
        node("move-caption-0").assertIsDisplayed(); capture("manual-history")
        s.onActivity { it.snapshot=it.snapshot.copy(message="Другое сообщение") }; ui.waitForIdle()
        node("move-caption-0").assertIsDisplayed()
        s.onActivity { it.snapshot=it.snapshot.copy(history=it.snapshot.history+PlayedCity("Питер",LetterRange(4,5),"Россия")) }
        ui.waitForIdle(); node("move-caption-11").assertIsDisplayed()
        val annotated=node("move-name-11").fetchSemanticsNode().config[SemanticsProperties.Text].single()
        assertEquals("Питер",annotated.text); assertEquals(4,annotated.spanStyles.single().start); assertEquals(5,annotated.spanStyles.single().end)
        capture("appended-alias")
    }
    @Test fun longNamesAndLargeFontRemainReachable()=host("mixed-lines") { s ->
        node("game-history").performScrollToIndex(0); capture("long-city")
        node("move-name-0").assertTextEquals("Петропавловск-Камчатский")
        s.onActivity { a -> a.setContent {
            val d=LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density,2f)) {
                GameContent(GameFixtures.state("long-content"),{},{},{},{},{},resize=a.resizeModel!!.controller,
                    resizeViewportPx=500,motionOverride=ImeMotion(1000,1000,1000))
            }
        } }
        ui.waitForIdle(); node("city-input").performScrollTo().assertIsDisplayed()
        node("city-submit").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        capture("large-font-input",2f)
        node("game-history").performScrollTo(); node("game-history").performScrollToIndex(0)
        node("move-name-0").assertTextEquals("Петропавловск-Камчатский")
        capture("large-font-history",2f)
    }
}
