package com.cosmicpickle.citychain.session

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.espresso.Espresso
import java.io.File
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.data.settings.LastGameSettings
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.ui.game.portraitReference
import com.cosmicpickle.citychain.ui.localization.GameStrings
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class PaidHintCatalogTest {
    @get:Rule val ui = createEmptyComposeRule()

    private fun checkSpacing(): String {
        val target = ui.onNodeWithTag("city-hint").fetchSemanticsNode().boundsInWindow
        val frame = ui.onNodeWithTag("city-hint-frame", true).fetchSemanticsNode().boundsInWindow
        val editor = ui.onNodeWithTag("city-input").fetchSemanticsNode().boundsInWindow
        val submit = ui.onNodeWithTag("city-submit").fetchSemanticsNode().boundsInWindow
        val left = editor.left - frame.right
        val right = submit.left - editor.right
        assertTrue(target.right <= editor.left && right > 0f)
        assertEquals(target.center.x, frame.center.x, 1f)
        assertEquals("Visible gaps in pixels", right, left, 1f)
        assertEquals("Scaled 8 dp gap", frame.width * 8f / 40f, right, 1f)
        return "frame=$frame\neditor=$editor\nsubmit=$submit\n"
    }

    private fun captureRow(activity: ActivityScenario<MenuTestHost>, language: GameLanguage) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        fun keyboard(): Boolean {
            var visible = false
            activity.onActivity {
                visible = ViewCompat.getRootWindowInsets(it.window.decorView)
                    ?.isVisible(WindowInsetsCompat.Type.ime()) == true
            }
            return visible
        }
        fun capture(open: Boolean) {
            ui.waitUntil(10000) { keyboard() == open }
            SystemClock.sleep(900) // Allow IME measurement and layout to settle.
            val bulb = ui.onNodeWithTag("city-hint").performScrollTo().assertIsDisplayed()
            ui.waitForIdle()
            // UiAutomation captures the composed display, which can lag the semantics scroll.
            instrumentation.uiAutomation.waitForIdle(300, 5000)
            val node = bulb.fetchSemanticsNode()
            val frame = ui.onNodeWithTag("city-hint-frame", true).fetchSemanticsNode().boundsInWindow
            val editor = ui.onNodeWithTag("city-input").fetchSemanticsNode().boundsInWindow
            assertEquals(editor.top, frame.top, 1f)
            assertEquals(editor.bottom, frame.bottom, 1f)
            val geometry = checkSpacing()
            assertEquals(node.boundsInWindow.width * 40f / 48f, frame.width, 1f)
            assertEquals(node.size.height.toFloat(), node.boundsInWindow.height, 1f)
            val visible = android.graphics.Rect()
            activity.onActivity { it.window.decorView.getWindowVisibleDisplayFrame(visible) }
            assertTrue("Hint must stay above the IME", node.boundsInWindow.bottom <= visible.bottom + 1)
            assertEquals(open, keyboard())
            // Keep display coordinates on rotated API 24 tablets.
            val image = android.os.ParcelFileDescriptor.AutoCloseInputStream(
                instrumentation.uiAutomation.executeShellCommand("screencap -p")
            ).use { requireNotNull(android.graphics.BitmapFactory.decodeStream(it)) }
            val orientation = if (image.width > image.height) "landscape" else "portrait"
            val suffix = if (open) "open" else "closed"
            val dir = File(instrumentation.targetContext.getExternalFilesDir(null), "inline-hint").apply { mkdirs() }
            try {
                File(dir, "$language-$orientation-$suffix.txt").writeText(geometry)
                File(dir, "$language-$orientation-$suffix.png").outputStream().use {
                    check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
            } finally { image.recycle() }
        }
        val field = ui.onNodeWithTag("city-input")
        field.performClick()
        field.performTextReplacement((requireNotNull(language.portraitReference) + " ").repeat(3))
        capture(true)
        field.performTextClearance()
        Espresso.pressBack()
        capture(false)
    }

    @Test fun bundledCatalogsProvideEditableHintsUsingConfiguredPrice() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val price = context.resources.getInteger(R.integer.city_hint_cost_points)
        assertEquals(500, price)
        for (language in listOf(GameLanguage.English, GameLanguage.Russian, GameLanguage.Ukrainian)) {
            val selection = LastGameSettings(language = language)
            val settings = object : com.cosmicpickle.citychain.data.settings.LastGameSettingsRepository by TestSettings {
                override val settings = flowOf(selection)
                override suspend fun read() = selection
            }
            MenuTestHost.factory = GameViewModelFactory(settings, TestScores, { AndroidGameRuntimeFactory(context) {
                com.cosmicpickle.citychain.domain.ai.KotlinRandomSource(kotlin.random.Random(42))
            } })
            try {
                ActivityScenario.launch(MenuTestHost::class.java).use { activity ->
                    lateinit var model: GameViewModel
                    activity.onActivity { model = it.model }
                    ui.waitUntil(30000) { model.state.value.canStart }
                    ui.onNodeWithTag("menu-start").performScrollTo().performClick()
                    ui.waitUntil(60000) { model.state.value.canSubmit }
                    val before = model.state.value.session!!
                    assertEquals(language, before.config.language)
                    assertEquals(price, before.config.hintCostPoints)
                    if (InstrumentationRegistry.getArguments().getString("captureInlineHint") == "true") {
                        val targetTheme = when (language) {
                            GameLanguage.Russian -> AppThemeMode.Dark
                            GameLanguage.Ukrainian -> AppThemeMode.Notebook
                            else -> AppThemeMode.Light
                        }
                        repeat(2) {
                            if (model.theme.value != targetTheme) {
                                ui.onNodeWithTag("theme-toggle").performClick()
                                ui.waitForIdle()
                            }
                        }
                        assertEquals(targetTheme, model.theme.value)
                        captureRow(activity, language)
                    }
                    val description = GameStrings(context, language).text(R.string.city_hint_cost, price)
                    val bulb = ui.onNodeWithTag("city-hint").assertContentDescriptionEquals(description)
                    bulb.performScrollTo().assert(hasAnyAncestor(hasTestTag("game-input-row")))
                    checkSpacing()
                    ui.onNode(hasText("−$price") and hasAnyAncestor(hasTestTag("city-hint")),
                        useUnmergedTree = true).assertDoesNotExist()
                    // Tap halfway through the left padding outside the visible frame.
                    bulb.performTouchInput { click(androidx.compose.ui.geometry.Offset(width / 24f, center.y)) }
                    ui.waitUntil(30000) { model.state.value.session?.paidHint != null }
                    val hint = model.state.value.session!!.paidHint!!
                    assertFalse(hint.cityId in before.usedCityIds)
                    assertEquals(hint.name, model.state.value.draft)
                    assertSame(before.history, model.state.value.session!!.history)
                    ui.onNodeWithTag("city-submit").performClick()
                    ui.waitUntil(30000) { model.state.value.session!!.humanCorrectMoves == 1 }
                    val move = model.state.value.session!!.history.moves[1]
                    assertEquals(hint.name, move.playedName)
                    assertEquals(hint.cityId == move.cityId, move.points == 0L)
                }
            } finally { MenuTestHost.factory = null }
        }
    }
}
