package com.example.citygame.session

import android.os.Looper
import androidx.test.platform.app.InstrumentationRegistry
import com.example.citygame.data.catalog.*
import com.example.citygame.data.settings.LastGameSettings
import com.example.citygame.domain.ai.RandomSource
import com.example.citygame.domain.engine.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CancellationException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class AndroidGameRuntimeTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test fun realAssetStartsOnWorkerAndMainThreadGuardRemains() {
        val context = instrumentation.targetContext
        val directory = File(context.cacheDir, "runtime-${UUID.randomUUID()}")
        val provider = AndroidCatalogProvider(CatalogInstaller(directory, BundledCatalogSource(context)))
        val factory = AndroidGameRuntimeFactory(provider)
        try {
            instrumentation.runOnMainSync {
                try { factory.open(LastGameSettings(), OperationCancellation()); fail("Main accepted") }
                catch (_: IllegalStateException) { }
            }
            assertNotEquals(Looper.getMainLooper(), Looper.myLooper())
            val runtime = factory.open(LastGameSettings(), OperationCancellation())
            try {
                assertEquals("pplc-ppla-review-v1", runtime.config.catalogVersion)
                val result = runtime.execute(EngineCommand.Start(CommandHeader("start", "s", 0), runtime.config), OperationCancellation())
                assertTrue(result is EngineResult.Applied)
                assertEquals(1, result.snapshot!!.history.moves.size)
            } finally { runtime.close() }
            assertEquals("44db369de0bf1dff0cef905e149d41fb6033c70cc6bde3f55813798109fcb412",
                context.assets.open("catalog/cities-ru.sqlite").use { input ->
                    val digest = java.security.MessageDigest.getInstance("SHA-256")
                    val bytes = ByteArray(65536)
                    while (true) { val count = input.read(bytes); if (count < 0) break; digest.update(bytes, 0, count) }
                    digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
                })
        } finally {
            check(directory.canonicalPath.startsWith(context.cacheDir.canonicalPath + File.separator))
            directory.deleteRecursively()
        }
    }

    @Test fun failedOpenAndCancellationReleaseOwnedResourcesAndAllowReopen() = withProvider { provider, source, dir ->
        val primed = provider.getOrOpen()
        val broken = AndroidGameRuntimeFactory(provider) { throw IOException("engine factory") }
        try { broken.open(LastGameSettings(), OperationCancellation()); fail("Failure hidden") }
        catch (_: IOException) { }
        assertTrue(primed.isClosed)
        val factory = AndroidGameRuntimeFactory(provider)
        val cancelled = OperationCancellation().apply { cancel() }
        try { factory.open(LastGameSettings(), cancelled); fail("Cancellation hidden") }
        catch (_: CancellationException) { }
        val runtime = factory.open(LastGameSettings(), OperationCancellation())
        runtime.close()
        assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".tmp") })
        assertEquals(1, source.opens.get()) // Reopened the verified installed copy.
    }

    @Test fun clearSignalsNativeWorkAndClosesBundleOnlyAfterActiveReadEnds() = withProvider { provider, _, _ ->
        val bundle = provider.getOrOpen()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val worker = TrackedWorker()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val factory = AndroidGameRuntimeFactory(provider) {
            RandomSource { entered.countDown(); check(release.await(20, TimeUnit.SECONDS)); 0.9 }
        }
        val coordinator = GameCoordinator(scope, TestSettings, TestScores, factory, worker)
        try {
            val state = runBlocking { withTimeout(20000) { coordinator.state.first { it.canStart } } }
            coordinator.start(state.actionToken)
            assertTrue(entered.await(20, TimeUnit.SECONDS))
            instrumentation.runOnMainSync { coordinator.close() }
            assertFalse(bundle.isClosed)
            release.countDown()
            worker.awaitClosed()
            assertTrue(bundle.isClosed)
            assertNull(coordinator.state.value.session)
        } finally { release.countDown(); coordinator.close(); worker.awaitClosed(); scope.cancel() }
    }
}
