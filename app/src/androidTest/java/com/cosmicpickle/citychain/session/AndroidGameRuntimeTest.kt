package com.cosmicpickle.citychain.session

import com.cosmicpickle.citychain.domain.ai.testScoreTargets
import android.os.Looper
import com.cosmicpickle.citychain.domain.model.Difficulty
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.data.catalog.*
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.data.settings.LastGameSettings
import com.cosmicpickle.citychain.domain.ai.RandomSource
import com.cosmicpickle.citychain.domain.engine.*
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
        val targets = AndroidGameRuntimeFactory(instrumentation.targetContext).targets
        val expected = mapOf(
            Difficulty.Easy to if (alternate) 7000L else 3000L,
            Difficulty.Medium to 4000L,
            Difficulty.Hard to 16500L,
        )
        for ((mode, target) in expected) {
            assertEquals(target, targets.targetFor(mode))
        }
    }

    @Test fun configuredBoosterUsesExactLevelTables() {
        val context = instrumentation.targetContext
        val rules = AndroidGameRuntimeFactory(context).boosterRules()
        val capacities = intArrayOf(50, 70, 98, 137, 192, 269, 376, 527, 738)
        val rates = intArrayOf(2, 3, 4, 5, 8, 11, 15, 21, 30)
        assertArrayEquals(capacities, context.resources.getIntArray(com.cosmicpickle.citychain.R.array.booster_capacities))
        assertArrayEquals(rates, context.resources.getIntArray(com.cosmicpickle.citychain.R.array.booster_decay_rates))
        assertEquals(2457, rules.cap)
        assertEquals(70, rules.bonus)
        assertEquals(50, rules.hintPenalty)
        var full = com.cosmicpickle.citychain.domain.scoring.ScoreBooster(rules)
        repeat(36) { full = full.reward(0) }
        var upper = 0
        for (i in capacities.indices) {
            upper += capacities[i]
            val clock = full.penalize(0, rules.cap - upper).active(true, 0)
            assertEquals(upper - rates[i], clock.value(1_000_000_000L))
        }
    }

    @Test fun bundledCatalogRepliesBelowTargetOnEveryLanguageAndDifficulty() {
        val frequentEndings = mapOf(
            GameLanguage.English to "aneiorsgudyl",
            GameLanguage.Russian to "аниоесрлктду",
            GameLanguage.Ukrainian to "аноіскерлтду",
        )
        var battleGenerationDraws = 0
        val factory = AndroidGameRuntimeFactory(instrumentation.targetContext) {
            RandomSource { if (battleGenerationDraws > 0) { battleGenerationDraws--; 0.0 } else .999999 }
        }
        for (language in listOf(GameLanguage.Russian, GameLanguage.English, GameLanguage.Ukrainian)) {
            for (mode in Difficulty.entries) {
                battleGenerationDraws = if (mode == Difficulty.Hard) 7 else 0
                val runtime = factory.open(LastGameSettings(mode, language), OperationCancellation())
                try {
                    fun apply(command: EngineCommand): com.cosmicpickle.citychain.domain.model.GameSession {
                        val result = runtime.execute(command, OperationCancellation())
                        check(result is EngineResult.Applied) { "$language $mode $command returned $result" }
                        return result.snapshot
                    }
                    val start = apply(EngineCommand.Start(CommandHeader("start", "s", 0), runtime.config))
                    assertEquals(mode == Difficulty.Hard, start.config.battle)
                    assertEquals(mode != Difficulty.Easy, start.survival != null)
                    if (mode == Difficulty.Hard) {
                        val battle = requireNotNull(start.battle)
                        assertEquals(battle.maximumHealth, battle.health)
                        assertEquals(2, battle.shields.size)
                        assertEquals(5000, battle.maximumHealth)
                        assertEquals(1000, battle.shieldValue)
                        assertEquals(2000, battle.floor)
                        val allowed = frequentEndings.getValue(language)
                        assertEquals(allowed.take(2).toList(), battle.attackEndings)
                        assertTrue(battle.shields.all { it == com.cosmicpickle.citychain.domain.model.BattleShield.Ending(allowed.first()) })
                    } else assertNull(start.battle)
                    val hint = apply(EngineCommand.RequestCityHint(CommandHeader("hint", "s", start.revision)))
                    val city = requireNotNull(hint.paidHint) { "$language $mode" }
                    val submitted = apply(EngineCommand.Submit(CommandHeader("play", "s", hint.revision), city.name))
                    // A suggested name can match several cities in the real catalog.
                    val move = submitted.pendingChoice?.let { choice ->
                        apply(EngineCommand.Confirm(CommandHeader("confirm", "s", submitted.revision),
                            choice.token, city.cityId))
                    } ?: submitted
                    if (mode == Difficulty.Hard) {
                        val initial = requireNotNull(start.battle)
                        val battle = requireNotNull(move.battle)
                        val allowed = frequentEndings.getValue(language)
                        assertEquals(allowed.takeLast(2).reversed().toList(), battle.attackEndings)
                        assertEquals(2, battle.attackEndings.distinct().size)
                        assertNotEquals(initial.attackEndings, battle.attackEndings)
                        assertEquals(initial.shields, battle.shields)
                    }
                    val reply = apply(EngineCommand.MakeAiMove(CommandHeader("reply", "s", move.revision)))
                    assertNull("$language $mode", reply.humanVictory)
                    assertEquals(0L, reply.humanScore)
                    assertEquals(3, reply.usedCityIds.size)
                    assertEquals(mode, reply.effectiveAiDifficulty)
                    assertEquals(start.battle?.health, reply.battle?.health)
                    assertEquals(move.battle?.attackEndings, reply.battle?.attackEndings)
                    android.util.Log.i("CatalogReply", "$language $mode " +
                        reply.history.moves.joinToString { "${it.playedName} (${it.cityId})" })
                } finally {
                    runtime.close()
                }
            }
        }
    }

    @Test fun realAssetStartsOnWorkerAndMainThreadGuardRemains() {
        val context = instrumentation.targetContext
        val directory = File(context.cacheDir, "runtime-${UUID.randomUUID()}")
        val provider = AndroidCatalogProvider(CatalogInstaller(directory, BundledCatalogSource(context)))
        val factory = AndroidGameRuntimeFactory(provider, testScoreTargets)
        try {
            instrumentation.runOnMainSync {
                try { factory.open(LastGameSettings(language = GameLanguage.Russian), OperationCancellation()); fail("Main accepted") }
                catch (_: IllegalStateException) { }
            }
            assertNotEquals(Looper.getMainLooper(), Looper.myLooper())
            val runtime = factory.open(LastGameSettings(language = GameLanguage.Russian), OperationCancellation())
            try {
                assertEquals("ru-en-uk-no-districts-v1", runtime.config.catalogVersion)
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
            assertEquals("49284c020a92a4856b98e2b53149db7469f885e468f64891cfdd844490e5310a",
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
        val broken = AndroidGameRuntimeFactory(provider, testScoreTargets) { throw IOException("engine factory") }
        try { broken.open(LastGameSettings(language = GameLanguage.Russian), OperationCancellation()); fail("Failure hidden") }
        catch (_: IOException) { }
        assertTrue(primed.isClosed)
        val factory = AndroidGameRuntimeFactory(provider, testScoreTargets)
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
            fun values(matches: List<com.cosmicpickle.citychain.domain.search.CityNameMatch>) = matches.map {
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
        val factory = AndroidGameRuntimeFactory(provider, testScoreTargets) {
            RandomSource { entered.countDown(); check(release.await(20, TimeUnit.SECONDS)); 0.9 }
        }
        val coordinator = GameCoordinator(scope, TestSettings, factory, worker)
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
        val runtime = AndroidGameRuntimeFactory(provider, testScoreTargets).open(LastGameSettings(language = GameLanguage.Russian), OperationCancellation())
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
