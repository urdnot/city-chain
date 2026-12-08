package com.cosmicpickle.citychain.session

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class GameViewModelLifecycleTest {
    private class Factory(val runtime: TinyRuntimeFactory) : ViewModelProvider.Factory {
        val workers = mutableListOf<TrackedWorker>()
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val worker = TrackedWorker().also { workers.add(it) }
            @Suppress("UNCHECKED_CAST")
            return GameViewModel { GameCoordinator(it, TestSettings, TestScores, runtime, worker) } as T
        }
    }
    private fun ready(model: GameViewModel) = runBlocking {
        withTimeout(20000) { model.state.first { it.canStart } }
    }

    @Test fun recreationRetainsSameOwnerAndFreshStoreHasNoGameOrDraft() {
        val runtime = TinyRuntimeFactory()
        val factory = Factory(runtime)
        SessionLifecycleHost.factory = factory
        try {
            lateinit var original: GameViewModel
            ActivityScenario.launch(SessionLifecycleHost::class.java).use { scenario ->
                scenario.onActivity { original = it.model }
                val settings = ready(original)
                original.coordinator.start(settings.menuContext)
                val snapshot = runBlocking { withTimeout(20000) { original.state.first { it.canSubmit }.session!! } }
                original.coordinator.changeDraft("Черновик")
                runBlocking { withTimeout(20000) { original.state.first { it.draft == "Черновик" } } }
                scenario.recreate()
                scenario.onActivity {
                    assertSame(original, it.model)
                    assertSame(snapshot, it.model.state.value.session)
                    assertEquals("Черновик", it.model.state.value.draft)
                }
                assertEquals(1, runtime.opens.get())
            }
            factory.workers[0].awaitClosed()
            assertEquals(1, runtime.closes.get())
            ActivityScenario.launch(SessionLifecycleHost::class.java).use { scenario ->
                lateinit var fresh: GameViewModel
                scenario.onActivity { fresh = it.model }
                val state = ready(fresh)
                assertNotSame(original, fresh); assertEquals(SessionRoute.Menu, state.route)
                assertNull(state.session); assertEquals("", state.draft)
                assertTrue(state.settings is SourceState.Ready)
                runBlocking { withTimeout(20000) { fresh.state.first { it.highScores is SourceState.Ready } } }
                assertEquals(1, runtime.opens.get())
            }
            factory.workers[1].awaitClosed()
        } finally { SessionLifecycleHost.factory = null }
    }

    @Test fun finishDoesNotWaitForActiveWorkerButEventuallyClosesIt() {
        val runtime = TinyRuntimeFactory().apply { entered = CountDownLatch(1); release = CountDownLatch(1) }
        val factory = Factory(runtime)
        SessionLifecycleHost.factory = factory
        val scenario = ActivityScenario.launch(SessionLifecycleHost::class.java)
        try {
            lateinit var model: GameViewModel
            scenario.onActivity { model = it.model }
            model.coordinator.start(ready(model).menuContext)
            assertTrue(runtime.entered!!.await(20, TimeUnit.SECONDS))
            scenario.close() // Must return while release is still blocked.
            assertEquals(1L, runtime.release!!.count)
            assertEquals(0, runtime.closes.get())
            runtime.release!!.countDown()
            factory.workers.single().awaitClosed()
            assertEquals(1, runtime.closes.get())
            assertNull(model.state.value.session)
        } finally { runtime.release!!.countDown(); scenario.close(); SessionLifecycleHost.factory = null }
    }
}
