package com.cosmicpickle.citychain.design

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.domain.scoring.ScoreBooster
import com.cosmicpickle.citychain.domain.scoring.BoosterRules
import com.cosmicpickle.citychain.ui.game.ActionHistoryRow
import com.cosmicpickle.citychain.ui.game.BoosterRing
import com.cosmicpickle.citychain.ui.game.SurvivalHearts
import com.cosmicpickle.citychain.ui.game.GameContent
import com.cosmicpickle.citychain.ui.game.PositionedCityHistory
import com.cosmicpickle.citychain.ui.game.PlayedCity
import com.cosmicpickle.citychain.ui.game.HistoryEntry
import com.cosmicpickle.citychain.ui.game.LocalHistoryLinkRequest
import com.cosmicpickle.citychain.ui.game.LandscapeSummary
import com.cosmicpickle.citychain.ui.game.PlayedHistoryAction
import com.cosmicpickle.citychain.ui.localization.GameStrings
import com.cosmicpickle.citychain.ui.localization.LocalGameLanguage
import com.cosmicpickle.citychain.ui.theme.CityGameTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SurvivalPresentationTest {
    private val duration = object : MotionDurationScale { override var scaleFactor by mutableFloatStateOf(1f) }
    @get:Rule val ui = createComposeRule(effectContext = duration)

    @Test fun localizedModeAndAccessibleLivesAndCountdown() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val labels = mapOf(GameLanguage.English to "Survival", GameLanguage.Russian to "Выживание",
            GameLanguage.Ukrainian to "Виживання")
        for ((language, label) in labels) assertEquals(label, GameStrings(context, language).difficulty(Difficulty.Medium))
        val rules = ScoreBooster(survival = true).active(true, 0)
        ui.setContent {
            CompositionLocalProvider(LocalGameLanguage provides GameLanguage.English) {
                CityGameTheme {
                    Column {
                        SurvivalHearts(SurvivalState(2, 3, 5))
                        BoosterRing(rules.active(false, 16_000_000_000L), { 0L },
                            MaterialTheme.typography.titleLarge, Modifier.size(64.dp))
                        ActionHistoryRow(0, PlayedAction(GameAction.Joker, 1, 'a', origin = HistoryActionOrigin.LifeLost))
                    }
                }
            }
        }
        ui.onNodeWithTag("survival-lives").assertContentDescriptionEquals("Lives: 2").assertIsDisplayed()
        ui.onNodeWithTag("score-booster").assertContentDescriptionEquals("Time remaining: 9 sec").assertIsDisplayed()
        ui.onNodeWithTag("move-action-0").assertContentDescriptionEquals("Life lost. Any starting letter after A.")
    }

    @Test fun correctedHeartsWrapFiveSlotsWithoutMovingWhenLifeIsLost() {
        val lives = mutableStateOf(5)
        val mode = mutableStateOf(com.cosmicpickle.citychain.data.settings.AppThemeMode.Notebook)
        ui.setContent {
            CityGameTheme(mode.value) {
                Column {
                    SurvivalHearts(SurvivalState(lives.value, 5, 5))
                    SurvivalHearts(SurvivalState(lives.value, 5, 5), compact = true)
                }
            }
        }
        fun checkSize() {
            val rows = ui.onAllNodesWithTag("survival-lives")
            rows[0].assertHeightIsEqualTo(20.dp).assertWidthIsEqualTo(112.dp)
            rows[1].assertHeightIsEqualTo(17.dp).assertWidthIsEqualTo(97.dp)
        }
        checkSize()
        ui.runOnIdle { lives.value = 2 }
        for (theme in com.cosmicpickle.citychain.data.settings.AppThemeMode.entries) {
            ui.runOnIdle { mode.value = theme }
            checkSize()
        }
    }

    @Test fun scoreAndHeartsHaveTheSameSmallGapAfterLifeLoss() {
        val lives = mutableStateOf(3)
        ui.setContent {
            CityGameTheme {
                GameContent(GameFixtures.state("ready").copy(survival = SurvivalState(lives.value, 3, 5)),
                    {}, {}, {}, {}, {}, scoreTarget = 5000, booster = ScoreBooster(survival = true))
            }
        }
        fun checkGap() {
            val score = ui.onNodeWithTag("game-score").fetchSemanticsNode()
            val hearts = ui.onNodeWithTag("survival-lives").fetchSemanticsNode()
            val gap = hearts.boundsInRoot.top - score.boundsInRoot.bottom
            assertEquals(2f * hearts.layoutInfo.density.density, gap, 1f)
        }
        checkGap()
        ui.runOnIdle { lives.value = 2 }
        checkGap()
    }

    @Test fun fadedHistoryPreservesLongPressAndAccessToEarlierCities() {
        val cities = (1..8).map { PlayedCity("City $it", LetterRange(0, 1), "US", cityId = it.toString()) }
        val opened = mutableListOf<String>()
        val history = mutableStateOf<List<HistoryEntry>>(cities.take(1))
        ui.setContent {
            CompositionLocalProvider(LocalHistoryLinkRequest provides { url -> opened.add(url); Unit }) {
                CityGameTheme { PositionedCityHistory("fade", history.value, fadeTop = true) {} }
            }
        }
        ui.onNodeWithTag("move-name-0", useUnmergedTree = true).performTouchInput { longClick() }
        ui.runOnIdle { history.value = cities }
        ui.waitUntil(20000) { ui.onAllNodesWithTag("move-name-7", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("move-name-7", useUnmergedTree = true).performTouchInput { longClick() }
        ui.onNodeWithTag("game-history").performScrollToIndex(0)
        ui.onNodeWithTag("move-name-0", useUnmergedTree = true).performTouchInput { longClick() }
        ui.runOnIdle { assertEquals(listOf("1", "8", "1").map { "https://www.geonames.org/$it/" }, opened) }
    }

    @Test fun countdownHeartbeatFramesStayInsideRing() {
        val rules = BoosterRules()
        fun timer(seconds: Int, running: Boolean = true) = ScoreBooster.restore(rules,
            ScoreBooster.Remaining(seconds * 2000L, 0), true).active(running, 0)
        var booster by mutableStateOf(timer(25))
        var theme by mutableStateOf(AppThemeMode.Light)
        ui.setContent {
            CityGameTheme(theme) {
                Column {
                    BoosterRing(booster, { 0L }, MaterialTheme.typography.titleLarge.copy(fontSize = 44.8.sp, lineHeight = 56.sp), Modifier.size(72.dp))
                    BoosterRing(booster, { 0L }, MaterialTheme.typography.titleMedium.copy(fontSize = 28.sp, lineHeight = 29.sp), Modifier.size(24.dp))
                }
            }
        }
        ui.waitForIdle()
        // The system screenshot can still contain the launcher while the test Activity enters.
        // Give the real window transition time to finish before freezing the Compose clock.
        Thread.sleep(800)
        val large = ui.onAllNodesWithTag("score-booster")[0]
        val compact = ui.onAllNodesWithTag("score-booster")[1]
        val initialBounds = listOf(large, compact).map { it.fetchSemanticsNode().boundsInWindow }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val folder = java.io.File(instrumentation.targetContext.getExternalFilesDir(null), "survival-mode-ui-correction").apply { mkdirs() }
        fun capture(name: String, urgent: Boolean): List<Int> {
            ui.waitForIdle()
            val image = android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("screencap -p")).use {
                requireNotNull(android.graphics.BitmapFactory.decodeStream(it))
            }
            try {
                java.io.File(folder, "$name.png").outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                val ink = if (urgent) {
                    if (theme == AppThemeMode.Dark) 0xFF7774 else 0xB3261E
                } else when (theme) {
                    AppThemeMode.Light -> 0x434343
                    AppThemeMode.Dark -> 0xE2DFDA
                    AppThemeMode.Notebook -> 0x173E68
                }
                return initialBounds.map { bounds ->
                    val radius = minOf(bounds.width, bounds.height) * .38f
                    var pixels = 0
                    for (y in (bounds.center.y - radius).toInt()..(bounds.center.y + radius).toInt()) {
                        for (x in (bounds.center.x - radius).toInt()..(bounds.center.x + radius).toInt()) {
                            val dx = x - bounds.center.x
                            val dy = y - bounds.center.y
                            if (dx * dx + dy * dy <= radius * radius && (image.getPixel(x, y) and 0xffffff) == ink) pixels++
                        }
                    }
                    pixels
                }
            } finally { image.recycle() }
        }
        ui.mainClock.autoAdvance = false
        try {
            fun advance(ms: Long) { ui.mainClock.advanceTimeBy(ms); ui.waitForIdle() }
            for ((before, after) in listOf(25 to 24, 11 to 10, 10 to 9, 9 to 8, 2 to 1)) {
                ui.runOnUiThread { booster = timer(before) }; advance(240)
                ui.runOnUiThread { booster = timer(after) }
                val frames = (1..5).map { frame ->
                    advance(16)
                    capture("pulse-$before-$after-$frame", after < 10)
                }
                advance(240)
                val rest = capture("rest-$after", after < 10)
                for (index in rest.indices) {
                    if (after < 10) {
                        assertTrue("No pulse for $before->$after, ring $index: $frames vs $rest", frames.maxOf { it[index] } > rest[index])
                    } else assertTrue("Unexpected pulse for $before->$after: $frames vs $rest", frames.all { it[index] == rest[index] })
                }
                assertEquals(initialBounds, listOf(large, compact).map { it.fetchSemanticsNode().boundsInWindow })
                ui.runOnUiThread { booster = timer(after) }; advance(32)
                assertEquals(rest, capture("same-$after", after < 10))
            }
            ui.runOnUiThread { booster = timer(9) }; advance(240)
            ui.runOnUiThread { booster = timer(25) }; advance(32)
            val reset = capture("reset-25", false)
            ui.runOnUiThread { booster = timer(30) }; advance(32)
            ui.onAllNodesWithContentDescription("Множитель очков ×2").assertCountEquals(2)
            val multiplier = capture("multiplier-2", false)
            advance(240)
            assertEquals(multiplier, capture("multiplier-2-rest", false))
            ui.runOnUiThread { booster = timer(25) }; advance(32)
            assertEquals(reset, capture("from-multiplier-25", false))
            ui.runOnUiThread { booster = timer(25, running = false) }; advance(240)
            assertEquals(reset, capture("paused-25", false))
            ui.runOnUiThread { booster = timer(0) }; advance(32)
            val zero = capture("zero", false)
            advance(240)
            assertEquals(zero, capture("zero-rest", false))
            ui.runOnUiThread { booster = timer(9) }; advance(240)
            ui.runOnUiThread { duration.scaleFactor = 0f; booster = timer(8) }; advance(16)
            val disabled = capture("disabled-8", true)
            advance(240)
            assertEquals(disabled, capture("disabled-rest-8", true))
            ui.runOnUiThread { duration.scaleFactor = 1f; booster = timer(9, running = false) }; advance(240)
            for (mode in AppThemeMode.entries) {
                ui.runOnUiThread { theme = mode }; advance(240)
                val themed = capture("theme-${mode.code}-9", true)
                assertTrue(themed.all { it > 0 })
                advance(240)
                assertEquals(themed, capture("theme-${mode.code}-9-rest", true))
                ui.runOnUiThread { booster = timer(10, running = false) }; advance(240)
                val calm = capture("theme-${mode.code}-10", false)
                assertTrue(calm.all { it > 0 })
                ui.runOnUiThread { booster = timer(9, running = false) }; advance(240)
                assertEquals(themed, capture("theme-${mode.code}-paused-9", true))
            }
        } finally { ui.mainClock.autoAdvance = true }
    }

    @Test fun compactSummaryReservesFiveLivesAndAlignsAllRows() {
        var state by mutableStateOf(SurvivalState(3, 3, 5))
        var message by mutableStateOf("Well done!")
        var action by mutableStateOf<PlayedHistoryAction?>(null)
        var hint by mutableStateOf(false)
        var clicks = 0
        var theme by mutableStateOf(com.cosmicpickle.citychain.data.settings.AppThemeMode.Notebook)
        var language by mutableStateOf(GameLanguage.English)
        val city = PlayedCity("Andorra la Vella", LetterRange(14, 15), "AD")
        val booster = ScoreBooster(survival = true)
        ui.setContent {
            CompositionLocalProvider(LocalGameLanguage provides language) {
                CityGameTheme(theme) {
                    Column(Modifier.width(250.dp)) {
                        LandscapeSummary(city, 1200, 5000, { .24f }, action, message,
                            applyHint = if (hint) ({ clicks++ }) else null, survival = state, booster = booster)
                    }
                }
            }
        }
        fun bounds(tag: String) = ui.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        val initialScore = bounds("game-score")
        val initialRing = bounds("score-booster")
        val initialMessage = bounds("game-message")
        fun checkGeometry(tag: String) {
            val score = bounds("game-score")
            val ring = bounds("score-booster")
            val hearts = bounds("survival-lives")
            val feedback = bounds(tag)
            val entry = bounds("landscape-summary-entry")
            ui.onNodeWithTag("survival-lives-reserved").assertWidthIsEqualTo(97.dp)
            ui.onNodeWithTag(tag).assertHeightIsEqualTo(24.dp)
            assertEquals(initialScore, score)
            assertEquals(initialRing, ring)
            assertEquals(initialMessage, feedback)
            assertEquals(score.center.y, ring.center.y, 1f)
            assertEquals(hearts.center.y, feedback.center.y, 1f)
            assertEquals(score.center.y - entry.center.y, feedback.center.y - score.center.y, 1f)
            assertEquals(entry.center.x, feedback.center.x, 1f)
            val density = ui.onNodeWithTag("survival-lives").fetchSemanticsNode().layoutInfo.density.density
            assertEquals(2f * density, hearts.top - score.bottom, 1f)
            assertEquals(4f * density, ring.left - score.right, 1f)
            assertTrue(feedback.left >= hearts.right && feedback.right <= ring.left)
        }
        for (slots in 3..5) {
            ui.runOnIdle { state = SurvivalState(slots, slots, 5) }
            checkGeometry("game-message")
            ui.runOnIdle { state = SurvivalState(slots - 1, slots, 5) }
            checkGeometry("game-message")
        }
        for ((mode, locale) in com.cosmicpickle.citychain.data.settings.AppThemeMode.entries.zip(GameLanguage.entries)) {
            ui.runOnIdle { theme = mode; language = locale; message = "" }
            checkGeometry("game-message")
        }
        ui.runOnIdle {
            action = PlayedHistoryAction(PlayedAction(GameAction.Joker, 1, 'a', origin = HistoryActionOrigin.LifeLost))
            message = "Maybe Villanueva de la Cañada?"
            hint = true
        }
        checkGeometry("game-hint")
        ui.onNodeWithText(message).assertExists()
        ui.onNodeWithTag("game-hint").performClick()
        ui.runOnIdle { assertEquals(1, clicks) }
    }
}
