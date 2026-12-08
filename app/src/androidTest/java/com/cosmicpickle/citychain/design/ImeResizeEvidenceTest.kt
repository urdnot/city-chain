package com.cosmicpickle.citychain.design

import android.content.Intent
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import java.io.File

class ImeResizeEvidenceTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
        .bufferedReader().use { it.readText().trim() }
    private fun node(tag: String) = ui.onNodeWithTag(tag, useUnmergedTree = true)
    private fun save(name: String, write: (File) -> Unit) {
        val dir = File(instrumentation.targetContext.getExternalFilesDir(null), "ime-resize-evidence").apply { mkdirs() }
        val file = File(dir, name); write(file)
        shell("mkdir -p /data/local/tmp/ime-resize-evidence")
        shell("cp ${file.absolutePath} /data/local/tmp/ime-resize-evidence/$name")
    }
    @Test fun captureMeasuredAndControlledStatesAndTransition() {
        val previous = shell("settings get secure show_ime_with_hard_keyboard")
        shell("settings put secure show_ime_with_hard_keyboard 1")
        try {
            ActivityScenario.launch<GamePrototypeActivity>(Intent(instrumentation.targetContext, GamePrototypeActivity::class.java)
                .putExtra("resize", true).putExtra("fixture", "three-lines")).use { scenario ->
                fun settle() { ui.mainClock.advanceTimeBy(600); ui.waitForIdle(); SystemClock.sleep(500) }
                fun capture(name: String) {
                    ui.waitForIdle(); instrumentation.waitForIdleSync(); SystemClock.sleep(100)
                    val json = JSONObject().put("file", "$name.png")
                    scenario.onActivity {
                        val cache = it.resizeModel!!.cache.imeCache.value.heights
                        val p = it.resizeModel!!.controller.placement!!
                        json.put("controlled", name.startsWith("controlled") || name.startsWith("transition"))
                            .put("imeStateOverride", it.resizeIme ?: JSONObject.NULL)
                            .put("closedHeightPx", it.resizeModel!!.controller.closedHeight)
                            .put("availableOverridePx", it.resizeHeightPx ?: JSONObject.NULL)
                            .put("scenario", p.scenario.name).put("targetHeightPx", p.targetHeight)
                            .put("targetOffsetsPx", JSONArray(p.offsets)).put("gapPx", p.gap.toDouble())
                            .put("imeAvailableHeightPx", cache.imeAvailableHeightPx ?: JSONObject.NULL)
                            .put("baseAvailableHeightPx", cache.baseAvailableHeightPx ?: JSONObject.NULL)
                            .put("writeCount", it.resizeModel!!.cache.writes.size)
                    }
                    val bounds = JSONObject()
                    for (tag in listOf("game-viewport", "game-history", "city-input", "city-submit")) {
                        val r = node(tag).fetchSemanticsNode().boundsInWindow
                        bounds.put(tag, JSONArray(listOf(r.left, r.top, r.right, r.bottom)))
                    }
                    json.put("boundsPx", bounds)
                    save("$name.png") { file -> file.outputStream().use { instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) } }
                    save("$name.json") { it.writeText(json.toString(2)) }
                }
                node("city-input").assertExists(); settle(); SystemClock.sleep(600)
                capture("game-ime-closed")
                node("city-input").performClick()
                ui.waitUntil(10000) { shell("dumpsys input_method").contains("mInputShown=true") }
                settle(); capture("game-ime-open")
                save("real-ime.txt") { it.writeText(shell("dumpsys input_method")) }
                Espresso.pressBack()
                ui.waitUntil(10000) { !shell("dumpsys input_method").contains("mInputShown=true") }
                settle(); capture("real-b-return")
                scenario.onActivity { it.resizeIme = true; it.resizeHeightPx = 1000 }
                settle(); capture("controlled-a-open")
                scenario.onActivity { it.resizeIme = false; it.resizeHeightPx = null }
                settle(); capture("controlled-a-closed")
                scenario.recreate(); settle(); capture("controlled-a-reentry")
                scenario.onActivity { it.resizeIme = true; it.resizeHeightPx = 785 }
                settle(); capture("controlled-b-open")
                scenario.onActivity { it.resizeIme = false; it.resizeHeightPx = null }
                settle(); capture("controlled-b-return")
                scenario.onActivity { it.resizeIme = true; it.resizeHeightPx = 500 }
                settle(); capture("controlled-c-input")
                node("game-history").performScrollTo(); settle(); capture("controlled-c-history")
                scenario.onActivity { it.resizeIme = false; it.resizeHeightPx = null }
                settle(); capture("controlled-c-return")
                ui.mainClock.autoAdvance = false
                scenario.onActivity { it.resizeIme = true; it.resizeHeightPx = 785 }
                repeat(7) { index ->
                    ui.mainClock.advanceTimeBy(40)
                    capture("transition-${index.toString().padStart(2, '0')}")
                }
                ui.mainClock.autoAdvance = true; settle()
            }
        } finally { shell(if (previous == "null") "settings delete secure show_ime_with_hard_keyboard" else "settings put secure show_ime_with_hard_keyboard $previous") }
    }
}
