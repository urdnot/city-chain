package com.cosmicpickle.citychain.design

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.data.settings.PortraitWindow
import com.cosmicpickle.citychain.data.settings.SettingsStorage
import com.cosmicpickle.citychain.session.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID

class FirstGameDrawTest {
    @get:Rule val ui = createEmptyComposeRule()
    @get:Rule val trace = ImeTrace()

    @Test fun firstDrawWithFreshAndCompatibleSettings() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "first-${UUID.randomUUID()}.preferences_pb")
        val job = SupervisorJob()
        val settings = SettingsStorage.create(file, CoroutineScope(job + Dispatchers.IO))
        try {
            MenuTestHost.factory = GameViewModelFactory(settings, TestScores, { AndroidGameRuntimeFactory(context) })
            val runs = (0..1).map { pass ->
                val start = ui.runOnIdle { trace.draws.size }
                val window = ActivityScenario.launch(MenuTestHost::class.java).use { activity ->
                    lateinit var model: GameViewModel
                    activity.onActivity { model = it.model }
                    ui.waitUntil(30000) { model.state.value.canStart }
                    ui.onNodeWithTag("menu-start").performClick()
                    ui.waitUntil(30000) { model.state.value.canSubmit }
                    ui.mainClock.advanceTimeBy(500)
                    ui.waitForIdle()
                    val body = ui.onNodeWithTag("game-body", true).fetchSemanticsNode()
                    PortraitWindow(body.size.width, body.size.height, context.resources.displayMetrics.densityDpi)
                }
                // Seed only between activities. A live settings update would trigger a separate reflow.
                val base = window.heightPx * 3 / 4
                if (pass == 0) {
                    assertNull(settings.imeCache.value.baseWindow)
                    settings.observePortraitLayout(base, base, null, window)
                    ui.waitUntil(10000) { !settings.imeCache.value.pending }
                } else assertEquals(base, settings.imeCache.value.baseFor(window))
                ui.runOnIdle { trace.draws.drop(start) }
            }
            runs.forEachIndexed { index, frames ->
                assertTrue("No game draw in pass $index", frames.isNotEmpty())
                val first = frames.first()
                assertTrue("Missing sections: $first", first.keys.containsAll(listOf("game-history", "city-input")))
                frames.forEach { assertEquals("Startup pass $index", first, it) }
            }
            assertNotEquals("The compatible base must affect placement",
                runs[0].first()["city-input"], runs[1].first()["city-input"])
        } finally {
            MenuTestHost.factory = null
            runBlocking { job.cancelAndJoin() }
            file.delete()
        }
    }
}
