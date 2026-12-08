package com.cosmicpickle.citychain.data.catalog

import com.cosmicpickle.citychain.domain.ai.testScoreTargets
import android.database.CursorWrapper
import android.os.CancellationSignal
import android.os.OperationCanceledException
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.domain.ai.*
import com.cosmicpickle.citychain.domain.catalog.*
import com.cosmicpickle.citychain.domain.engine.*
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.scoring.PlayerScoreCalculator
import com.cosmicpickle.citychain.domain.search.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicInteger

class CatalogAdaptersTest {
    @Test fun sqlParityAndCursorOwnership() = withProvider { provider, source, _ ->
        val base = provider.getOrOpen()
        val opened = AtomicInteger()
        val closed = AtomicInteger()
        val db = CatalogCompatibility.open(base.databaseFile)
        val owner = AndroidCatalogBundle(CatalogInstaller.Installed(db, base.profile, source.info, base.databaseFile, emptyMap()),
            CatalogCursorFactory { database, sql, args, signal ->
                opened.incrementAndGet()
                object : CursorWrapper(CatalogCompatibility.query(database, sql, signal, args)) {
                    override fun close() { super.close(); closed.incrementAndGet() }
                }
            })
        try {
            val actual = CityNameResolver(owner.playerLookup)
            val snapshot = base.reference()
            val expected = CityNameResolver(snapshot.lookup)
            for (input in listOf("Москва", "Столица", "Москв", "Сталца", "А", "!!!")) {
                assertEquals(resolutionKey(expected.resolve(input)), resolutionKey(actual.resolve(input)))
            }
            assertEquals(snapshot.cities["1"], owner.playerLookup.findName("1", "Столица")!!.city)
            assertEquals(snapshot.gameplay["1"], owner.gameplayLookup.find("1"))
            assertNull(owner.gameplayLookup.find("unknown"))
            assertTrue(opened.get() > 0); assertEquals(opened.get(), closed.get())
            val beforeAi = opened.get()
            val query = AICandidateQuery(null, 3)
            owner.aiStore.visitCandidates(query) { }
            try { owner.aiStore.visitCandidates(query) { error("callback") }; fail("Callback failure swallowed") } catch (_: IllegalStateException) { }
            val signal = CancellationSignal()
            try { owner.read(signal) { owner.aiStore.visitCandidates(query) { signal.cancel() } }; fail("Cancel ignored") }
            catch (_: CancellationException) { }
            assertEquals(beforeAi + 3, opened.get()); assertEquals(opened.get(), closed.get())
            val used = setOf("1", "9000000000")
            assertNull(AIMovePlanner(owner.aiStore, RandomSource { 0.5 }).chooseMove(Difficulty.Hard, null, used, SelectionMode.APP_MOVE))
            assertEquals(beforeAi + 4, opened.get()); assertEquals(opened.get(), closed.get())
            owner.close()
            try { owner.aiStore.visitCandidates(query) { }; fail("Closed store accepted") } catch (_: CatalogClosedException) { }
        } finally { owner.close(); base.close() }
    }

    @Test fun nativeCancelAndMidstreamCancelDoNotCommit() = withProvider { provider, source, _ ->
        val base = provider.getOrOpen()
        val native = AndroidCatalogBundle(CatalogInstaller.Installed(CatalogCompatibility.open(base.databaseFile), base.profile,
            source.info, base.databaseFile, emptyMap()), CatalogCursorFactory { _, _, _, _ -> throw OperationCanceledException() })
        try {
            val engine = native.newEngine(testScoreTargets)
            try { native.execute(engine, EngineCommand.Start(CommandHeader("native", "s", 0), native.sessionConfig(Difficulty.Hard))); fail("Native cancellation swallowed") }
            catch (cancelled: CancellationException) { assertTrue(cancelled.cause is OperationCanceledException) }
            assertNull(engine.snapshot())
            val signal = CancellationSignal()
            val midstream = base.newEngine(testScoreTargets, RandomSource { signal.cancel(); 0.5 })
            try { base.execute(midstream, EngineCommand.Start(CommandHeader("mid", "s", 0), base.sessionConfig(Difficulty.Hard)), signal); fail("Midstream cancellation swallowed") }
            catch (_: CancellationException) { }
            assertNull(midstream.snapshot())
            assertEquals(2, base.playerLookup.findExact("москва").size)
            Thread.currentThread().interrupt()
            try { base.gameplayLookup.find("1"); fail("Interrupt ignored") } catch (_: CancellationException) { }
            finally { Thread.interrupted() }
        } finally { native.close(); base.close() }
    }

