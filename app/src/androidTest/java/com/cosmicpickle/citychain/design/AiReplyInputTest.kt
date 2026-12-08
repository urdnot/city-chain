package com.cosmicpickle.citychain.design

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import kotlin.math.roundToInt
import android.os.ParcelFileDescriptor
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.ui.game.*
import com.cosmicpickle.citychain.ui.localization.*
import com.cosmicpickle.citychain.ui.theme.LocalAppTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class AiReplyInputTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val ins get() = InstrumentationRegistry.getInstrumentation()
    private fun node(tag: String) = ui.onNodeWithTag(tag, true)
    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
        ins.uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText().trim() }

    @Test fun hintGlassAndFiveRaysFollowThemeAndFadeTogether() {
        ActivityScenario.launch<GamePrototypeActivity>(Intent(ins.targetContext, GamePrototypeActivity::class.java)).use { scenario ->
            var theme by mutableStateOf(AppThemeMode.Light)
            var waiting by mutableStateOf(false)
            scenario.onActivity { activity -> activity.setContent {
                CompositionLocalProvider(LocalAppTheme provides theme) {
                    GameContent(GameContentState("bulb", emptyList(), 100, requiredLetter = "а",
                        canEdit = !waiting, canSubmit = !waiting, awaitingAiReply = waiting),
                        {}, {}, {}, {}, {}, onCityHint = {}, resize = activity.resizeModel!!.controller)
                }
            } }
            for (mode in AppThemeMode.entries) {
                val (glass, ink, paper) = when (mode) {
                    AppThemeMode.Light -> Triple(0xFFD54F, 0x000000, 0xFFFFFF)
                    AppThemeMode.Dark -> Triple(0xFFE082, 0xFFFFFF, 0x000000)
                    AppThemeMode.Notebook -> Triple(0xFFDA66, 0x173E68, 0xF8FBFF)
                }
                for (dim in listOf(false, true)) {
                    ui.runOnIdle { theme = mode; waiting = dim }
                    ui.waitForIdle()
                    fun expected(rgb: Int) = androidx.core.graphics.ColorUtils.blendARGB(
                        paper or Color.BLACK, rgb or Color.BLACK, if (dim) .38f else 1f)
                    fun matches(actual: Int, target: Int) = (0..16 step 8).all { shift ->
                        kotlin.math.abs(((actual shr shift) and 255) - ((target shr shift) and 255)) <= 6
                    }
                    // The system screenshot may lag behind Compose during IME movement.
                    // Wait for both frame edges, then check the artwork independently.
                    lateinit var image: Bitmap
                    ui.waitUntil(5000) {
                        val frame = node("city-hint-frame").assertIsDisplayed().fetchSemanticsNode().boundsInWindow
                        // API 24 UiAutomation.takeScreenshot can letterbox a rotated tablet.
                        // screencap preserves the display coordinates used by boundsInWindow.
                        val screen = ParcelFileDescriptor.AutoCloseInputStream(
                            ins.uiAutomation.executeShellCommand("screencap -p")
                        ).use { BitmapFactory.decodeStream(it) } ?: return@waitUntil false
                        if (frame.left < 0 || frame.top < 0 || frame.right > screen.width || frame.bottom > screen.height) {
                            screen.recycle()
                            return@waitUntil false
                        }
                        image = Bitmap.createBitmap(screen, frame.left.roundToInt(), frame.top.roundToInt(),
                            frame.width.roundToInt(), frame.height.roundToInt())
                        screen.recycle()
                        // At fractional densities the 2 dp stroke can straddle a pixel boundary.
                        val stroke = (image.width / 20f).roundToInt()
                        val ready = listOf(0, image.height - stroke).all { edge ->
                            (edge until edge + stroke).any { y ->
                                matches(image.getPixel(image.width / 2, y), expected(ink))
                            }
                        }
                        if (!ready) image.recycle()
                        ready
                    }
                    try {
                        if (InstrumentationRegistry.getArguments().getString("captureBulb") == "true") {
                            val config = ins.targetContext.resources.configuration
                            android.util.Log.i("HintIcon", "$mode dim=$dim orientation=${config.orientation} " +
                                "dpi=${config.densityDpi} frame=${image.width}x${image.height}")
                            File(ins.targetContext.getExternalFilesDir(null), "bulb-$mode-$dim.png").outputStream().use {
                                image.compress(Bitmap.CompressFormat.PNG, 100, it)
                            }
                        }
                        // Coordinates relative to the center, in units of the 40 dp frame.
                        val scale = image.width / 40f
                        for (x in listOf(0, image.width - 1)) {
                            for (y in listOf(0, image.height - 1)) {
                                assertEquals("$mode dim=$dim corner ($x,$y)", mode != AppThemeMode.Notebook,
                                    matches(image.getPixel(x, y), expected(ink)))
                            }
                        }
                        fun checkColor(x: Float, y: Float, rgb: Int) {
                            val target = expected(rgb)
                            val cx = (image.width / 2f + x * scale).toInt()
                            val cy = (image.height / 2f + y * scale).toInt()
                            // Allow raster rounding and small differences in alpha compositing.
                            val match = (-1..1).any { dx -> (-1..1).any { dy ->
                                matches(image.getPixel(cx + dx, cy + dy), target)
                            } }
                            assertTrue("$mode dim=$dim at ($x,$y), expected ${target.toUInt().toString(16)}", match)
                        }
                        checkColor(0f, -2.5f, glass)
                        checkColor(0f, -9.5f, ink)
                        checkColor(0f, 7.5f, ink)
                        checkColor(0f, -14.9f, ink)
                        for (side in listOf(-1f, 1f)) {
                            checkColor(side * 8.8f, -11.3f, ink)
                            checkColor(side * 12.4f, -2.5f, ink)
                        }
                    } finally { image.recycle() }
                }
            }
        }
    }

    @Test fun validationKeepsColorsUntilReplyAndBlocksBothSubmissionPaths() {
        val old = shell("settings get secure show_ime_with_hard_keyboard")
        try {
            shell("settings put secure show_ime_with_hard_keyboard 1")
            ActivityScenario.launch<GamePrototypeActivity>(Intent(ins.targetContext, GamePrototypeActivity::class.java)).use { scenario ->
                val ready = GameContentState("validation", emptyList(), 100, draft = "Test", requiredLetter = "a")
                var state by mutableStateOf(ready)
                var theme by mutableStateOf(AppThemeMode.Light)
                var submits = 0
                var hints = 0
                scenario.onActivity { activity -> activity.setContent {
                    CompositionLocalProvider(LocalGameLanguage provides GameLanguage.English,
                        LocalGamePresentation provides GamePresentationProfiles.production.require(GameLanguage.English),
                        LocalAppTheme provides theme) {
                        GameContent(state, { state = state.copy(draft = it) }, {
                            submits++
                            state = ready.copy(canEdit = false, canSubmit = false)
                        }, {}, {}, {}, onCityHint = { hints++ })
                    }
                } }
                fun keyboard(): Boolean {
                    var shown = false
                    scenario.onActivity { shown = ViewCompat.getRootWindowInsets(it.window.decorView)
                        ?.isVisible(WindowInsetsCompat.Type.ime()) == true }
                    return shown
                }
                val tags = listOf("city-input", "city-submit", "city-hint")
                fun bounds() = tags.associateWith {
                    node(if (it == "city-hint") "city-hint-frame" else it).fetchSemanticsNode().boundsInWindow
                }
                fun pixels(): Map<String, List<Int>> {
                    ui.waitForIdle()
                    // Let touch feedback settle. Sample the clear action and right outline away from the caret.
                    android.os.SystemClock.sleep(550)
                    val areas = bounds()
                    val image = ins.uiAutomation.takeScreenshot()
                    return try {
                        areas.mapValues { (tag, rect) ->
                            val left = (if (tag == "city-input") rect.right - rect.width / 4 else rect.left).toInt()
                            val w = rect.right.toInt() - left
                            val h = rect.height.toInt()
                            IntArray(w * h).also { image.getPixels(it, 0, w, left, rect.top.toInt(), w, h) }.toList()
                        }
                    } finally { image.recycle() }
                }
                for (mode in listOf(AppThemeMode.Light, AppThemeMode.Dark)) {
                    ui.runOnIdle { theme = mode }
                    node("city-input").performClick()
                    ui.waitUntil(5000) { keyboard() }
                    val normal = pixels()
                    val geometry = bounds()
                    val before = submits
                    fun locked() {
                        node("city-input").assertIsFocused().assertIsNotEnabled()
                        node("city-hint").assertIsNotEnabled().performTouchInput { click() }
                        node("city-submit").assertIsNotEnabled().performTouchInput { click() }
                        shell("input text blocked")
                        node("city-input").assertTextContains("Test")
                        assertEquals(0, hints)
                        assertTrue(keyboard())
                        assertEquals(geometry, bounds())
                    }
                    fun compare(dim: Boolean) {
                        val actual = pixels()
                        for (tag in tags) assertEquals("$mode $tag unchanged", !dim, normal[tag] == actual[tag])
                    }
                    node("city-submit").performClick()
                    locked()
                    compare(false)
                    ui.runOnIdle { state = ready } // rejected
                    compare(false)
                    node("city-input").performImeAction()
                    locked()
                    compare(false)
                    ui.runOnIdle { state = ready.copy(canEdit = false, canSubmit = false, awaitingAiReply = true) }
                    locked()
                    compare(true)
                    ui.runOnIdle { state = ready }
                    compare(false)
                    tags.forEach { node(it).assertIsEnabled() }
                    assertEquals(before + 2, submits)
                }
            }
        } finally {
            shell(if (old == "null") "settings delete secure show_ime_with_hard_keyboard"
                else "settings put secure show_ime_with_hard_keyboard $old")
        }
    }
    private fun checkNotebookLetter(waiting: Boolean) {
        val bounds = node("city-input-label").assertIsDisplayed().fetchSemanticsNode().boundsInWindow
        val expected = androidx.core.graphics.ColorUtils.blendARGB(
            0xFFF8FBFF.toInt(), 0xFFAD4700.toInt(), if (waiting) .38f else 1f)
        ui.waitUntil(5000) {
            val image = ParcelFileDescriptor.AutoCloseInputStream(
                ins.uiAutomation.executeShellCommand("screencap -p")
            ).use { BitmapFactory.decodeStream(it) } ?: return@waitUntil false
            try {
                val found = (bounds.top.toInt() until bounds.bottom.toInt()).any { y ->
                    (bounds.left.toInt() until bounds.right.toInt()).any { x ->
                        val pixel = image.getPixel(x, y)
                        (0..16 step 8).all { shift ->
                            kotlin.math.abs(((pixel shr shift) and 255) - ((expected shr shift) and 255)) <= 4
                        }
                    }
                }
                if (found) {
                    val dir = File(ins.targetContext.getExternalFilesDir(null), "ai-reply-input").apply { mkdirs() }
                    File(dir, "notebook-waiting-$waiting.png").outputStream().use {
                        image.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                }
                found
            } finally { image.recycle() }
        }
    }

    @Test fun waitingKeepsLetterFocusKeyboardAndGeometryAcrossLanguagesAndThemes() {
        val oldSetting = shell("settings get secure show_ime_with_hard_keyboard")
        try {
            shell("settings put secure show_ime_with_hard_keyboard 1")
            ActivityScenario.launch<GamePrototypeActivity>(Intent(ins.targetContext, GamePrototypeActivity::class.java)).use { scenario ->
                var state by mutableStateOf(GameContentState("ai-input", emptyList(), 100, draft = "Test", requiredLetter = "a"))
                var language by mutableStateOf(GameLanguage.Russian)
                var theme by mutableStateOf(AppThemeMode.Light)
                var submissions = 0
                scenario.onActivity { activity -> activity.setContent {
                    CompositionLocalProvider(LocalGameLanguage provides language,
                        LocalGamePresentation provides GamePresentationProfiles.production.require(language),
                        LocalAppTheme provides theme) {
                        GameContent(state, { state = state.copy(draft = it) }, { submissions++ }, {}, {}, {})
                    }
                } }
                fun imeVisible(): Boolean {
                    var visible = false
                    scenario.onActivity { visible = ViewCompat.getRootWindowInsets(it.window.decorView)
                        ?.isVisible(WindowInsetsCompat.Type.ime()) == true }
                    return visible
                }
                for (lang in listOf(GameLanguage.Russian, GameLanguage.Ukrainian, GameLanguage.English)) {
                    for (mode in AppThemeMode.entries) {
                        val previousLetter = if (lang == GameLanguage.English) "a" else "а"
                        val nextLetter = if (lang == GameLanguage.English) "k" else "к"
                        ui.runOnIdle {
                            language = lang; theme = mode
                            state = state.copy(draft = "Test", requiredLetter = previousLetter,
                                canEdit = true, canSubmit = true, awaitingAiReply = false)
                        }
                        node("city-input").performClick()
                        ui.waitUntil(5000) { imeVisible() }
                        // Let IME layout settle before comparing the field's bounds.
                        android.os.SystemClock.sleep(500)
                        ui.waitForIdle()
                        val bounds = node("city-input").fetchSemanticsNode().boundsInRoot
                        ui.runOnIdle { state = state.copy(canEdit = false, canSubmit = false, awaitingAiReply = true) }
                        ui.waitForIdle()
                        android.os.SystemClock.sleep(600)
                        node("city-input").assertIsFocused()
                        assertTrue("IME must stay open for $lang/$mode", imeVisible())
                        assertEquals(bounds, node("city-input").fetchSemanticsNode().boundsInRoot)
                        val strings = GameStrings(ins.targetContext, lang)
                        node("city-input").assertContentDescriptionEquals(strings.text(R.string.city_on_letter, previousLetter))
                        if (mode == AppThemeMode.Notebook && lang == GameLanguage.Russian) checkNotebookLetter(true)
                        node("city-input").assert(SemanticsMatcher.expectValue(
                            androidx.compose.ui.semantics.SemanticsProperties.StateDescription,
                            strings.text(R.string.editing_city_unavailable)))
                        // Exercise the actual Android input connection, not a semantics callback.
                        shell("input text blocked")
                        node("city-input").assertTextContains("Test")
                        ui.onNodeWithContentDescription(strings.text(R.string.clear_city)).assertIsNotEnabled()
                        node("city-submit").assertIsNotEnabled()
                        assertEquals(0, submissions)
                        // Changing appearance during the delay must preserve the locked editor.
                        ui.runOnIdle { theme = mode.next() }
                        ui.waitForIdle()
                        node("city-input").assertIsFocused().assertTextContains("Test")
                        node("city-input").assertContentDescriptionEquals(strings.text(R.string.city_on_letter, previousLetter))
                        node("city-submit").assertIsNotEnabled()
                        assertTrue(imeVisible())
                        assertEquals(bounds, node("city-input").fetchSemanticsNode().boundsInRoot)
                        ui.runOnIdle { theme = mode }
                        if (lang == GameLanguage.Russian && mode == AppThemeMode.Light) {
                            val dir = File(ins.targetContext.getExternalFilesDir(null), "ai-reply-input").apply { mkdirs() }
                            ins.uiAutomation.takeScreenshot().let { bitmap ->
                                File(dir, "waiting.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                                bitmap.recycle()
                            }
                        }
                        ui.runOnIdle { state = state.copy(requiredLetter = nextLetter, canEdit = true, canSubmit = true, awaitingAiReply = false) }
                        node("city-input").assertIsFocused()
                        ui.waitUntil(5000) { imeVisible() }
                        node("city-input").assertContentDescriptionEquals(strings.text(R.string.city_on_letter, nextLetter))
                        if (mode == AppThemeMode.Notebook && lang == GameLanguage.Russian) checkNotebookLetter(false)
                        node("city-input").performTextReplacement("Next")
                        ui.runOnIdle { assertEquals("Next", state.draft) }
                    }
                }
            }
        } finally {
            shell(if (oldSetting == "null") "settings delete secure show_ime_with_hard_keyboard"
                else "settings put secure show_ime_with_hard_keyboard $oldSetting")
        }
    }
}
