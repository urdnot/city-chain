package com.cosmicpickle.citychain.session

import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import com.cosmicpickle.citychain.ui.GameScreen
import com.cosmicpickle.citychain.ui.game.ScorePopupFrame
import com.cosmicpickle.citychain.ui.theme.CityGameTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ScoreGainLifecycleTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun foregroundClaimIsVisibleButStopRecreationAndModalNeverReplay() {
        val runtime = InputRuntimeFactory()
        val workers = mutableListOf<TrackedWorker>()
        MenuTestHost.factory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                val worker = TrackedWorker().also { workers.add(it) }
                @Suppress("UNCHECKED_CAST")
                return GameViewModel { GameCoordinator(it, TestSettings, TestScores, runtime, worker) } as T
            }
        }
        try {
            ActivityScenario.launch(MenuTestHost::class.java).use { scenario ->
                lateinit var model: GameViewModel
                scenario.onActivity { model = it.model }
                ui.waitUntil(10000) { model.state.value.canStart }
                model.coordinator.start(model.state.value.menuContext)
                ui.waitUntil(10000) { model.state.value.canSubmit }
                val seen = mutableListOf<ScorePopupFrame>()
                fun render() = scenario.onActivity { activity -> activity.setContent {
                    val state by model.state.collectAsState()
                    CityGameTheme {
                        GameScreen(state, model.coordinator::changeDraft,
                            { state.inputContext?.let(model.coordinator::submit) }, model.coordinator::tapHint, {},
                            scoreFeedback = model.coordinator, onScorePopupFrame = { seen.add(it) })
                    }
                } }
                render(); ui.waitForIdle(); ui.mainClock.autoAdvance = false
                model.coordinator.changeDraft("Афины")
                ui.waitUntil(10000) { model.state.value.draft == "Афины" }
                model.coordinator.submit(model.state.value.inputContext!!)
                ui.waitUntil(10000) { model.state.value.session!!.humanScore > 0 }
                ui.mainClock.advanceTimeBy(128); ui.waitForIdle()
                assertTrue("A real award must reach the presentation host", seen.isNotEmpty())
                assertTrue(model.state.value.scoreGains.isEmpty())
                val score = model.state.value.session!!.humanScore
                scenario.moveToState(Lifecycle.State.CREATED)
                ui.mainClock.advanceTimeByFrame(); ui.waitForIdle()
                val stopped = seen.size
                scenario.moveToState(Lifecycle.State.RESUMED)
                ui.mainClock.advanceTimeBy(160); ui.waitForIdle()
                assertEquals(stopped, seen.size)
                scenario.recreate(); render()
                ui.mainClock.advanceTimeBy(160); ui.waitForIdle()
                assertEquals(stopped, seen.size)
                assertEquals(score, model.state.value.session!!.humanScore)
                model.coordinator.requestExit()
                ui.waitUntil(10000) { model.state.value.completion != null }
                ui.mainClock.advanceTimeBy(160); ui.waitForIdle()
                assertEquals(stopped, seen.size)
                assertTrue(model.state.value.scoreGains.isEmpty())
            }
        } finally {
            ui.mainClock.autoAdvance = true
            MenuTestHost.factory = null
            workers.forEach { it.awaitClosed() }
        }
    }
}
