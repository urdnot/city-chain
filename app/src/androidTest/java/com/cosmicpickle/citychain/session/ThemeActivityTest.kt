package com.cosmicpickle.citychain.session

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.data.settings.*
import com.cosmicpickle.citychain.domain.engine.EngineCommand
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ThemeActivityTest {
    @get:Rule val ui = createEmptyComposeRule()
    private class Factory(
        val runtime: InputRuntimeFactory = InputRuntimeFactory(),
        private val appearance: AppearanceSettingsPort = MemoryAppearanceSettings(AppThemeMode.Light),
    ) : ViewModelProvider.Factory {
        val cache = MemoryImeLayoutCache()
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            @Suppress("UNCHECKED_CAST")
            return GameViewModel(cache, appearance) { GameCoordinator(it, TestSettings, TestScores, runtime) } as T
        }
    }
    private fun host(factory: Factory = Factory(), action: (ActivityScenario<MenuTestHost>, GameViewModel) -> Unit) {
        MenuTestHost.factory = factory
        try {
            ActivityScenario.launch(MenuTestHost::class.java).use { scenario ->
                lateinit var model: GameViewModel
                scenario.onActivity { model = it.model }
                ui.waitUntil(20000) { model.state.value.canStart }; ui.waitForIdle()
                action(scenario, model)
            }
        } finally { MenuTestHost.factory = null }
    }
    private fun bounds(tags: List<String>) = tags.associateWith { ui.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot }
    private fun toggle() { ui.onNodeWithTag("theme-toggle").performClick(); ui.waitForIdle() }
    private fun screenshot(name: String, inspect: (Bitmap) -> Unit = {}) {
        ui.waitForIdle()
        // Compose idle precedes SurfaceFlinger presentation and the end of the touch ripple.
        Thread.sleep(550)
        val ins = InstrumentationRegistry.getInstrumentation()
        val dir = requireNotNull(ins.targetContext.getExternalFilesDir("theme-preview"))
        dir.mkdirs()
        ins.uiAutomation.takeScreenshot().also { bitmap ->
            if (name == "game-dark") {
                val rect = ui.onNodeWithTag("game-score").fetchSemanticsNode().boundsInWindow
                var inkPixels = 0
                for (y in rect.top.toInt() until rect.bottom.toInt()) for (x in rect.left.toInt() until rect.right.toInt()) {
                    if (bitmap.getPixel(x, y) == 0xFFE2DFDA.toInt()) inkPixels++
                }
                assertTrue("Score must remain visible on graphite", inkPixels > 20)
            }
            File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            try { inspect(bitmap) } finally { bitmap.recycle() }
        }
    }
    private fun ime(scenario: ActivityScenario<MenuTestHost>): Boolean {
        var shown = false
        scenario.onActivity { shown = ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == true }
        return shown
    }

    @Test fun defaultCycleAnnouncesCurrentAndNextTheme() =
        host(Factory(appearance = MemoryAppearanceSettings())) { _, _ ->
            val palette = ui.onNodeWithTag("theme-toggle")
            fun check(current: String, action: String) {
                palette.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, current))
                    .assertContentDescriptionEquals(action)
            }
            check("Тетрадь в клетку", "Включить светлую тему")
            toggle()
            check("Светлая тема", "Включить тёмную тему")
            toggle()
            check("Тёмная тема", "Включить тему «Тетрадь в клетку»")
            toggle()
            check("Тетрадь в клетку", "Включить светлую тему")
        }

    @Test fun firstMenuWaitsForRestoredTheme() {
        for ((mode, label) in listOf(
            AppThemeMode.Notebook to "Тетрадь в клетку",
            AppThemeMode.Light to "Светлая тема",
            AppThemeMode.Dark to "Тёмная тема",
        )) {
            val pending = object : AppearanceSettingsPort {
                override val theme = MutableStateFlow<AppThemeMode?>(null)
                override fun toggleTheme() = error("No user choice during startup")
            }
            host(Factory(appearance = pending)) { _, _ ->
                ui.onNodeWithTag("theme-toggle").assertDoesNotExist()
                ui.runOnIdle { pending.theme.value = mode }
                ui.onNodeWithTag("theme-toggle").assertIsDisplayed()
                    .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, label))
            }
        }
    }

    @Test fun dividerFollowsThemeAcrossScreensAndRotation() = host { scenario, model ->
        val tags = listOf("app-bar-title", "theme-toggle", "app-bar-divider")
        val menu = bounds(tags)
        fun verify(name: String, edge: Int = 0x86B9E6, middle: Int = 0x173E68) {
            val line = ui.onNodeWithTag("app-bar-divider").assertIsDisplayed().assertHeightIsEqualTo(1.dp)
                .fetchSemanticsNode().boundsInWindow
            screenshot("divider-$name") { image ->
                for (i in 0..4) {
                    val x = line.left.toInt() + (line.width.toInt() - 1) * i / 4
                    val pixel = image.getPixel(x, line.center.y.toInt())
                    for (shift in listOf(16, 8, 0)) {
                        fun channel(rgb: Int) = (rgb shr shift) and 255
                        val weight = minOf(i, 4 - i)
                        val expected = (channel(edge) * (2 - weight) + channel(middle) * weight) / 2
                        // Pixel centers and gradient interpolation can round individual channels.
                        assertEquals("$name x=$x channel=$shift", expected.toDouble(), channel(pixel).toDouble(), 3.0)
                    }
                }
            }
        }
        verify("light", 0xECECEC, 0xCECECE)
        toggle()
        assertEquals(menu, bounds(tags))
        verify("dark", 0x262626, 0x484747)
        toggle()
        assertEquals(menu, bounds(tags))
        verify("notebook")
        for ((title, route) in listOf("Об игре" to SessionRoute.About, "Достижения" to SessionRoute.Scores)) {
            ui.onNodeWithText(title).performClick()
            ui.waitUntil(10000) { model.state.value.route == route }
            verify(route.name)
            ui.onNodeWithContentDescription("В главное меню").performClick()
            ui.waitUntil(10000) { model.state.value.route == SessionRoute.Menu }
        }
        ui.onNodeWithText("Новая игра").performClick()
        ui.waitUntil(20000) { model.state.value.canSubmit }
        verify("game")
        val portraitWidth = bounds(tags).getValue("app-bar-divider").width
        scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        ui.waitUntil(10000) { bounds(tags).getValue("app-bar-divider").width > portraitWidth }
        verify("landscape")
        scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        ui.waitUntil(10000) { bounds(tags).getValue("app-bar-divider").width == portraitWidth }
        verify("portrait")
    }

    @Test fun trailingPaletteKeepsRouteAndGameOnEveryScreen() = host { _, model ->
        fun checkHeader(route: SessionRoute) {
            ui.waitUntil(10000) { model.state.value.route == route }
            ui.waitForIdle()
            val root = ui.onRoot().getUnclippedBoundsInRoot()
            val palette = ui.onNodeWithTag("theme-toggle").assertIsDisplayed()
                .assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
            val button = palette.getUnclippedBoundsInRoot()
            val title = ui.onNodeWithTag("app-bar-title").getUnclippedBoundsInRoot()
            assertTrue(root.right - button.right in 0.dp..8.dp)
            assertEquals((root.left.value + root.right.value) / 2, (title.left.value + title.right.value) / 2, 1f)
            assertTrue(title.right <= button.left)
            val back = ui.onNodeWithContentDescription("В главное меню")
            if (route == SessionRoute.Menu) back.assertDoesNotExist()
            else back.assertIsDisplayed().assertHasClickAction()
            val hint = ui.onNodeWithTag("city-hint")
            if (route == SessionRoute.Game) {
                val area = hint.assertIsDisplayed().assertIsEnabled().assertWidthIsAtLeast(48.dp)
                    .assertHeightIsAtLeast(48.dp).getUnclippedBoundsInRoot()
                val input = ui.onNodeWithTag("city-input").getUnclippedBoundsInRoot()
                val frame = ui.onNodeWithTag("city-hint-frame", true).assertWidthIsEqualTo(40.dp)
                    .getUnclippedBoundsInRoot()
                assertEquals(4f, (frame.left - area.left).value, 1f)
                assertEquals(4f, (area.right - frame.right).value, 1f)
                assertEquals(input.top.value, frame.top.value, 1f)
                assertEquals(input.bottom.value, frame.bottom.value, 1f)
                val submit = ui.onNodeWithTag("city-submit").getUnclippedBoundsInRoot()
                assertTrue(area.left < input.left && area.right <= input.left && input.right <= submit.left)
                assertEquals(input.top.value, area.top.value, 1f)
                assertEquals(input.bottom.value, area.bottom.value, 1f)
            } else hint.assertDoesNotExist()
            val session = model.state.value.session
            val next = requireNotNull(model.theme.value).next()
            palette.performClick()
            ui.waitUntil(10000) { model.theme.value == next }
            assertEquals(route, model.state.value.route)
            assertSame(session, model.state.value.session)
        }
        checkHeader(SessionRoute.Menu)
        ui.onNodeWithText("Об игре").performClick()
        checkHeader(SessionRoute.About)
        ui.onNodeWithContentDescription("В главное меню").performClick()
        ui.onNodeWithText("Достижения").performClick()
        checkHeader(SessionRoute.Scores)
        ui.onNodeWithContentDescription("В главное меню").performClick()
        ui.onNodeWithText("Новая игра").performClick()
        checkHeader(SessionRoute.Game)
    }

    @Test fun allScreensKeepBoundsAndDialogInheritsAppearance() = host { scenario, model ->
        val tags = listOf("menu-start", "menu-difficulty", "menu-language", "menu-scores", "app-bar-title", "theme-toggle")
        val light = bounds(tags)
        screenshot("menu-light")
        ui.onNodeWithTag("theme-toggle").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            .assertContentDescriptionEquals("Включить тёмную тему")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Светлая тема"))
        toggle()
        assertEquals(light, bounds(tags)); assertEquals(AppThemeMode.Dark, model.theme.value)
        ui.onNodeWithTag("theme-toggle").assertContentDescriptionEquals("Включить тему «Тетрадь в клетку»")
        screenshot("menu-dark")
        toggle(); assertEquals(light, bounds(tags)); assertEquals(AppThemeMode.Notebook, model.theme.value)
        screenshot("menu-notebook")
        scenario.recreate(); ui.waitForIdle()
        assertEquals(AppThemeMode.Notebook, model.theme.value)
        ui.onNodeWithText("Об игре").performClick()
        ui.waitUntil(10000) { model.state.value.route == SessionRoute.About }
        screenshot("about-notebook")
        ui.onNodeWithContentDescription("В главное меню").performClick()
        ui.onNodeWithText("Достижения").performClick()
        ui.waitUntil(10000) { model.state.value.route == SessionRoute.Scores }
        screenshot("scores-notebook")
        val scores = bounds(listOf("app-bar-title", "theme-toggle"))
        toggle(); assertEquals(scores, bounds(scores.keys.toList())); screenshot("scores-light")
        ui.onNodeWithContentDescription("В главное меню").performClick()
        ui.onNodeWithText("Новая игра").performClick()
        ui.waitUntil(20000) { model.state.value.canSubmit }; ui.waitForIdle()
        val before = model.state.value
        val gameTags = listOf("game-history", "city-input", "app-bar-title", "theme-toggle")
        val game = bounds(gameTags)
        screenshot("game-light")
        toggle(); assertEquals(game, bounds(gameTags)); assertSame(before, model.state.value)
        screenshot("game-dark")
        toggle(); assertEquals(game, bounds(gameTags)); assertSame(before, model.state.value)
        screenshot("game-notebook")
        ui.onNodeWithContentDescription("В главное меню").performClick()
        ui.waitUntil(10000) { model.state.value.completion != null }
        ui.onNodeWithTag("completion-dialog").assertExists()
        screenshot("dialog-notebook")
        ui.onNodeWithText("Отмена").performClick()
        ui.waitUntil(10000) { model.state.value.completion == null }
        toggle()
        ui.onNodeWithContentDescription("В главное меню").performClick()
        ui.waitUntil(10000) { model.state.value.completion != null }
        screenshot("dialog-light")
    }

    @Test fun openImeDraftSelectionSessionAndHeightCacheSurviveToggle() = host { scenario, model ->
        ui.onNodeWithText("Новая игра").performClick()
        ui.waitUntil(20000) { model.state.value.canSubmit }
        ui.onNodeWithTag("city-input").performClick().performTextReplacement("Анапа")
        ui.onNodeWithTag("city-input").performTextInputSelection(androidx.compose.ui.text.TextRange(1, 3))
        ui.waitUntil(10000) { ime(scenario) }; ui.waitForIdle()
        // Wait for the ordinary IME entrance and cache write to settle before comparing themes.
        ui.waitUntil(10000) {
            model.imeLayoutCache.imeCache.value.let { !it.pending && it.heights.imeAvailableHeightPx != null }
        }
        ui.waitForIdle()
        val state = model.state.value
        val heights = model.imeLayoutCache.imeCache.value.heights
        val tags = listOf("game-history", "city-hint", "city-input", "app-bar-title", "theme-toggle")
        val positions = bounds(tags)
        val editor = ui.onNodeWithTag("city-input").fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
        screenshot("game-ime-light")
        for (mode in listOf(AppThemeMode.Dark, AppThemeMode.Notebook, AppThemeMode.Light)) {
            toggle()
            assertEquals(mode, model.theme.value)
            assertEquals(positions, bounds(tags)); assertSame(state, model.state.value)
            assertTrue(ime(scenario)); assertEquals(heights, model.imeLayoutCache.imeCache.value.heights)
            ui.onNodeWithTag("city-input").assertIsFocused().assertTextContains("Анапа")
            assertEquals(editor, ui.onNodeWithTag("city-input").fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
            screenshot("game-ime-${mode.code}")
        }
        Espresso.pressBack(); ui.waitForIdle()
    }

    @Test fun toggleWhileStartingDoesNotRestartOperation() {
        val entered = CountDownLatch(1); val release = CountDownLatch(1)
        val factory = Factory()
        factory.runtime.before = { if (it is EngineCommand.Start) { entered.countDown(); check(release.await(20, TimeUnit.SECONDS)) } }
        try { host(factory) { _, model ->
            ui.onNodeWithText("Новая игра").performClick()
            assertTrue(entered.await(10, TimeUnit.SECONDS))
            val operation = model.state.value.operationId
            toggle(); assertEquals(operation, model.state.value.operationId)
            release.countDown()
            ui.waitUntil(20000) { model.state.value.canSubmit }
            assertEquals(AppThemeMode.Dark, model.theme.value)
            assertEquals(1, factory.runtime.opens.get())
            assertEquals(1, factory.runtime.commands.count { it is EngineCommand.Start })
        } } finally { release.countDown() }
    }

    @Test fun landscapeAppBarKeepsTitleAndControlsInPlace() = host { scenario, _ ->
        scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        ui.waitForIdle(); Thread.sleep(500)
        val tags = listOf("app-bar-title", "theme-toggle", "menu-difficulty", "menu-language")
        val before = bounds(tags); screenshot("menu-landscape-light")
        toggle(); assertEquals(before, bounds(tags)); screenshot("menu-landscape-dark")
        toggle(); assertEquals(before, bounds(tags)); screenshot("menu-landscape-notebook")
        assertTrue(before.getValue("app-bar-title").right <= before.getValue("theme-toggle").left)
    }

    @Test fun notebookLandscapeGameKeepsInputAndKeyboard() = host { scenario, model ->
        scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        Thread.sleep(600); ui.waitForIdle()
        toggle(); toggle()
        ui.onNodeWithText("Новая игра").performClick()
        ui.waitUntil(20000) { model.state.value.canSubmit }; ui.waitForIdle()
        screenshot("game-landscape-notebook")
        ui.onNodeWithTag("city-input").performClick().performTextReplacement("Анапа")
        ui.waitUntil(10000) { ime(scenario) }
        Thread.sleep(600); ui.waitForIdle()
        screenshot("game-landscape-ime-notebook")
        val tags = listOf("game-history", "city-input", "theme-toggle")
        val before = bounds(tags)
        toggle(); toggle(); toggle()
        assertEquals(AppThemeMode.Notebook, model.theme.value)
        assertEquals(before, bounds(tags))
        assertTrue(ime(scenario))
        ui.onNodeWithTag("city-input").assertIsFocused().assertTextContains("Анапа")
        Espresso.pressBack(); ui.waitForIdle()
    }
}

