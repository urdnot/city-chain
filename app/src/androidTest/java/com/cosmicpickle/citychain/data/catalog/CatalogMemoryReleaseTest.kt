package com.cosmicpickle.citychain.data.catalog

import com.cosmicpickle.citychain.domain.ai.testScoreTargets
import android.os.CancellationSignal
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.data.settings.LastGameSettings
import com.cosmicpickle.citychain.domain.ai.RandomSource
import com.cosmicpickle.citychain.domain.catalog.AICandidateQuery
import com.cosmicpickle.citychain.domain.engine.CommandHeader
import com.cosmicpickle.citychain.domain.engine.EngineCommand
import com.cosmicpickle.citychain.session.AndroidGameRuntimeFactory
import com.cosmicpickle.citychain.session.OperationCancellation
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicBoolean

class CatalogMemoryReleaseTest {
    @Test fun closeDropsPayloadEvenWhenShellAndAdaptersStayReferenced() = withProvider { provider, _, _ ->
        val owner = provider.getOrOpen()
        val player = owner.playerLookup; val gameplay = owner.gameplayLookup; val ai = owner.aiStore
        val engine = owner.newEngine(testScoreTargets)
        val file = owner.databaseFile; val version = owner.catalogVersion; val hash = owner.catalogSha256
        val rules = owner.rulesVersion; val language = owner.language; val timings = owner.preparationTimingsNanos
        owner.read {
            assertThrows(CatalogBusyException::class.java) { owner.close() }
            assertTrue(owner.ownsPayload); assertEquals(1, provider.retainedViewCount)
            assertSame(owner, provider.getOrOpen())
            assertEquals(2, player.findExact("москва").size)
        }
        owner.close(); owner.close()
        assertFalse(owner.ownsPayload); assertEquals(0, provider.retainedViewCount)
        assertEquals(file, owner.databaseFile); assertEquals(version, owner.catalogVersion)
        assertEquals(hash, owner.catalogSha256); assertEquals(rules, owner.rulesVersion)
        assertEquals(language, owner.language); assertEquals(timings, owner.preparationTimingsNanos)
        assertEquals(language, player.language); assertEquals(version, gameplay.catalogVersion)
        for (call in listOf<() -> Unit>(
            { owner.read { owner.repository.loadCities(listOf("1")) } }, { owner.read {} }, { player.findExact("москва") },
            { player.findSimilar("москва", 1, null) }, { player.findName("1", "Москва") },
            { gameplay.find("1") }, { ai.visitCandidates(AICandidateQuery(null, 3)) {} },
            { owner.execute(engine, EngineCommand.MakeAiMove(CommandHeader("closed", "closed", 0))) },
        )) assertThrows(CatalogClosedException::class.java, call)
        assertEquals(0, provider.retainedViewCount)
    }

    @Test fun delayedCloseReleasesGateAndCannotEvictReplacement() = SmallCatalog.withFile { file, manifest ->
        val directory = File(file.parentFile, "memory-race-${System.nanoTime()}")
        val source = TestCatalogSource(file, manifest)
        val reached = CountDownLatch(1); val resume = CountDownLatch(1)
        val delayFirst = AtomicBoolean(true)
        val provider = AndroidCatalogProvider(CatalogInstaller(directory, source)) { notify ->
            if (delayFirst.compareAndSet(true, false)) { reached.countDown(); check(resume.await(10, TimeUnit.SECONDS)) }
            notify()
        }
        val executor = Executors.newFixedThreadPool(2)
        val first = provider.getOrOpen()
        var replacement: AndroidCatalogBundle? = null
        try {
            val close = executor.submit { first.close() }
            assertTrue(reached.await(10, TimeUnit.SECONDS))
            // Force the source-copy path so the callback can inspect ownership before preparation.
            first.databaseFile.writeText("corrupt isolated cache")
            source.beforeOpen = { assertEquals(0, provider.retainedViewCount); assertFalse(first.ownsPayload) }
            replacement = executor.submit<AndroidCatalogBundle> {
                // Acquiring the old gate here proves the close callback is outside that gate.
                assertFalse(first.ownsPayload)
                provider.getOrOpen()
            }.get(10, TimeUnit.SECONDS)
            assertNotSame(first, replacement); assertEquals(1, provider.retainedViewCount)
            resume.countDown(); close.get(10, TimeUnit.SECONDS)
            assertSame(replacement, provider.getOrOpen())
            assertEquals(2, replacement.playerLookup.findExact("москва").size)
        } finally {
            resume.countDown(); executor.shutdown(); check(executor.awaitTermination(10, TimeUnit.SECONDS))
            first.close(); replacement?.close()
            directory.listFiles()?.forEach { it.delete() }; directory.delete()
        }
    }

    @Test fun failedReopenAndRuntimeDisposalDoNotRetainClosedPayload() = withProvider { provider, source, _ ->
        val old = provider.getOrOpen(); old.close()
        old.databaseFile.writeText("corrupt isolated cache")
        source.beforeOpen = { throw IOException("injected reopen failure") }
        assertThrows(IOException::class.java) { provider.getOrOpen() }
        assertFalse(old.ownsPayload); assertEquals(0, provider.retainedViewCount)
        val signal = CancellationSignal()
        source.beforeOpen = { signal.cancel() }
        assertThrows(CancellationException::class.java) { provider.getOrOpen(signal) }
        assertFalse(old.ownsPayload); assertEquals(0, provider.retainedViewCount)
        source.beforeOpen = {}
        val factory = AndroidGameRuntimeFactory(provider, testScoreTargets) { RandomSource { .999999 } }
        val runtime = factory.open(LastGameSettings(language = GameLanguage.Russian), OperationCancellation())
        val current = provider.getOrOpen()
        assertEquals(1, provider.retainedViewCount)
        runtime.close(); runtime.close()
        assertFalse(current.ownsPayload); assertEquals(0, provider.retainedViewCount)
        assertThrows(CatalogClosedException::class.java) { runtime.readGameplay(listOf("1"), OperationCancellation()) }
        assertThrows(CatalogClosedException::class.java) { runtime.execute(
            EngineCommand.MakeAiMove(CommandHeader("old-runtime", "old", 0)), OperationCancellation()) }
        val reopened = factory.open(LastGameSettings(language = GameLanguage.Russian), OperationCancellation())
        assertEquals(runtime.config, reopened.config)
        assertEquals(1, provider.retainedViewCount)
        reopened.close(); assertEquals(0, provider.retainedViewCount)
    }
}
