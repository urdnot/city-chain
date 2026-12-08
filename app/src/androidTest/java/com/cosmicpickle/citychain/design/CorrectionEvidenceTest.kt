package com.cosmicpickle.citychain.design

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Evidence from real drawing/input, kept outside the app's UTP-uninstalled storage. */
class CorrectionEvidenceTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val automation get() = instrumentation.uiAutomation
    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).bufferedReader().use { it.readText().trim() }
    private fun preserve(name: String, write: (File) -> Unit) {
        val dir = File(instrumentation.targetContext.getExternalFilesDir(null), "correction-evidence").apply { mkdirs() }
        val file = File(dir, name); write(file)
        shell("mkdir -p /data/local/tmp/correction-evidence")
        shell("cp ${file.absolutePath} /data/local/tmp/correction-evidence/$name")
    }
    private fun capture(name: String) {
        ui.waitForIdle(); instrumentation.waitForIdleSync()
        // Compose idleness can precede the native window's first presented frame.
        SystemClock.sleep(500)
        preserve("$name.png") { file -> file.outputStream().use { automation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }
    private fun host(fixture: String, block: (ActivityScenario<GamePrototypeActivity>) -> Unit) {
        val context = instrumentation.targetContext
        ActivityScenario.launch<GamePrototypeActivity>(Intent(context, GamePrototypeActivity::class.java)
            .putExtra("fixture", fixture).putExtra("correction", true)).use(block)
    }

    @Test fun intermediateScrollFramesKeepNamesAndChangeMain() = host("history-scroll") { scenario ->
        val frames = JSONArray()
        ui.onNodeWithTag("game-history").performScrollToIndex(2)
        val mains = mutableSetOf<Int?>()
        for (step in 0..8) {
            if (step > 0) ui.onNodeWithTag("game-history").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 18f) }
            ui.waitForIdle()
            var frame: com.cosmicpickle.citychain.ui.game.HistoryFrame? = null
            scenario.onActivity { frame = it.historyFrame; assertEquals(0, it.eventCount); assertEquals(1000L, it.snapshot.score) }
            val current = requireNotNull(frame)
            mains.add(current.mainIndex)
            val rows = JSONArray()
            current.items.forEach {
                assertTrue(it.scale in (1f / 1.1f)..1f)
                rows.put(JSONObject().put("index", it.index).put("offset", it.offset).put("height", it.height)
                    .put("progress", it.progress.toDouble()).put("scale", it.scale.toDouble()).put("alpha", it.alpha.toDouble()))
            }
            val name = "history-frame-${step.toString().padStart(2, '0')}"
            capture(name)
            frames.put(JSONObject().put("file", "$name.png").put("mainIndex", current.mainIndex).put("viewport", current.viewport).put("items", rows))
        }
        assertTrue(mains.size > 1)
        preserve("history-frames.json") { it.writeText(frames.toString(2)) }
    }

    @Test fun realLatinImeKeysDoNotReplaceOrCompleteWord() {
        val previous = shell("settings get secure show_ime_with_hard_keyboard")
        val previousSubtype = shell("settings get secure selected_input_method_subtype")
        val oldFlags = automation.serviceInfo.flags
        try {
            shell("settings put secure show_ime_with_hard_keyboard 1")
            automation.serviceInfo = automation.serviceInfo.apply { flags = oldFlags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS }
            host("three-lines") { scenario ->
                ui.onNodeWithTag("city-input").performClick()
                var shown = false
                ui.waitUntil(10000) { scenario.onActivity { shown = ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == true }; shown }
                fun nodes(): List<AccessibilityNodeInfo> {
                    val root = automation.windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.root ?: return emptyList()
                    val result = mutableListOf<AccessibilityNodeInfo>()
                    fun visit(node: AccessibilityNodeInfo) { result.add(node); for (i in 0 until node.childCount) node.getChild(i)?.let(::visit) }
                    visit(root); return result
                }
                fun key(label: String) {
                    var target: AccessibilityNodeInfo? = null
                    ui.waitUntil(10000) { target = nodes().firstOrNull { it.contentDescription?.toString()?.equals(label, true) == true || it.text?.toString()?.equals(label, true) == true }; target != null }
                    val rect = Rect(); target!!.getBoundsInScreen(rect)
                    val down = SystemClock.uptimeMillis()
                    for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, rect.exactCenterX(), rect.exactCenterY(), 0)
                        event.source = InputDevice.SOURCE_TOUCHSCREEN; automation.injectInputEvent(event, true); event.recycle()
                    }
                    ui.waitForIdle()
                }
                // Earlier language checks can leave the prepared AOSP IME on Russian.
                // Select Latin through its real switch key instead of assuming its subtype.
                repeat(3) {
                    if (nodes().none { node -> node.contentDescription?.toString()?.equals("t", true) == true })
                        key("Switch language")
                }
                val tree = nodes().joinToString("\n") { "${it.viewIdResourceName} text=${it.text} desc=${it.contentDescription}" }
                preserve("latin-ime-tree.txt") { it.writeText(tree) }
                key("t"); key("e"); key("h"); key("Space")
                preserve("latin-ime-tree.txt") { file -> file.writeText(nodes().joinToString("\n") { "${it.viewIdResourceName} text=${it.text} desc=${it.contentDescription}" }) }
                ui.onNodeWithTag("city-input").assertTextContains("Teh ")
                assertFalse(nodes().any { it.isVisibleToUser && it.viewIdResourceName?.contains("suggestion_word") == true && !it.text.isNullOrEmpty() })
                capture("native-ime-no-completion")
                scenario.onActivity { assertEquals(3, it.snapshot.history.size); assertTrue(it.editorFlags!!.first and android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0) }
            }
        } finally {
            automation.serviceInfo = automation.serviceInfo.apply { flags = oldFlags }
            shell(if (previousSubtype == "null") "settings delete secure selected_input_method_subtype"
                else "settings put secure selected_input_method_subtype $previousSubtype")
            shell(if (previous == "null") "settings delete secure show_ime_with_hard_keyboard" else "settings put secure show_ime_with_hard_keyboard $previous")
        }
    }
}
