package com.example.citygame.data.catalog

import android.os.Build
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.example.citygame.data.settings.LastGameSettings
import com.example.citygame.domain.ai.RandomSource
import com.example.citygame.domain.catalog.AICandidateQuery
import com.example.citygame.domain.engine.*
import com.example.citygame.domain.model.*
import com.example.citygame.session.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** One EN/RU real-asset smoke, without UI or changes to user/system settings. */
class ReducedEnglishCatalogTest {
    @Test fun reducedViewsStartAndReleaseWithAllExceptions() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val heap = Runtime.getRuntime()
        val phases = JSONArray()
        val report = JSONObject().put("api", Build.VERSION.SDK_INT).put("device", Build.MODEL)
            .put("build", Build.FINGERPRINT).put("max_heap_bytes", heap.maxMemory()).put("phases", phases).put("complete", false)
        val reportFile = File(context.getExternalFilesDir(null), "reduce-english-catalog-size/smoke.json").apply { parentFile!!.mkdirs() }
        fun save() = reportFile.writeText(report.toString(2))
        fun used() = heap.totalMemory() - heap.freeMemory()
        val provider = AndroidCatalogProvider(context)
        val factory = AndroidGameRuntimeFactory(provider) { RandomSource { .999999 } }
        save()
        for (language in listOf(GameLanguage.English, GameLanguage.Russian)) {
            assertEquals(0, provider.retainedViewCount)
            val phase = JSONObject().put("language", language.code).put("heap_before_open", used()).put("stage", "opening")
            phases.put(phase); save()
            val start = SystemClock.elapsedRealtimeNanos()
            val runtime = factory.open(LastGameSettings(Difficulty.Easy, language), OperationCancellation())
            val bundle = provider.getOrOpen(language)
            try {
                phase.put("open_ns", SystemClock.elapsedRealtimeNanos() - start).put("heap_open", used())
                    .put("preparation_ns", JSONObject(bundle.preparationTimingsNanos)).put("catalog_version", bundle.catalogVersion)
                    .put("catalog_sha256", bundle.catalogSha256).put("stage", "open"); save()
                assertEquals("english-min15000-v1", bundle.catalogVersion)
                val key = if (language == GameLanguage.English) "london" else "москва"
                assertTrue(bundle.playerLookup.findExact(key).isNotEmpty())
                if (language == GameLanguage.English) {
                    // Adamstown (population 46) exercises overlapping capital/easy retention.
                    assertTrue(bundle.playerLookup.findExact("adamstown").any { it.name.cityId == "4030723" })
                    assertEquals(1, bundle.gameplayLookup.find("4030723")!!.difficulty)
                    // Alliance (8522, difficulty 3) was in the baseline, with all its aliases removed.
                    assertNull(bundle.playerLookup.findName("5693164", "Alliance"))
                    assertTrue(bundle.playerLookup.findExact("alliance").none { it.name.cityId == "5693164" })
                    assertNull(bundle.gameplayLookup.find("5693164"))
                }
                var candidates = 0; var capitals = 0; var easy = 0
                bundle.aiStore.visitCandidates(AICandidateQuery(null, 4)) { candidate ->
                    candidates++
                    if (candidate.data.difficulty == 1) easy++
                    if (language == GameLanguage.English) assertNotEquals("5693164", candidate.cityId)
                }
                assertEquals(if (language == GameLanguage.English) 34211 else 33401, candidates)
                assertEquals(if (language == GameLanguage.English) 315 else 375, easy)
                if (language == GameLanguage.English) bundle.read {
                    bundle.query("SELECT COUNT(*) FROM cities c WHERE c.featureCode='PPLC' AND EXISTS (SELECT 1 FROM city_names n WHERE n.cityId=c.id AND n.language='en')", emptyArray()).use {
                        assertTrue(it.moveToFirst()); capitals = it.getInt(0)
                    }
                    assertEquals(241, capitals)
                }
                val result = runtime.execute(EngineCommand.Start(CommandHeader("start-${language.code}", "reduced-${language.code}", 0), runtime.config), OperationCancellation())
                assertTrue(result.toString(), result is EngineResult.Applied)
                phase.put("cities", candidates).put("easy", easy).put("capitals", capitals)
            } finally { runtime.close() }
            assertFalse(bundle.ownsPayload); assertEquals(0, provider.retainedViewCount)
            assertThrows(CatalogClosedException::class.java) { bundle.playerLookup.findExact("london") }
            phase.put("heap_after_close", used()).put("payload_owned_after_close", bundle.ownsPayload)
                .put("cached_views_after_close", provider.retainedViewCount).put("stage", "closed"); save()
        }
        report.put("complete", true); save()
    }
}
