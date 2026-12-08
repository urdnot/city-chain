package com.cosmicpickle.citychain.design

import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.ui.game.ImeScenario
import org.junit.rules.TestWatcher
import org.junit.runner.Description

internal fun ComposeTestRule.observeFor(durationMs: Long) {
    val start = android.os.SystemClock.uptimeMillis()
    waitUntil(10_000) {
        mainClock.advanceTimeBy(50)
        android.os.SystemClock.uptimeMillis() - start >= durationMs
    }
    waitForIdle()
}

internal fun ComposeTestRule.awaitMeasurement(host: ActivityScenario<GamePrototypeActivity>, height: Int) {
    // Sampling uses uptime as well as Compose delays. Allow both clocks to progress.
    waitUntil(10_000) {
        mainClock.advanceTimeBy(50)
        var confirmed = false
        host.onActivity {
            val model = requireNotNull(it.resizeModel)
            val state = model.cache.imeCache.value
            val pose = model.controller.placement
            confirmed = state.ready && !state.pending && state.error == null &&
                state.heights.imeAvailableHeightPx == height && model.cache.writes.isNotEmpty() &&
                pose != null && (pose.scenario != ImeScenario.A ||
                    (model.controller.policy.window != null && state.baseFor(model.controller.policy.window) == pose.targetHeight))
        }
        confirmed
    }
    waitForIdle()
}

annotation class NativeMotion(val scale: Int = 1)

class NativeAnimationSettings : TestWatcher() {
    private val saved = linkedMapOf<String, String>()
    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
    ).bufferedReader().use { it.readText().trim() }

    override fun starting(description: Description) {
        val scale = description.getAnnotation(NativeMotion::class.java)?.scale ?: return
        saved["secure show_ime_with_hard_keyboard"] = shell("settings get secure show_ime_with_hard_keyboard")
        shell("settings put secure show_ime_with_hard_keyboard 1")
        for (key in ImeTrace.scales) {
            saved["global $key"] = shell("settings get global $key")
            shell("settings put global $key $scale")
            check(shell("settings get global $key").toFloat() == scale.toFloat())
        }
    }

    override fun finished(description: Description) {
        val failures = mutableListOf<String>()
        for ((key, old) in saved) {
            if (old == "null") {
                if (key.startsWith("global ")) shell("settings put $key 1")
                shell("settings delete $key")
            } else shell("settings put $key $old")
            if (shell("settings get $key") != old) failures.add(key)
        }
        check(failures.isEmpty()) { "Could not restore $failures" }
    }
}
