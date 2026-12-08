package com.cosmicpickle.citychain.data.catalog

import com.cosmicpickle.citychain.domain.ai.testScoreTargets
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.data.settings.LastGameSettings
import com.cosmicpickle.citychain.domain.ai.RandomSource
import com.cosmicpickle.citychain.domain.catalog.AICandidateQuery
import com.cosmicpickle.citychain.domain.engine.*
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.session.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** One bounded real-asset sequence in the same provider/factory; no UI or device settings changes. */
class CatalogMemoryQualificationTest {
    @Test fun repeatedRealCatalogStartsReleasePayloadOn256MiBHeap() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val heap = Runtime.getRuntime()
        val directory = File(context.getExternalFilesDir(null), "catalog-memory-free-issue").apply { mkdirs() }
        val reportFile = File(directory, "qualification.json")
        val phases = JSONArray()
        val report = JSONObject().put("api", Build.VERSION.SDK_INT).put("device", Build.MODEL)
            .put("debuggable", context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0)
            .put("max_heap_bytes", heap.maxMemory()).put("phases", phases).put("complete", false)
        fun save() = reportFile.writeText(report.toString(2))
        fun used() = heap.totalMemory() - heap.freeMemory()
        save()
        assertEquals("Acceptance requires the original 256 MiB managed heap", 268435456L, heap.maxMemory())
        val provider = AndroidCatalogProvider(context)
        val factory = AndroidGameRuntimeFactory(provider, testScoreTargets) { RandomSource { .999999 } }
        // Retain shells, adapters and old runtimes intentionally; never retain a snapshot/City collection.
        val closedBundles = mutableListOf<AndroidCatalogBundle>()
        val closedRuntimes = mutableListOf<GameRuntime>()
        val closedLookups = mutableListOf<com.cosmicpickle.citychain.domain.search.PlayerCitiesLookup>()
        val sequence = listOf(GameLanguage.English, GameLanguage.English, GameLanguage.Russian,
            GameLanguage.English, GameLanguage.Russian, GameLanguage.Ukrainian, GameLanguage.English,
            GameLanguage.Russian, GameLanguage.English, GameLanguage.Ukrainian)
        for ((index, language) in sequence.withIndex()) {
            assertEquals(0, provider.retainedViewCount)
            closedBundles.forEach { assertFalse(it.ownsPayload) }
            val phase = JSONObject().put("index", index).put("language", language.code)
                .put("heap_before_open", used()).put("stage", "opening")
            phases.put(phase); save()
            val start = SystemClock.elapsedRealtimeNanos()
            val runtime = factory.open(LastGameSettings(Difficulty.Easy, language), OperationCancellation())
            val bundle = provider.getOrOpen(language)
            try {
                phase.put("open_ns", SystemClock.elapsedRealtimeNanos() - start).put("heap_open", used())
                    .put("preparation_ns", JSONObject(bundle.preparationTimingsNanos))
                    .put("catalog_sha256", bundle.catalogSha256).put("catalog_version", bundle.catalogVersion)
                    .put("stage", "open")
                save()
                assertTrue(bundle.ownsPayload); assertEquals(1, provider.retainedViewCount)
                val key = when (language) {
                    GameLanguage.English -> "london"
                    GameLanguage.Ukrainian -> "київ"
                    else -> "москва"
                }
                assertTrue(bundle.playerLookup.findExact(key).isNotEmpty())
                var aiCandidates = 0
                bundle.aiStore.visitCandidates(AICandidateQuery(null, 1)) { candidate ->
                    assertEquals(language, candidate.data.language); aiCandidates++
                }
                assertTrue(aiCandidates > 0)
                val sessionId = "memory-$index"
                val result = runtime.execute(EngineCommand.Start(CommandHeader("start-$index", sessionId, 0), runtime.config), OperationCancellation())
                assertTrue(result.toString(), result is EngineResult.Applied)
                phase.put("ai_candidates", aiCandidates).put("heap_before_close", used())
            } finally { runtime.close() }
            assertFalse(bundle.ownsPayload); assertEquals(0, provider.retainedViewCount)
            closedBundles.add(bundle); closedRuntimes.add(runtime); closedLookups.add(bundle.playerLookup)
            assertThrows(CatalogClosedException::class.java) { runtime.readGameplay(listOf("2643743"), OperationCancellation()) }
            phase.put("heap_after_close", used()).put("payload_owned_after_close", bundle.ownsPayload)
                .put("cached_views_after_close", provider.retainedViewCount).put("stage", "closed")
            save()
        }
        closedBundles.forEach { assertFalse(it.ownsPayload) }
        closedLookups.forEach { lookup -> assertThrows(CatalogClosedException::class.java) { lookup.findExact("london") } }
        // Diagnostics only, after all production-like reopenings; no forced GC enables the chain.
        heap.gc()
        report.put("heap_after_final_diagnostic_gc", used()).put("retained_shells", closedBundles.size)
            .put("retained_runtimes", closedRuntimes.size).put("complete", true)
        save()
    }
}
