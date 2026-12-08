package com.cosmicpickle.citychain.session

import android.graphics.Bitmap
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.Stage
import com.cosmicpickle.citychain.data.settings.ImeCacheState
import com.cosmicpickle.citychain.data.settings.ImeLayoutCache
import com.cosmicpickle.citychain.data.settings.PortraitWindow
import com.cosmicpickle.citychain.domain.ai.KotlinRandomSource
import kotlinx.coroutines.launch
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
import com.cosmicpickle.citychain.ui.game.ImeScenario
import com.cosmicpickle.citychain.ui.game.AndorraPopulation
import com.cosmicpickle.citychain.ui.game.referenceCountry
import com.cosmicpickle.citychain.ui.game.portraitReferenceWidth
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.MainActivity
import com.cosmicpickle.citychain.data.settings.SettingsStorage
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.ui.game.portraitReference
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

    @Test fun referenceMatchesBundledCapital() {
        val file = File.createTempFile("andorra", ".sqlite", ins.targetContext.cacheDir)
        try {
            ins.targetContext.assets.open("catalog/cities-ru.sqlite").use { source ->
                file.outputStream().use { source.copyTo(it) }
            }
            android.database.sqlite.SQLiteDatabase.openDatabase(file.path, null,
                android.database.sqlite.SQLiteDatabase.OPEN_READONLY).use { db ->
                for (language in listOf(GameLanguage.English, GameLanguage.Russian, GameLanguage.Ukrainian)) {
                    db.rawQuery("""SELECT c.featureCode, c.population, n.name FROM cities c
                        JOIN country_names n ON n.countryCode = c.countryCode
                        WHERE c.id = 3041563 AND n.languageCode = ?""", arrayOf(language.code)).use {
                        assertTrue(it.moveToFirst())
                        assertEquals("PPLC", it.getString(0))
                        assertEquals(AndorraPopulation, it.getLong(1))
                        assertEquals(language.referenceCountry, it.getString(2))
                    }
                }
            }
        } finally { file.delete() }
    }

    @Test fun russian() = verify(GameLanguage.Russian)
    @Test fun english() = verify(GameLanguage.English)
    @Test fun ukrainian() = verify(GameLanguage.Ukrainian)

    private data class Base(val window: PortraitWindow?, val height: Int?)
    private fun ImeCacheState.base() = Base(baseWindow, heights.baseAvailableHeightPx)

    private data class Sample(
        val viewport: Rect, val text: String, val scale: Float, val line: Float,
        val width: Float, val height: Float, val window: PortraitWindow,
        val focused: Boolean, val visible: Boolean, val inset: Int, val cache: ImeCacheState,
    )

    private data class Measurements(val initial: Sample, val open: Sample, val closed: Sample)

    private class StableSample(private val open: Boolean, private val initial: Sample?) {
        private var previous: Sample? = null
        private var since = 0L

        fun accept(current: Sample?, now: Long): Boolean {
            val valid = current != null && current.cache.ready && !current.cache.pending &&
                current.cache.error == null && if (open) {
                    val expected = requireNotNull(initial).window
                    current.visible && current.inset > 0 && current.focused &&
                        current.window.widthPx == expected.widthPx && current.window.densityDpi == expected.densityDpi &&
                        current.cache.baseFor(expected) != null &&
                        current.cache.heights.imeAvailableHeightPx == current.viewport.height.toInt()
                } else {
                    !current.visible && current.inset == 0 &&
                        (initial == null || (current.viewport == initial.viewport && current.window == initial.window))
                }
            if (!valid || current != previous) since = now
            previous = current
            // An unchanged cache may produce no new write. Cover the 300 + 200 ms IME confirmation.
            return valid && now - since >= (if (open) 800L else 350L)
        }
    }

    @Test fun unstableOrStaleSamplesRestartTheObservation() {
        val window = PortraitWindow(600, 1000, 240)
        val closed = Sample(Rect(0f, 0f, 600f, 1000f), "Riga", 2f, 90f, 320f, 140f,
            window, false, false, 0, ImeCacheState(ready = true))
        val open = closed.copy(viewport = closed.viewport.copy(bottom = 700f), focused = true,
            visible = true, inset = 300, window = window.copy(heightPx = 700),
            cache = ImeCacheState(ready = true, heights = ImeLayoutCache(700, 666), baseWindow = window))
        val hiding = StableSample(false, closed)
        assertFalse(hiding.accept(closed, 0))
        assertFalse(hiding.accept(open, 350))
        assertFalse(hiding.accept(closed, 400))
        assertTrue(hiding.accept(closed, 750))
        for (invalid in listOf(null, open.copy(cache = open.cache.copy(pending = true)),
            open.copy(cache = open.cache.copy(baseWindow = window.copy(widthPx = 599))),
            open.copy(window = window.copy(densityDpi = 180)))) {
            val showing = StableSample(true, closed)
            assertFalse(showing.accept(open, 0))
            assertFalse(showing.accept(invalid, 800))
            assertFalse(showing.accept(open, 900))
            assertTrue(showing.accept(open, 1700))
        }
    }

    private fun compare(expected: Sample, actual: Sample) {
        val detail = "expected=$expected actual=$actual"
        assertEquals(detail, expected.viewport, actual.viewport)
        assertEquals(detail, expected.text, actual.text)
        assertEquals(detail, expected.cache.base(), actual.cache.base())
        assertEquals(detail, expected.inset, actual.inset)
        assertEquals(detail, expected.scale, actual.scale, 0.001f)
        assertEquals(detail, expected.line, actual.line, 1f)
        assertEquals(detail, expected.width, actual.width, 1f)
        assertEquals(detail, expected.height, actual.height, 1f)
    }

    @Test fun tabletRestoresRenderedSizesAfterRotation() {
        requireTablet()
        for (confirmed in listOf(false, true)) withGame { probe ->
            probe.keepKeyboardClosed = true
            val initial = probe.closed("initial")
            assertNull(initial.cache.baseWindow)
            if (confirmed) probe.open("confirm", initial)
            val before = probe.closed("before rotation", initial)
            assertEquals(confirmed, before.cache.baseWindow != null)
            assertTrue("Fixture must start enlarged: $before", before.scale > 1f)
            val checkpoint = probe.bases.size
            probe.rotate(true)
            probe.rotate(false)
            compare(before, probe.closed("after rotation", initial))
            probe.recreate()
            compare(before, probe.closed("after recreation", initial))
            assertTrue("Unexpected base transition: ${probe.bases}",
                probe.bases.drop(checkpoint).all { it == before.cache.base() })
        }
    }

    @Test fun tabletRecoversAfterLandscapeKeyboard() {
        requireTablet()
        // Separate settings and the same seeded opening move keep the control independent.
        val control = withGame { it.measure(false) }
        val rotated = withGame { it.measure(true) }
        compare(control.initial, rotated.initial)
        compare(control.open, rotated.open)
        compare(control.closed, rotated.closed)
        if (InstrumentationRegistry.getArguments().getString("expectRotationHeadroom") == "true") {
            // On the tall fixture the confirmed base still fits the width-limited scale.
            assertEquals(control.initial.line, rotated.closed.line, 1f)
            assertEquals(control.initial.width, rotated.closed.width, 1f)
            assertEquals(control.initial.height, rotated.closed.height, 1f)
        }
    }

    private fun requireTablet() =
        assumeTrue(ins.targetContext.resources.configuration.smallestScreenWidthDp >= 600)

    private fun <T> withGame(block: (RotationProbe) -> T): T {
        val file = File(ins.targetContext.cacheDir, "rotation-${UUID.randomUUID()}.preferences_pb")
        val job = SupervisorJob()
        val settings = SettingsStorage.create(file, CoroutineScope(job + Dispatchers.IO))
        try {
            MenuTestHost.factory = GameViewModelFactory(settings, TestScores, {
                AndroidGameRuntimeFactory(ins.targetContext) { KotlinRandomSource(kotlin.random.Random(42)) }
            })
            return ActivityScenario.launch(MenuTestHost::class.java).use { activity ->
                activity.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
                lateinit var model: GameViewModel
                activity.onActivity { model = it.model }
                ui.waitUntil(30000) { model.state.value.canStart }
                node("menu-start").performScrollTo().performClick()
                ui.waitUntil(30000) { model.state.value.canSubmit }
                val probe = RotationProbe(activity, model)
                CoroutineScope(job + Dispatchers.Unconfined).launch {
                    settings.imeCache.collect { state ->
                        if (probe.bases.lastOrNull() != state.base()) probe.bases.add(state.base())
                    }
                }
                val monitor = ActivityLifecycleMonitorRegistry.getInstance()
                val callback = ActivityLifecycleCallback { host, stage ->
                    if (host is MenuTestHost && stage == Stage.CREATED && probe.keepKeyboardClosed) {
                        host.window.setSoftInputMode((host.window.attributes.softInputMode and
                            WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE.inv()) or
                            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
                    }
                }
                monitor.addLifecycleCallback(callback)
                try { block(probe) } finally { monitor.removeLifecycleCallback(callback) }
            }
        } finally {
            MenuTestHost.factory = null
            runBlocking { job.cancelAndJoin() }
            file.delete()
        }
    }

    private inner class RotationProbe(
        val activity: ActivityScenario<MenuTestHost>, val model: GameViewModel,
    ) {
        private val session = model.state.value.session
        val bases = java.util.concurrent.CopyOnWriteArrayList<Base>()
        @Volatile var keepKeyboardClosed = false

        fun rotate(landscape: Boolean) {
            activity.onActivity { it.requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
            val tag = if (landscape) "landscape-game-body" else "game-body"
            // Asking Compose to idle on a retiring window can wait forever for its next frame.
            // Observe Android directly until the replacement window can draw in the requested orientation.
            val expected = if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
            ui.waitUntil(10000) {
                var ready = false
                ins.runOnMainSync {
                    ready = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                        .filterIsInstance<MenuTestHost>().any { host ->
                            val view = host.window.decorView
                            host.resources.configuration.orientation == expected && view.hasWindowFocus() &&
                                view.isLaidOut && view.width > 0 && view.height > 0 &&
                                (view.width > view.height) == landscape
                        }
                }
                ready
            }
            ui.waitUntil(10000) {
                ui.onAllNodesWithTag(tag, useUnmergedTree = true)
                    .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() && node(tag).isDisplayed()
            }
            Log.i("PortraitRotation", "orientation=$tag cache=${model.imeLayoutCache.imeCache.value}")
            if (keepKeyboardClosed) dismiss()
        }

        fun recreate() {
            activity.recreate()
            rotate(false)
        }

        private fun dismiss() {
            if (node("city-input").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Focused) == true) {
                node("theme-toggle").performSemanticsAction(SemanticsActions.RequestFocus)
            }
            activity.onActivity {
                val view = it.window.decorView
                val insets = ViewCompat.getRootWindowInsets(view)
                if (insets?.isVisible(WindowInsetsCompat.Type.ime()) == true ||
                    (insets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0) > 0) {
                    WindowCompat.getInsetsController(it.window, view).hide(WindowInsetsCompat.Type.ime())
                }
            }
        }

        fun closed(label: String, initial: Sample? = null): Sample {
            dismiss()
            return settled(label, false, initial)
        }

        fun open(label: String, initial: Sample): Sample {
            node("city-input").performClick()
            return settled(label, true, initial)
        }

        fun measure(landscape: Boolean): Measurements {
            val initial = closed("initial")
            assertNull(initial.cache.baseWindow)
            assertTrue(initial.scale > 1f)
            if (landscape) {
                rotate(true)
                node("city-input").performClick().performTextInput("а")
                ui.waitUntil(10000) {
                    var visible = false
                    activity.onActivity {
                        visible = ViewCompat.getRootWindowInsets(it.window.decorView)
                            ?.isVisible(WindowInsetsCompat.Type.ime()) == true
                    }
                    visible
                }
                assertNull(model.imeLayoutCache.imeCache.value.baseWindow)
                rotate(false)
            }
            node("city-input").performClick()
            if (!landscape) node("city-input").performTextInput("а")
            val opened = settled(if (landscape) "fast" else "control", true, initial)
            node("city-input").performTextClearance()
            val closed = closed("confirmed", initial)
            assertEquals(opened.cache.base(), closed.cache.base())
            compare(opened, open("repeat", initial))
            compare(closed, closed("repeat closed", initial))
            recreate()
            compare(closed, closed("recreated", initial))
            return Measurements(initial, opened, closed)
        }

        private fun settled(label: String, open: Boolean, initial: Sample?): Sample {
            val stable = StableSample(open, initial)
            var last = ""
            val start = SystemClock.uptimeMillis()
            var result: Sample? = null
            ui.waitUntil(12000) {
                val now = SystemClock.uptimeMillis()
                if (now - start > 10000) error("$label did not settle: $last, transitions=$bases")
                if (!open) dismiss()
                val sample = sample()
                val trace = "$label portrait=${sample != null} $sample"
                if (trace != last) {
                    Log.i("PortraitRotation", "+${now - start}ms $trace")
                    last = trace
                }
                result = sample
                stable.accept(sample, SystemClock.uptimeMillis())
            }
            return checkNotNull(result)
        }

        private fun sample(): Sample? {
            var visible = false
            var inset = -1
            var dpi = 0
            activity.onActivity {
                val config = it.resources.configuration
                if (config.orientation != Configuration.ORIENTATION_PORTRAIT || !it.hasWindowFocus()) return@onActivity
                assertSame(session, it.model.state.value.session)
                val insets = ViewCompat.getRootWindowInsets(it.window.decorView) ?: return@onActivity
                visible = insets.isVisible(WindowInsetsCompat.Type.ime())
                inset = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
                dpi = config.densityDpi
            }
            if (inset < 0 || !node("game-body").isDisplayed()) return null
            val viewport = node("game-viewport").fetchSemanticsNode().boundsInRoot
            val body = node("game-body").fetchSemanticsNode()
            val city = node("move-name-0").fetchSemanticsNode()
            val layouts = mutableListOf<TextLayoutResult>()
            node("move-name-0").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            val input = node("city-input").fetchSemanticsNode()
            val scale = layout.layoutInput.density.density / ins.targetContext.resources.displayMetrics.density
            return Sample(viewport, layout.layoutInput.text.text, scale,
                (layout.getLineBottom(0) - layout.getLineTop(0)) * city.boundsInRoot.height / city.size.height,
                input.boundsInRoot.width, input.boundsInRoot.height,
                PortraitWindow(body.size.width, viewport.height.toInt(), dpi),
                input.config.getOrNull(SemanticsProperties.Focused) == true,
                visible, inset, model.imeLayoutCache.imeCache.value)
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
                val lineHeights = mutableMapOf<String, Float>()
                var closedFrame: PortraitCheck? = null
                var openedFrame: PortraitCheck? = null
                fun capture(phase: String): Float {
                    val frame = ui.awaitPortrait(activity, "$language $phase", phase == "open") { model.imeLayoutCache.imeCache.value }
                    val history = node("game-history").fetchSemanticsNode()
                    val row = node("game-input-row").fetchSemanticsNode()
                    val layouts = mutableListOf<TextLayoutResult>()
                    node("move-name-0").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                    val cityLayout = layouts.single()
                    val input = cityLayout.layoutInput
                    val measurer = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
                    val scale = input.density.density / ins.targetContext.resources.displayMetrics.density
                    val captions = mutableListOf<TextLayoutResult>()
                    node("move-caption-0").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(captions) }
                    val naturalWidth = measurer.portraitReferenceWidth(language, input.style,
                        captions.single().layoutInput.style, input.density)
                    val cache = model.imeLayoutCache.imeCache
                    val viewport = node("game-viewport").fetchSemanticsNode().boundsInRoot
                    val referenceFits = naturalWidth <= history.size.width
                    assertEquals(frame.scale, scale, .005f)
                    if (frame.mode == ImeScenario.C) {
                        val previous = requireNotNull(closedFrame).cache
                        assertEquals(previous.heights.baseAvailableHeightPx, frame.cache.heights.baseAvailableHeightPx)
                        assertEquals(previous.baseWindow, frame.cache.baseWindow)
                        assertEquals(previous.portraitScale, frame.cache.portraitScale)
                    } else {
                        if (!referenceFits) assertEquals("Respect system text sizing when the reference already wraps", 1f, scale, .005f)
                        assertEquals(scale, requireNotNull(frame.cache.portraitScale), .005f)
                        val score = node("game-score").fetchSemanticsNode()
                        assertEquals(1f, score.boundsInRoot.width / score.size.width, .005f)
                        assertEquals(1f, history.boundsInRoot.width / history.size.width, .005f)
                        assertTrue(row.boundsInRoot.bottom <= viewport.bottom + 1)
                    }
                    when (phase) {
                        "closed" -> closedFrame = frame
                        "open" -> {
                            openedFrame = frame
                            if (frame.mode == ImeScenario.A) {
                                val base = requireNotNull(frame.cache.baseFor(requireNotNull(closedFrame).window))
                                assertTrue(base in frame.minimum..frame.height)
                            }
                        }
                        "restored" -> {
                            val closed = requireNotNull(closedFrame)
                            val opened = requireNotNull(openedFrame)
                            val expected = if (opened.mode == ImeScenario.C) closed else opened
                            assertEquals(closed.window, frame.window)
                            assertEquals(expected.scale, scale, .005f)
                            assertEquals(expected.field.height, frame.field.height, 1f)
                            assertEquals(expected.heights, frame.heights)
                        }
                    }
                    val acceptedBase = frame.cache.heights.baseAvailableHeightPx
                    node("city-input").assertIsDisplayed()
                    node("city-submit").assertIsDisplayed()
                    val field = node("city-input").fetchSemanticsNode()
                    assertEquals(ins.targetContext.resources.configuration.fontScale, input.density.fontScale, .001f)
                    assertEquals(input.density.density, field.layoutInfo.density.density, .001f)
                    val city = node("move-name-0").fetchSemanticsNode()
                    val line = (cityLayout.getLineBottom(0) - cityLayout.getLineTop(0)) * city.boundsInRoot.height / city.size.height
                    lineHeights[phase] = cityLayout.getLineBottom(0) - cityLayout.getLineTop(0)
                    if (phase == "restored") {
                        val source = if (requireNotNull(openedFrame).mode == ImeScenario.C) "closed" else "open"
                        assertEquals(lineHeights.getValue(source), lineHeights.getValue(phase), 1f)
                    }
                    val dimensions = "linePx=$line fieldPx=${field.boundsInRoot.width}x${field.boundsInRoot.height}"
                    val id = "${language.code}-$phase"
                    File(output, "$id.txt").writeText("basePx=$acceptedBase viewportPx=${viewport.height} scale=$scale " +
                        "$dimensions reference=$reference referencePx=$naturalWidth referenceFits=$referenceFits cache=${cache.value}\n")
                    val bitmap = ins.uiAutomation.takeScreenshot()
                    File(output, "$id.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bitmap.recycle()
                    return scale
                }
                val before = capture("closed")
                if (InstrumentationRegistry.getArguments().getString("expectGrowth") == "true") assertTrue(before > 1f)
                node("city-input").performClick()
                capture("open")
                assertTrue(requireNotNull(openedFrame).height < requireNotNull(closedFrame).height)
                node("city-input").assertIsFocused()
                Espresso.pressBack()
                capture("restored")
            }
        } finally { runBlocking { settings.setLanguage(previous) } }
    }
}
