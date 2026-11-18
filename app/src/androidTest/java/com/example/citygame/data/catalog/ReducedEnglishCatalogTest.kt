package com.example.citygame.data.catalog

import android.os.Build
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.example.citygame.data.settings.LastGameSettings
import com.example.citygame.domain.ai.RandomSource
import com.example.citygame.domain.catalog.AICandidateQuery
import com.example.citygame.domain.engine.*
import com.example.citygame.domain.model.*
import com.example.citygame.domain.language.*
import com.example.citygame.domain.search.CityNameResolver
import com.example.citygame.domain.search.NameResolution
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
        val reportFile = File(context.getExternalFilesDir(null), "en-catalog-reimport-according-to-new-apostrophe-rules/smoke.json").apply { parentFile!!.mkdirs() }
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
                val profile = bundle.snapshot.lookup.profile
                assertEquals(GameLanguageProfiles.production.require(language).rulesVersion, profile.rulesVersion)
                phase.put("working_rules_version",profile.rulesVersion)
                    .put("storage_rules_version",bundle.snapshot.metadata.getValue("language.${language.code}.letter_rules_version"))
                assertEquals(if (language == GameLanguage.English) GameLanguageProfiles.ENGLISH_VERSION else GameLanguageProfiles.LEGACY_RUSSIAN_VERSION,
                    bundle.snapshot.metadata.getValue("language.${language.code}.normalization_version"))
                assertEquals("english-apostrophe-v2", bundle.catalogVersion)
                val key = if (language == GameLanguage.English) "london" else "москва"
                assertTrue(bundle.playerLookup.findExact(key).isNotEmpty())
                if (language == GameLanguage.English) {
                    bundle.read {
                        // Source alternateNameId 51872 was merged in v1, restored by this source reimport.
                        bundle.query("SELECT cityId,displayName,normalizedKey FROM city_names WHERE language='en' AND nameId=2000000051872",emptyArray()).use { rows ->
                            assertTrue(rows.moveToFirst())
                            val id=rows.getString(0); val display=rows.getString(1); val storedKey=rows.getString(2)
                            val name=bundle.playerLookup.findName(id,display)!!
                            assertEquals("108782",id)
                            assertEquals("‘Uyūn al Jiwā’",display)
                            assertEquals(storedKey,name.normalizedKey)
                            assertTrue(name.normalizedKey.contains('\''))
                            val storage=GameLanguageProfiles.production.require(language,
                                bundle.snapshot.metadata.getValue("language.en.letter_rules_version"),
                                bundle.snapshot.metadata.getValue("language.en.normalization_version"))
                            assertEquals(storedKey,(storage.normalizer.normalize(display) as NameNormalizationResult.Success).key)
                            val resolver=CityNameResolver(bundle.playerLookup,profile)
                            val ascii=display.replace('’','\'').replace('ʼ','\'')
                            for(glyph in listOf('\'','’','ʼ')) {
                                val result=resolver.resolve(ascii.replace('\'',glyph))
                                assertTrue(result is NameResolution.Exact)
                                assertTrue((result as NameResolution.Exact).candidates.any { it.name.cityId==id })
                            }
                            phase.put("apostrophe_city_id",id).put("apostrophe_display",display)
                                .put("stored_key",storedKey).put("working_key",name.normalizedKey)
                                .put("restored_alias_name_id","2000000051872")
                        }
                    }
                    // Adamstown (population 46) exercises overlapping capital/easy retention.
                    assertTrue(bundle.playerLookup.findExact("adamstown").any { it.name.cityId == "4030723" })
                    assertEquals(1, bundle.gameplayLookup.find("4030723")!!.difficulty)
                    // Alliance still exercises population admission independently of the feature filter.
                    assertNull(bundle.playerLookup.findName("5693164", "Alliance"))
                    assertTrue(bundle.playerLookup.findExact("alliance").none { it.name.cityId == "5693164" })
                    assertNull(bundle.gameplayLookup.find("5693164"))
                    // Puxi is PPLX: its EN view is excluded, while RU must retain the shared city.
                    assertNull(bundle.playerLookup.findName("11072148", "Puxi"))
                    assertTrue(bundle.playerLookup.findExact("puxi").none { it.name.cityId == "11072148" })
                    assertNull(bundle.gameplayLookup.find("11072148"))
                } else {
                    assertTrue(bundle.playerLookup.findExact("пуси").any { it.name.cityId == "11072148" })
                    assertNotNull(bundle.gameplayLookup.find("11072148"))
                }
                var candidates = 0; var capitals = 0; var easy = 0
                bundle.aiStore.visitCandidates(AICandidateQuery(null, 4)) { candidate ->
                    candidates++
                    if (candidate.data.difficulty == 1) easy++
                    if (language == GameLanguage.English) {
                        assertNotEquals("5693164", candidate.cityId)
                        assertNotEquals("11072148", candidate.cityId)
                    }
                }
                assertEquals(if (language == GameLanguage.English) 31717 else 33401, candidates)
                phase.put("names",bundle.snapshot.metadata.getValue("language.${language.code}.count.names").toInt())
                assertEquals(if (language == GameLanguage.English) "97831" else "34428",
                    bundle.snapshot.metadata.getValue("language.${language.code}.count.names"))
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
