package com.cosmicpickle.citychain.session

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.View
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.MainActivity
import java.io.File
import kotlin.math.roundToInt

private val imeType = WindowInsetsCompat.Type.ime()

@OptIn(ExperimentalComposeUiApi::class)
private fun ComposeTestRule.editorWindow(tag: String): View =
    (onNodeWithTag(tag).fetchSemanticsNode().root as ViewRootForTest).view.rootView

internal fun ComposeTestRule.traceWindow(tag: String, stage: String) {
    val node = onNodeWithTag(tag).fetchSemanticsNode()
    val view = editorWindow(tag)
    runOnUiThread {
        val insets = ViewCompat.getRootWindowInsets(view)
        Log.i("ImeCheck", "$stage $tag bounds=${node.boundsInWindow} focused=${node.config.getOrNull(SemanticsProperties.Focused)} " +
            "window=${view.width}x${view.height} active=${view.hasWindowFocus()} ime=${insets?.isVisible(imeType)} bottom=${insets?.getInsets(imeType)?.bottom}")
    }
}

internal fun <T> ComposeTestRule.withImeEvidence(stage: String, action: () -> T): T = try {
    action()
} catch (failure: Throwable) {
    runCatching {
        val ins = InstrumentationRegistry.getInstrumentation()
        val dir = File(ins.targetContext.getExternalFilesDir(null), "ime-failure").apply { mkdirs() }
        val name = "$stage-${System.currentTimeMillis()}"
        ins.uiAutomation.takeScreenshot()?.let { image ->
            try {
                File(dir, "$name.png").outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            } finally { image.recycle() }
        }
        val tree = onAllNodes(SemanticsMatcher("all") { true }, useUnmergedTree = true)
        File(dir, "$name.txt").writeText(tree.printToString())
    }.exceptionOrNull()?.let(failure::addSuppressed)
    throw failure
}


private fun View.imeVisible() = ViewCompat.getRootWindowInsets(this)?.isVisible(imeType)

private fun systemInput(command: String) {
    val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
    val output = ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("input $command"))
        .bufferedReader().use { it.readText() }
    check(output.isBlank()) { output }
}

internal fun ComposeTestRule.openEditorIme(tag: String, landscape: Boolean) = withImeEvidence("open-$tag") {
    val editor = onNodeWithTag(tag)
    // Rotation can report the new orientation while the previous IME is still closing.
    // Restart the stability interval whenever the window, editor or insets change.
    var previous: List<Any>? = null
    var since = 0L
    waitUntil(15000) {
        val node = onAllNodesWithTag(tag).fetchSemanticsNodes().singleOrNull()
        val sample = node?.let {
            val window = editorWindow(tag)
            runOnUiThread {
                val insets = ViewCompat.getRootWindowInsets(window)
                if (!window.isAttachedToWindow || !window.hasWindowFocus() || !window.isLaidOut ||
                    window.width <= 0 || window.height <= 0 || (window.width > window.height) != landscape ||
                    insets == null
                ) null else listOf(window, window.width, window.height, node.boundsInWindow,
                    insets.isVisible(imeType), insets.getInsets(imeType).bottom)
            }
        }
        val now = SystemClock.uptimeMillis()
        if (previous != sample) since = now
        previous = sample
        sample != null && now - since >= 500
    }
    if (onAllNodes(hasTestTag(tag) and hasAnyAncestor(hasScrollAction())).fetchSemanticsNodes().isNotEmpty()) {
        editor.performScrollTo()
    }
    // Let the window transition finish and route a single tap through Android's input dispatcher.
    // Compose-local touch injection can reach the new editor while the old IME window is closing.
    InstrumentationRegistry.getInstrumentation().uiAutomation.waitForIdle(400, 15000)
    val window = editorWindow(tag)
    val bounds = editor.assertIsDisplayed().assertIsEnabled().fetchSemanticsNode().boundsInWindow
    val origin = IntArray(2)
    runOnUiThread {
        check(window.hasWindowFocus() && !bounds.isEmpty)
        window.getLocationOnScreen(origin)
    }
    val x = origin[0] + bounds.center.x.roundToInt()
    val y = origin[1] + bounds.center.y.roundToInt()
    traceWindow(tag, "tap ($x,$y)")
    systemInput("tap $x $y")
    waitUntil(15000) {
        editor.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Focused) == true &&
            runOnUiThread { window.hasWindowFocus() && window.imeVisible() == true }
    }
    traceWindow(tag, "opened")
}

internal fun ComposeTestRule.hideGameIme(scenario: ActivityScenario<MainActivity>, model: GameViewModel, back: Boolean) = withImeEvidence("hide") {
    val draft = model.state.value.draft
    val window = editorWindow("city-input")
    traceWindow("city-input", if (back) "Back" else "prepare")
    if (back) {
        check(runOnUiThread { window.imeVisible() == true })
        systemInput("keyevent KEYCODE_BACK")
    } else {
        scenario.onActivity { WindowCompat.getInsetsController(it.window, window).hide(imeType) }
    }
    waitUntil(15000) { runOnUiThread { window.hasWindowFocus() && window.imeVisible() == false } }
    waitForIdle()
    val state = model.state.value
    check(state.route == SessionRoute.Game && state.completion == null && state.draft == draft)
    traceWindow("city-input", "hidden")
}
