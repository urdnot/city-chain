package com.example.citygame.session

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.geometry.Rect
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import org.junit.Assume.assumeTrue
import java.util.UUID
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

    @Test fun tabletRestoresRenderedSizesAfterRotation() = verifyTabletRotation(withLandscapeKeyboard = false)

    @Test fun tabletRecoversAfterLandscapeKeyboard() = verifyTabletRotation(withLandscapeKeyboard = true)

    private fun verifyTabletRotation(withLandscapeKeyboard: Boolean) {
        assumeTrue(ins.targetContext.resources.configuration.smallestScreenWidthDp >= 600)
        val file = File(ins.targetContext.cacheDir, "rotation-${UUID.randomUUID()}.preferences_pb")
        val job = SupervisorJob()
        val settings = SettingsStorage.create(file, CoroutineScope(job + Dispatchers.IO))
        try {
            MenuTestHost.factory = GameViewModelFactory(settings, TestScores, { AndroidGameRuntimeFactory(ins.targetContext) })
            ActivityScenario.launch(MenuTestHost::class.java).use { activity ->
                fun rotate(landscape: Boolean) {
                    activity.onActivity { it.requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                        else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
                    val orientation = if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
                    ui.waitUntil(10000) { ins.targetContext.resources.configuration.orientation == orientation }
                }
                rotate(false)
                lateinit var model: GameViewModel
                activity.onActivity { model = it.model }
                ui.waitUntil(30000) { model.state.value.canStart }
                node("menu-start").performScrollTo().performClick()
                ui.waitUntil(30000) { model.state.value.canSubmit }
                val session = model.state.value.session
                fun imeVisible(): Boolean {
                    var visible = false
                    activity.onActivity { visible = ViewCompat.getRootWindowInsets(it.window.decorView)
                        ?.isVisible(WindowInsetsCompat.Type.ime()) == true }
                    return visible
                }
                data class Sample(val viewport: Rect, val text: String, val scale: Float,
                    val line: Float, val width: Float, val height: Float)
                fun sample(): Sample {
                    val city = node("move-name-0").fetchSemanticsNode()
                    val layouts = mutableListOf<TextLayoutResult>()
                    node("move-name-0").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                    val layout = layouts.single()
                    val scale = layout.layoutInput.density.density / ins.targetContext.resources.displayMetrics.density
                    val input = node("city-input").fetchSemanticsNode().boundsInRoot
                    return Sample(node("game-viewport").fetchSemanticsNode().boundsInRoot,
                        layout.layoutInput.text.text, scale, (layout.getLineBottom(0) - layout.getLineTop(0)) * city.boundsInRoot.height / city.size.height,
                        input.width, input.height)
                }
                fun settledPortrait(): Sample {
                    ui.waitUntil(10000) { node("game-body").isDisplayed() && !imeVisible() }
                    var last = sample()
                    var since = SystemClock.uptimeMillis()
                    ui.waitUntil(10000) {
                        val current = sample()
                        if (current != last) since = SystemClock.uptimeMillis()
                        last = current
                        SystemClock.uptimeMillis() - since >= 300
                    }
                    return last
                }
                fun compare(expected: Sample, actual: Sample) {
                    assertEquals(expected.viewport, actual.viewport)
                    assertEquals(expected.text, actual.text)
                    assertEquals(expected.line, actual.line, 1f)
                    assertEquals(expected.width, actual.width, 1f)
                    assertEquals(expected.height, actual.height, 1f)
                }
                fun openAndMeasure(label: String): Sample {
                    node("city-input").performClick()
                    var last = ""
                    ui.waitUntil(10000) {
                        var inset = 0
                        activity.onActivity { inset = ViewCompat.getRootWindowInsets(it.window.decorView)
                            ?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0 }
                        val frame = sample()
                        val cache = settings.imeCache.value
                        val trace = "inset=$inset viewport=${frame.viewport.height} base=${cache.heights.baseAvailableHeightPx} scale=${frame.scale}"
                        if (trace != last) Log.i("PortraitIme", "$label $trace")
                        last = trace
                        inset > 0 && cache.baseWindow != null && !cache.pending &&
                            cache.heights.imeAvailableHeightPx == frame.viewport.height.toInt()
                    }
                    node("city-input").assertIsFocused().assertIsDisplayed()
                    return sample()
                }
                assertNull(settings.imeCache.value.baseWindow)
                if (withLandscapeKeyboard) {
                    val initial = settledPortrait()
                    rotate(true)
                    node("city-input").performClick().performTextInput("а")
                    node("city-input").assertIsFocused()
                    ui.waitUntil(10000) { imeVisible() }
                    rotate(false)
                    val fast = openAndMeasure("fast")
                    node("city-input").performTextClearance()
                    Espresso.pressBack()
                    val fastClosed = settledPortrait()
                    // For this tablet the final keyboard leaves room for the original enlarged layout.
                    compare(initial, fastClosed)
                    val control = openAndMeasure("control")
                    compare(fast, control)
                    Espresso.pressBack()
                    compare(fastClosed, settledPortrait())
                    activity.recreate()
                    rotate(false)
                    compare(fastClosed, settledPortrait())
                    return@use
                }
                for (confirmed in listOf(false, true)) {
                    if (confirmed) {
                        node("city-input").performClick()
                        ui.waitUntil(10000) { imeVisible() && settings.imeCache.value.let { it.baseWindow != null && !it.pending } }
                        Espresso.pressBack()
                    }
                    val before = settledPortrait()
                    assertTrue("Fixture must start enlarged: $before", before.scale > 1f)
                    rotate(true)
                    ui.waitUntil(10000) { node("landscape-game-body").isDisplayed() }
                    rotate(false)
                    val after = settledPortrait()
                    Log.i("PortraitRotation", "confirmed=$confirmed before=$before after=$after")
                    assertSame(session, model.state.value.session)
                    assertEquals(before.viewport, after.viewport)
                    assertEquals(before.text, after.text)
                    assertEquals(before.line, after.line, 1f)
                    assertEquals(before.width, after.width, 1f)
                    assertEquals(before.height, after.height, 1f)
                }
            }
        } finally {
            MenuTestHost.factory = null
            runBlocking { job.cancelAndJoin() }
            file.delete()
        }
    }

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
                val reference = requireNotNull(language.portraitReference)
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
                    val layouts = mutableListOf<TextLayoutResult>()
                    node("move-name-0").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                    val cityLayout = layouts.single()
                    val input = cityLayout.layoutInput
                    val measurer = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
                    val scale = input.density.density / ins.targetContext.resources.displayMetrics.density
                    val naturalWidth = measurer.measure(reference, input.style, softWrap = false).size.width
                    val cache = model.imeLayoutCache.imeCache
                    val viewport = node("game-viewport").fetchSemanticsNode().boundsInRoot
                    val fits = history.boundsInRoot.height >= history.size.height - 2 &&
                        node("game-score").isDisplayed()
                    val lines = measurer.measure(reference, input.style,
                        constraints = Constraints(maxWidth = history.size.width)).lineCount
                    if (fits) {
                        if (naturalWidth <= history.size.width) assertEquals(1, lines)
                        else assertEquals("Respect system text sizing when the reference already wraps", 1f, scale, .005f)
                        ui.waitUntil(10_000) { cache.value.portraitScale?.let { kotlin.math.abs(it - scale) < .005f } == true && !cache.value.pending }
                        assertNull(cache.value.error)
                        val score = node("game-score").fetchSemanticsNode()
                        assertEquals(1f, score.boundsInRoot.width / score.size.width, .005f)
                        assertEquals(1f, history.boundsInRoot.width / history.size.width, .005f)
                        assertTrue(row.boundsInRoot.bottom <= viewport.bottom + 1)
                    } else assertEquals(1f, scale, .005f)
                    val firstGap = history.boundsInRoot.top - viewport.top
                    if (fits) acceptedBase = row.boundsInRoot.bottom - viewport.top + firstGap
                    node("city-input").assertIsDisplayed()
                    node("city-submit").assertIsDisplayed()
                    val field = node("city-input").fetchSemanticsNode()
                    assertEquals(ins.targetContext.resources.configuration.fontScale, input.density.fontScale, .001f)
                    assertEquals(input.density.density, field.layoutInfo.density.density, .001f)
                    val city = node("move-name-0").fetchSemanticsNode()
                    val line = (cityLayout.getLineBottom(0) - cityLayout.getLineTop(0)) * city.boundsInRoot.height / city.size.height
                    val dimensions = "linePx=$line fieldPx=${field.boundsInRoot.width}x${field.boundsInRoot.height}"
                    val id = "${language.code}-$phase"
                    File(output, "$id.txt").writeText("basePx=$acceptedBase viewportPx=${viewport.height} scale=$scale " +
                        "$dimensions reference=$reference referencePx=$naturalWidth lines=$lines cache=${cache.value}\n")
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
