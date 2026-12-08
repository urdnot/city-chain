package com.cosmicpickle.citychain.design

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.data.settings.*
import com.cosmicpickle.citychain.ui.game.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class LandscapeGamePresentationTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val ins get() = InstrumentationRegistry.getInstrumentation()
    private fun node(tag: String) = ui.onNodeWithTag(tag, useUnmergedTree = true)
    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(command))
        .bufferedReader().use { it.readText().trim() }
    private fun rotate(s: ActivityScenario<GamePrototypeActivity>, landscape: Boolean) {
        s.onActivity { it.requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        ui.waitUntil(10000) {
            var ready = false
            s.onActivity { ready = it.resources.configuration.orientation == if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT }
            ready
        }
        ins.waitForIdleSync(); SystemClock.sleep(500); ui.waitForIdle()
    }
    private fun host(block: (ActivityScenario<GamePrototypeActivity>) -> Unit) {
        ActivityScenario.launch<GamePrototypeActivity>(Intent(ins.targetContext, GamePrototypeActivity::class.java)
            .putExtra("fixture", "hint")
            .putExtra("previewOrientation", ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)).use { s -> rotate(s, true); block(s) }
    }
    private fun ime(s: ActivityScenario<GamePrototypeActivity>): Boolean {
        var shown = false
        s.onActivity { shown = ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == true }
        return shown
    }
    private fun capture(s: ActivityScenario<GamePrototypeActivity>, name: String, scale: Float = 1f, controlled: Boolean = false) {
        ui.waitForIdle(); SystemClock.sleep(500)
        val iteration = InstrumentationRegistry.getArguments().getString("iteration") ?: "001"
        val evidence = "landscape-game-$iteration"
        val dir = File(ins.targetContext.getExternalFilesDir(null), evidence).apply { mkdirs() }
        val bitmap = ins.uiAutomation.takeScreenshot()
        val imeVisible = ime(s)
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        s.onActivity { a ->
            val c = a.resources.configuration; val d = a.resources.displayMetrics
            File(dir, "$name.json").writeText(JSONObject().put("iteration", iteration.toInt()).put("fixture", name)
                .put("api", Build.VERSION.SDK_INT).put("widthPx", bitmap.width).put("heightPx", bitmap.height)
                .put("densityDpi", d.densityDpi).put("screenWidthDp", c.screenWidthDp).put("screenHeightDp", c.screenHeightDp)
                .put("fontScale", scale).put("orientation", c.orientation).put("controlledViewport", controlled)
                .put("imeVisible", imeVisible).toString(2))
        }
        shell("mkdir -p /data/local/tmp/$evidence")
        for (ext in listOf("png", "json")) shell("cp ${dir.absolutePath}/$name.$ext /data/local/tmp/$evidence/$name.$ext")
    }
    private fun geometry() {
        val history = node("game-history").fetchSemanticsNode().boundsInRoot
        val score = node("game-score").fetchSemanticsNode().boundsInRoot
        val input = node("game-input-row").fetchSemanticsNode().boundsInRoot
        val density = ins.targetContext.resources.displayMetrics.density
        val feedback = node("game-feedback").fetchSemanticsNode().boundsInRoot
        val length = node("chain-length").fetchSemanticsNode().boundsInRoot
        assertEquals(score.center.x, feedback.center.x, 1f)
        assertTrue(length.right <= feedback.left)
        assertEquals(history.top, score.top, 1f)
        assertEquals(history.width, score.width, 1f)
        assertEquals(16 * density, score.left - history.right, 2f)
        assertEquals(history.left, input.left, 1f); assertEquals(score.right, input.right, 1f)
        assertTrue(input.top >= history.bottom)
        node("city-submit").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    }
    @Test fun realImeGeometryHintAndPortraitRoundTrip() {
        val previous = shell("settings get secure show_ime_with_hard_keyboard")
        try {
            shell("settings put secure show_ime_with_hard_keyboard 1")
            host { s ->
                geometry(); capture(s, "landscape-closed-A")
                lateinit var cache: PreviewImeCache
                s.onActivity {
                    cache = it.resizeModel!!.cache
                    cache.imeCache.value = ImeCacheState(true, ImeLayoutCache(700, 900))
                }
                val old = cache.imeCache.value.heights
                val writes = cache.writes.size
                node("city-input").performClick(); ui.waitUntil(10000) { ime(s) }
                node("city-input").assertIsDisplayed()
                capture(s, "landscape-open-C")
                node("game-hint").performScrollTo().performClick()
                node("city-input").assertTextContains("Рыбинск")
                assertEquals(androidx.compose.ui.text.TextRange(7), node("city-input").fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
                assertTrue(ime(s)); s.onActivity { assertEquals("Hint", it.lastEvent) }
                assertEquals(old, cache.imeCache.value.heights); assertEquals(writes, cache.writes.size)
                Espresso.pressBack(); ui.waitUntil(10000) { !ime(s) }
                capture(s, "landscape-closed-restored-A")
                rotate(s, false)
                capture(s, "portrait-control")
                assertEquals(old, cache.imeCache.value.heights); assertEquals(writes, cache.writes.size)
                node("city-input").assertTextContains("Рыбинск")
            }
        } finally { shell(if (previous == "null") "settings delete secure show_ime_with_hard_keyboard" else "settings put secure show_ime_with_hard_keyboard $previous") }
    }
    @Test fun cacheIsNeverReadAndLargeFeedbackAndHistoryRemainScrollable() = host { s ->
        val port = object : ImeLayoutCachePort {
            override val imeCache: StateFlow<ImeCacheState> get() = error("Landscape must not read cache")
            override fun observeImeHeight(heightPx: Int, acceptedBaseHeightPx: Int?) = error("Landscape must not write cache")
        }
        val controller = StableImeController(port)
        var large by mutableStateOf(false)
        var small by mutableStateOf(false)
        var state by mutableStateOf(GameFixtures.state("country-long").copy(history = GameFixtures.state("history-scroll").history +
            GameFixtures.state("country-long").history, hint = "Петропавловск-Камчатский", draft = "Текст"))
        s.onActivity { a -> a.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, if (large) 2f else 1f)) {
                GameContent(state, { state = state.copy(draft = it) }, {}, {}, {}, {}, resize = controller,
                    resizeViewportPx = if (small) with(d) { 140.dp.roundToPx() } else null)
            }
        } }
        ui.waitForIdle(); geometry(); capture(s, "landscape-long-A")
        val longCity = "Петропавловск-Камчатский-Сан-Хосе-де-лос-Арройос"
        ui.runOnIdle { state = state.copy(history = state.history.dropLast(1) + PlayedCity(longCity,
            com.cosmicpickle.citychain.domain.model.LetterRange(longCity.lastIndex, longCity.length), "Соединённое Королевство Великобритании и Северной Ирландии")) }
        val cityLayout = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        node("move-name-${state.history.lastIndex}").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(cityLayout) }
        assertTrue(cityLayout.single().lineCount > 1)
        capture(s, "landscape-wrapped-city-A")
        ui.runOnIdle { large = true; small = true; state = state.copy(statusMessage = "Длинное сообщение приложения для проверки переноса и доступности действий", canRetry = true) }
        val captionLayout = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        node("move-caption-${state.history.lastIndex}").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(captionLayout) }
        assertTrue(captionLayout.single().layoutInput.text.text.endsWith("..."))
        node("city-submit").performScrollTo().assertIsDisplayed()
        capture(s, "landscape-font2-C-input", 2f, true)
        node("game-score").performScrollTo().assertIsDisplayed()
        capture(s, "landscape-font2-C-score", 2f, true)
        node("game-hint").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Повторить действие").performScrollTo().assertIsDisplayed()
        node("game-history").performScrollTo()
        node("game-history").performScrollToIndex(0)
        node("landscape-game-body").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, -10000f) }
        node("move-0").assertIsDisplayed()
        ui.runOnIdle { state = state.copy(history = state.history + PlayedCity("Рим", com.cosmicpickle.citychain.domain.model.LetterRange(2, 3))) }
        node("move-${state.history.lastIndex}").assertExists()
    }

    @Test fun rotationBeforeOpenObservationKeepsPortraitPair() = host { s ->
        rotate(s, false)
        lateinit var cache: PreviewImeCache
        s.onActivity { a ->
            cache = a.resizeModel!!.cache
            cache.imeCache.value = ImeCacheState(true, ImeLayoutCache(700, 900))
        }
        val writes = cache.writes.size
        // Queue an open observation and a configuration change in the same main turn.
        s.onActivity { a ->
            a.resizeIme = true; a.resizeHeightPx = 700; a.motionOverride = ImeMotion(1, 1, 1)
            a.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        rotate(s, true)
        assertEquals(ImeLayoutCache(700, 900), cache.imeCache.value.heights)
        assertEquals(writes, cache.writes.size)
        rotate(s, false)
        assertEquals(ImeLayoutCache(700, 900), cache.imeCache.value.heights)
        assertEquals(writes, cache.writes.size)
    }
}
