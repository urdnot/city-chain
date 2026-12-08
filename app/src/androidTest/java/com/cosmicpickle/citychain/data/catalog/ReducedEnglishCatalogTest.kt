package com.cosmicpickle.citychain.data.catalog

import com.cosmicpickle.citychain.domain.ai.testScoreTargets
import android.os.Build
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.data.settings.LastGameSettings
import com.cosmicpickle.citychain.domain.ai.RandomSource
import com.cosmicpickle.citychain.domain.catalog.AICandidateQuery
import com.cosmicpickle.citychain.domain.engine.*
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.language.*
import com.cosmicpickle.citychain.domain.search.CityNameResolver
import com.cosmicpickle.citychain.domain.search.NameResolution
import com.cosmicpickle.citychain.session.*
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
        val reportFile = File(context.getExternalFilesDir(null), "update-import-rules-for-ru-catalog/smoke.json").apply { parentFile!!.mkdirs() }
        fun save() = reportFile.writeText(report.toString(2))
        fun used() = heap.totalMemory() - heap.freeMemory()
        val provider = AndroidCatalogProvider(context)
        val factory = AndroidGameRuntimeFactory(provider, testScoreTargets) { RandomSource { .999999 } }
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
                val profile = bundle.profile
                assertEquals(GameLanguageProfiles.production.require(language).rulesVersion, profile.rulesVersion)
                phase.put("working_rules_version",profile.rulesVersion)
                    .put("storage_rules_version",bundle.metadata.getValue("language.${language.code}.letter_rules_version"))
                assertEquals(if (language == GameLanguage.English) GameLanguageProfiles.ENGLISH_VERSION else GameLanguageProfiles.RUSSIAN_VERSION,
                    bundle.metadata.getValue("language.${language.code}.normalization_version"))
                assertEquals("ru-en-uk-no-districts-v1", bundle.catalogVersion)
                val key = if (language == GameLanguage.English) "london" else "москва"
                assertTrue(bundle.playerLookup.findExact(key).isNotEmpty())
                if (language == GameLanguage.English) {
                    bundle.read {
                        // Source main name keeps its apostrophe in display, but not at the key boundary.
                        bundle.query("SELECT cityId,displayName,normalizedKey FROM city_names WHERE language='en' AND nameId=1000000281165",emptyArray()).use { rows ->
                            assertTrue(rows.moveToFirst())
                            val id=rows.getString(0); val display=rows.getString(1); val storedKey=rows.getString(2)
                            val name=bundle.playerLookup.findName(id,display)!!
                            assertEquals("281165",id)
                            assertEquals("'Abasan al Kabirah",display)
                            assertEquals(storedKey,name.normalizedKey)
                            assertEquals("abasan al kabirah",storedKey)
                            assertEquals(LetterRange(1,2),name.firstSymbol.range)
                            assertEquals(LetterRange(17,18),name.lastSymbol.range)
                            val storage=GameLanguageProfiles.production.require(language,
                                bundle.metadata.getValue("language.en.letter_rules_version"),
                                bundle.metadata.getValue("language.en.normalization_version"))
                            assertEquals(storedKey,(storage.normalizer.normalize(display) as NameNormalizationResult.Success).key)
                            val resolver=CityNameResolver(bundle.playerLookup,profile)
                            val ascii=display.replace('’','\'').replace('ʼ','\'')
                            for(glyph in listOf('\'','’','ʼ')) {
                                val result=resolver.resolve("--"+ascii.replace('\'',glyph)+"’’--")
                                assertTrue(result is NameResolution.Exact)
                                assertTrue((result as NameResolution.Exact).candidates.any { it.name.cityId==id })
                            }
                            assertTrue(resolver.resolve(storedKey) is NameResolution.Exact)
                            phase.put("apostrophe_city_id",id).put("apostrophe_display",display)
                                .put("stored_key",storedKey).put("working_key",name.normalizedKey)
                                .put("separator_name_id","1000000281165")
                        }
                    }
                    // Adamstown (population 46) exercises overlapping capital/easy retention.
                    assertTrue(bundle.playerLookup.findExact("adamstown").any { it.name.cityId == "4030723" })
                    assertEquals(1, bundle.gameplayLookup.find("4030723")!!.difficulty)
                    // Alliance still exercises population admission independently of the feature filter.
                    assertNull(bundle.playerLookup.findName("5693164", "Alliance"))
                    assertTrue(bundle.playerLookup.findExact("alliance").none { it.name.cityId == "5693164" })
                    assertNull(bundle.gameplayLookup.find("5693164"))
                    // Puxi is PPLX: neither the EN nor the new RU view admits it.
                    assertNull(bundle.playerLookup.findName("11072148", "Puxi"))
                    assertTrue(bundle.playerLookup.findExact("puxi").none { it.name.cityId == "11072148" })
                    assertNull(bundle.gameplayLookup.find("11072148"))
                } else {
                    assertTrue(bundle.playerLookup.findExact("пуси").none { it.name.cityId == "11072148" })
                    assertNull(bundle.gameplayLookup.find("11072148"))
                    assertTrue(bundle.playerLookup.findExact("тольятти").any { it.name.cityId=="482283" })
                    val manual=bundle.playerLookup.findName("10276592","Огбия")!!
                    assertEquals("огбия",manual.normalizedKey)
                    assertEquals(LetterRange(4,5),manual.lastSymbol.range)
                    assertTrue(CityNameResolver(bundle.playerLookup,profile).resolve("Огбия") is NameResolution.Exact)
                    assertNull(bundle.playerLookup.findName("601417","Олтинко`л"))
                    bundle.read { bundle.query("SELECT COUNT(*) FROM city_names WHERE language='ru' AND displayName=?",arrayOf("Олтинко`л")).use {
                        assertTrue(it.moveToFirst());assertEquals(0,it.getInt(0))
                    } }
                    phase.put("manual_city_id","10276592").put("manual_display",manual.playedName)
                        .put("manual_key",manual.normalizedKey).put("backtick_variant_absent",true)
                }
                var candidates = 0; var capitals = 0; var easy = 0
                bundle.aiStore.visitCandidates(AICandidateQuery(null, 3)) { candidate ->
                    candidates++
                    if (candidate.data.difficulty == 1) easy++
                    if (language == GameLanguage.English) {
                        assertNotEquals("5693164", candidate.cityId)
                        assertNotEquals("11072148", candidate.cityId)
                    }
                }
                assertEquals(if (language == GameLanguage.English) 31503 else 34609, candidates)
                phase.put("names",bundle.metadata.getValue("language.${language.code}.count.names").toInt())
                assertEquals(if (language == GameLanguage.English) "97199" else "35611",
                    bundle.metadata.getValue("language.${language.code}.count.names"))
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