    @Test fun realAssetCandidateParityAndGame() {
        val owner = AndroidCatalogProvider(InstrumentationRegistry.getInstrumentation().targetContext).getOrOpen()
        try {
            val snapshot = owner.reference()
            val candidates = snapshot.cities.values.map { AICandidate(it, snapshot.gameplay.getValue(it.id)) }
            val reference = InMemoryAICitiesStore(candidates, owner.catalogVersion)
            for (level in 1..3) for (letter in listOf<Char?>(null) + ('а'..'я').toList() + listOf('ё', 'ъ', 'ы', 'ь', 'я')) {
                val query = AICandidateQuery(letter, level, requireLastLetter = true)
                val endings = mutableMapOf<String, Char?>()
                val expected = mutableMapOf<String, CityGameplayData>()
                val actual = mutableMapOf<String, CityGameplayData>()
                reference.visitCandidates(query) {
                    expected[it.cityId] = it.data
                    endings[it.cityId] = it.lastLetter
                }
                owner.aiStore.visitCandidates(query) {
                    assertEquals(endings.getValue(it.cityId), it.lastLetter)
                    assertNull(actual.put(it.cityId, it.data))
                    assertEquals(snapshot.cities.getValue(it.cityId).names.getValue(owner.language).canonicalName, it.canonicalName)
                }
                assertEquals("letter=$letter, level=$level", expected, actual)
            }
            val engine = owner.newEngine(testScoreTargets, RandomSource { 0.999999 })
            val config = owner.sessionConfig(Difficulty.Hard)
            val started = owner.execute(engine, EngineCommand.Start(CommandHeader("start", "smoke", 0), config)) as EngineResult.Applied
            val before = started.snapshot
            val human = candidates.first { candidate ->
                val name = owner.playerLookup.findName(candidate.cityId, candidate.canonicalName)!!
                name.firstSymbol.letter == before.requiredFirstLetter && candidate.cityId !in before.usedCityIds &&
                    owner.playerLookup.findExact(name.normalizedKey).map { it.name.cityId }.distinct().size == 1
            }
            val submitted = owner.execute(engine, EngineCommand.Submit(CommandHeader("human", "smoke", before.revision), human.canonicalName)) as EngineResult.Applied
            assertEquals(GameStatus.AppTurn, submitted.snapshot.status)
            assertEquals(PlayerScoreCalculator.calculatePoints(human.data.familiarityRank).toLong(), submitted.snapshot.humanScore)
            assertEquals(2, submitted.snapshot.usedCityIds.size)
            val response = owner.execute(engine, EngineCommand.MakeAiMove(CommandHeader("ai", "smoke", submitted.snapshot.revision)))
            assertTrue(response is EngineResult.Applied)
            assertEquals(GameStatus.HumanTurn, response.snapshot!!.status)
            assertEquals(3, response.snapshot!!.usedCityIds.size)
            assertEquals(config, response.snapshot!!.config)
        } finally { owner.close() }
    }
}

internal fun resolutionKey(result: NameResolution): String = when (result) {
    is NameResolution.Exact -> "exact:" + result.candidates.joinToString { "${it.name.cityId}/${it.name.playedName}/${it.distance}/${it.name.lastSymbol.range}" }
    is NameResolution.Fuzzy -> "fuzzy:" + result.candidates.joinToString { "${it.name.cityId}/${it.name.playedName}/${it.distance}/${it.name.lastSymbol.range}" }
    is NameResolution.Invalid -> "invalid:${result.reason}"
    NameResolution.NoMatch -> "none"
}
