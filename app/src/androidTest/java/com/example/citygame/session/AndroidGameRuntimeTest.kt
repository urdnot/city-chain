package com.example.citygame.session

import com.example.citygame.domain.ai.testSurrender
import android.os.Looper
import com.example.citygame.domain.model.Difficulty
import com.example.citygame.domain.ai.SurrenderThresholds
import androidx.test.platform.app.InstrumentationRegistry
import com.example.citygame.data.catalog.*
import com.example.citygame.domain.model.GameLanguage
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

    @Test fun configuredVictoryThresholds() {
        val alternate = InstrumentationRegistry.getArguments().getString("alternateBalance") == "true"
        val policy = AndroidGameRuntimeFactory(instrumentation.targetContext).surrender
        val expected = mapOf(
            Difficulty.Easy to if (alternate) SurrenderThresholds(7000, 18) else SurrenderThresholds(6600, 17),
            Difficulty.Medium to SurrenderThresholds(9900, 25),
            Difficulty.Hard to SurrenderThresholds(16500, 41),
        )
        for ((mode, pair) in expected) {
            assertEquals(pair, policy.thresholdsFor(mode))
            assertTrue(policy.shouldSurrender(mode, pair.score, pair.correctMoves, true))
            assertFalse(policy.shouldSurrender(mode, pair.score - 1, pair.correctMoves, true))
            assertFalse(policy.shouldSurrender(mode, pair.score, pair.correctMoves - 1, true))
        }
        assertNull(policy.thresholdsFor(Difficulty.Expert))
    }

    @Test fun configuredBoosterUsesExactLevelTables() {
        val context = instrumentation.targetContext
        val rules = AndroidGameRuntimeFactory(context).boosterRules()
        val capacities = intArrayOf(50, 70, 98, 137, 192, 269, 376, 527, 738)
        val rates = intArrayOf(2, 3, 4, 5, 8, 11, 15, 21, 30)
        assertArrayEquals(capacities, context.resources.getIntArray(com.example.citygame.R.array.booster_capacities))
        assertArrayEquals(rates, context.resources.getIntArray(com.example.citygame.R.array.booster_decay_rates))
        assertEquals(2457, rules.cap)
        assertEquals(70, rules.bonus)
        assertEquals(50, rules.hintPenalty)
        var full = com.example.citygame.domain.scoring.ScoreBooster(rules)
        repeat(36) { full = full.reward(0) }
        var upper = 0
        for (i in capacities.indices) {
            upper += capacities[i]
            val clock = full.penalize(0, rules.cap - upper).active(true, 0)
            assertEquals(upper - rates[i], clock.value(1_000_000_000L))
        }
    }

    @Test fun realAssetStartsOnWorkerAndMainThreadGuardRemains() {
        val context = instrumentation.targetContext
        val directory = File(context.cacheDir, "runtime-${UUID.randomUUID()}")
        val provider = AndroidCatalogProvider(CatalogInstaller(directory, BundledCatalogSource(context)))
        val factory = AndroidGameRuntimeFactory(provider, testSurrender)
        try {
            instrumentation.runOnMainSync {
                try { factory.open(LastGameSettings(language = GameLanguage.Russian), OperationCancellation()); fail("Main accepted") }
                catch (_: IllegalStateException) { }
            }
            assertNotEquals(Looper.getMainLooper(), Looper.myLooper())
            val runtime = factory.open(LastGameSettings(language = GameLanguage.Russian), OperationCancellation())
            try {
                assertEquals("ru-en-uk-stage21-v1", runtime.config.catalogVersion)
                val result = runtime.execute(EngineCommand.Start(CommandHeader("start", "s", 0), runtime.config), OperationCancellation())
                assertTrue(result is EngineResult.Applied)
                assertEquals(1, result.snapshot!!.history.moves.size)
                val id = result.snapshot!!.history.moves.single().cityId
                assertEquals(id, runtime.readGameplay(listOf(id), OperationCancellation()).single().cityId)
                instrumentation.runOnMainSync {
                    try { runtime.readGameplay(listOf(id), OperationCancellation()); fail("Rank on Main accepted") }
                    catch (_: IllegalStateException) { }
                }
                try { runtime.readGameplay(listOf("missing-stage12"), OperationCancellation()); fail("Missing rank hidden") }
                catch (_: IllegalArgumentException) { }
            } finally { runtime.close() }
            assertEquals("79d6ec492b777e854153bc4d4318fdb6e1d709d25abdfa71445c098c7a8fea71",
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
        val broken = AndroidGameRuntimeFactory(provider, testSurrender) { throw IOException("engine factory") }
        try { broken.open(LastGameSettings(language = GameLanguage.Russian), OperationCancellation()); fail("Failure hidden") }
        catch (_: IOException) { }
        assertTrue(primed.isClosed)
        val factory = AndroidGameRuntimeFactory(provider, testSurrender)
        val cancelled = OperationCancellation().apply { cancel() }
        try { factory.open(LastGameSettings(language = GameLanguage.Russian), cancelled); fail("Cancellation hidden") }
        catch (_: CancellationException) { }
        val runtime = factory.open(LastGameSettings(language = GameLanguage.Russian), OperationCancellation())
        runtime.close()
        assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".tmp") })
        assertEquals(1, source.opens.get()) // Reopened the verified installed copy.
    }

    @Test fun androidLookupForwardsLetterBeforeFuzzyCandidatesAreBuilt() = withProvider { provider, _, _ ->
        val bundle = provider.getOrOpen()
        try {
            val global = bundle.playerLookup.findSimilar("москв", 1)
            assertTrue(global.isNotEmpty())
            fun values(matches: List<com.example.citygame.domain.search.CityNameMatch>) = matches.map {
                listOf(it.name.cityId, it.name.playedName, it.name.normalizedKey, it.name.nameKind,
                    it.name.firstSymbol, it.name.lastSymbol, it.distance)
            }
            assertEquals(values(global), values(bundle.playerLookup.findSimilar("москв", 1, 'м')))
            assertTrue(bundle.playerLookup.findSimilar("москв", 1, 'а').isEmpty())
        } finally { bundle.close() }
    }

    @Test fun clearSignalsNativeWorkAndClosesBundleOnlyAfterActiveReadEnds() = withProvider { provider, _, _ ->
        val bundle = provider.getOrOpen()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val worker = TrackedWorker()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val factory = AndroidGameRuntimeFactory(provider, testSurrender) {
            RandomSource { entered.countDown(); check(release.await(20, TimeUnit.SECONDS)); 0.9 }
        }
        val coordinator = GameCoordinator(scope, TestSettings, TestScores, factory, worker)
        try {
            val state = runBlocking { withTimeout(20000) { coordinator.state.first { it.canStart } } }
            coordinator.start(state.menuContext)
            assertTrue(entered.await(20, TimeUnit.SECONDS))
            instrumentation.runOnMainSync { coordinator.close() }
            assertFalse(bundle.isClosed)
            release.countDown()
            worker.awaitClosed()
            assertTrue(bundle.isClosed)
            assertNull(coordinator.state.value.session)
        } finally { release.countDown(); coordinator.close(); worker.awaitClosed(); scope.cancel() }
    }

    @Test fun activeRankReadIsCancelledBeforeWorkerCleanup() = withProvider { provider, _, _ ->
        val runtime = AndroidGameRuntimeFactory(provider, testSurrender).open(LastGameSettings(language = GameLanguage.Russian), OperationCancellation())
        val bundle = provider.getOrOpen()
        val entered = CountDownLatch(1); val release = CountDownLatch(1); val cancelled = CountDownLatch(1)
        val signal = OperationCancellation(); val worker = TrackedWorker()
        val ids = object : AbstractList<String>() {
            override val size = 1
            override fun get(index: Int): String { entered.countDown(); check(release.await(20, TimeUnit.SECONDS)); return "missing" }
        }
        worker.execute {
            try { runtime.readGameplay(ids, signal); fail("Cancellation hidden") }
            catch (_: CancellationException) { cancelled.countDown() }
        }
        try {
            assertTrue(entered.await(20, TimeUnit.SECONDS))
            instrumentation.runOnMainSync { signal.cancel(); worker.execute { runtime.close(); worker.close() } }
            assertFalse(bundle.isClosed); release.countDown()
            worker.awaitClosed(); assertTrue(cancelled.await(1, TimeUnit.SECONDS)); assertTrue(bundle.isClosed)
        } finally { release.countDown() }
    }
}
