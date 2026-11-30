package com.example.citygame.session

import android.graphics.Bitmap
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.example.citygame.MainActivity
import com.example.citygame.data.settings.SettingsStorage
import com.example.citygame.domain.model.GameLanguage
import com.example.citygame.ui.game.portraitReference
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class PortraitTypographyTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val ins get() = InstrumentationRegistry.getInstrumentation()
    private fun node(tag: String) = ui.onNodeWithTag(tag, useUnmergedTree = true)

    @Test fun russian() = verify(GameLanguage.Russian)
    @Test fun english() = verify(GameLanguage.English)
    @Test fun ukrainian() = verify(GameLanguage.Ukrainian)

    private fun verify(language: GameLanguage) {
        val settings = SettingsStorage.get(ins.targetContext)
        val previous = runBlocking { settings.read().language }
        val output = File(ins.targetContext.getExternalFilesDir(null), "portrait-typography").apply { mkdirs() }
        try {
            runBlocking { settings.setLanguage(language) }
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                lateinit var model: GameViewModel
                activity.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT; model = it.model }
                ui.waitUntil(10_000) {
                    ins.targetContext.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
                }
                ui.waitUntil(30_000) { model.state.value.canStart }
                node("menu-start").performScrollTo().performClick()
                ui.waitUntil(30_000) { model.state.value.canSubmit }
                assertEquals(language, model.state.value.session!!.config.language)
                val layouts = mutableListOf<TextLayoutResult>()
                node("move-name-0").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                val input = layouts.single().layoutInput
                val measurer = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
                val reference = requireNotNull(language.portraitReference)
                val naturalWidth = measurer.measure(reference, input.style, softWrap = false).size.width
                fun imeVisible(): Boolean {
                    var visible = false
                    activity.onActivity { visible = ViewCompat.getRootWindowInsets(it.window.decorView)
                        ?.isVisible(WindowInsetsCompat.Type.ime()) == true }
                    return visible
                }
                var acceptedBase = 0f
                fun capture(phase: String): Float {
                    ui.waitForIdle()
                    val history = node("game-history").fetchSemanticsNode()
                    val row = node("game-input-row").fetchSemanticsNode()
                    val scale = row.boundsInRoot.width / row.size.width
                    val cache = model.imeLayoutCache.imeCache
                    val viewport = node("game-viewport").fetchSemanticsNode().boundsInRoot
                    val fits = history.boundsInRoot.height >= history.size.height * scale - 2 &&
                        node("game-score").isDisplayed()
                    val lines = measurer.measure(reference, input.style,
                        constraints = Constraints(maxWidth = history.size.width)).lineCount
                    if (fits) {
                        if (naturalWidth <= history.size.width) assertEquals(1, lines)
                        else assertEquals("Respect system text sizing when the reference already wraps", 1f, scale, .005f)
                        ui.waitUntil(10_000) { cache.value.portraitScale?.let { kotlin.math.abs(it - scale) < .005f } == true && !cache.value.pending }
                        assertNull(cache.value.error)
                        val score = node("game-score").fetchSemanticsNode()
                        assertEquals(scale, score.boundsInRoot.width / score.size.width, .005f)
                        assertEquals(scale, history.boundsInRoot.width / history.size.width, .005f)
                        assertTrue(row.boundsInRoot.bottom <= viewport.bottom + 1)
                    } else assertEquals(1f, scale, .005f)
                    val firstGap = history.boundsInRoot.top - viewport.top
                    if (fits) acceptedBase = row.boundsInRoot.bottom - viewport.top + firstGap
                    node("city-input").assertIsDisplayed()
                    node("city-submit").assertIsDisplayed()
                    val id = "${language.code}-$phase"
                    File(output, "$id.txt").writeText("basePx=$acceptedBase viewportPx=${viewport.height} scale=$scale " +
                        "reference=$reference referencePx=${naturalWidth * scale} lines=$lines cache=${cache.value}\n")
                    val bitmap = ins.uiAutomation.takeScreenshot()
                    File(output, "$id.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bitmap.recycle()
                    return scale
                }
                val closedHeight = node("game-viewport").fetchSemanticsNode().boundsInRoot.height
                val before = capture("closed")
                if (InstrumentationRegistry.getArguments().getString("expectGrowth") == "true") assertTrue(before > 1f)
                node("city-input").performClick()
                ui.waitUntil(10_000) { imeVisible() && node("game-viewport").fetchSemanticsNode().boundsInRoot.height < closedHeight }
                ui.waitUntil(10_000) { model.imeLayoutCache.imeCache.value.heights.imeAvailableHeightPx ==
                    node("game-viewport").fetchSemanticsNode().boundsInRoot.height.toInt() }
                capture("open")
                node("city-input").assertIsFocused()
                Espresso.pressBack()
                ui.waitUntil(10_000) { !imeVisible() && node("game-viewport").fetchSemanticsNode().boundsInRoot.height == closedHeight }
                capture("restored")
            }
        } finally { runBlocking { settings.setLanguage(previous) } }
    }
}
