package com.cosmicpickle.citychain.data.catalog

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.domain.language.NameNormalizationResult
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.domain.search.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.ceil

/** Bounded resolver benchmark; no UI matrix or large Stage7 AI benchmark. */
class OnDemandCatalogPerformanceTest {
    private data class Input(val display: String, val key: String, val first: Char)
    @Test fun boundedThreeLanguageSearchLatencyAndParity() {
        val provider = AndroidCatalogProvider(InstrumentationRegistry.getInstrumentation().targetContext)
        for ((language, firstName) in listOf(GameLanguage.Russian to "Москва", GameLanguage.English to "London", GameLanguage.Ukrainian to "Київ")) {
            provider.getOrOpen(language).use { owner ->
                val resolver = CityNameResolver(owner.playerLookup, owner.profile)
                val firstStart = System.nanoTime()
                val first = resolver.resolve(firstName)
                val firstNs = System.nanoTime() - firstStart
                assertTrue(first is NameResolution.Exact)
                val exact = owner.read {
                    val result = ArrayList<Input>()
                    for (level in 1..3) owner.query("SELECT displayName,normalizedKey,firstLetter FROM city_names WHERE language=? AND isCanonical=1 AND difficulty=? ORDER BY familiarityRank DESC,cityId LIMIT 3",
                        arrayOf(language.code, level.toString())).use { rows ->
                        while (rows.moveToNext()) result.add(Input(rows.getString(0), rows.getString(1), rows.getString(2).single()))
                    }
                    owner.query("SELECT displayName,normalizedKey,firstLetter FROM city_names WHERE language=? AND isCanonical=0 LIMIT 1", arrayOf(language.code)).use { rows ->
                        if (rows.moveToFirst()) result[10] = Input(rows.getString(0), rows.getString(1), rows.getString(2).single())
                    }
                    owner.query("SELECT min(displayName),normalizedKey,min(firstLetter) FROM city_names WHERE language=? GROUP BY normalizedKey HAVING count(DISTINCT cityId)>1 LIMIT 1",
                        arrayOf(language.code)).use { rows -> if (rows.moveToFirst()) result[8] = Input(rows.getString(0), rows.getString(1), rows.getString(2).single()) }
                    owner.query("SELECT displayName,normalizedKey,firstLetter FROM city_names WHERE language=? AND (instr(displayName,?)>0 OR instr(displayName,?)>0 OR instr(displayName,?)>0) LIMIT 1",
                        arrayOf(language.code, "'", "’", "ʼ")).use { rows -> if (rows.moveToFirst()) result[9] = Input(rows.getString(0), rows.getString(1), rows.getString(2).single()) }
                    // Exercise a dense letter bucket without changing the catalog.
                    val dense = if (language == GameLanguage.English) "s" else "с"
                    owner.query("SELECT displayName,normalizedKey,firstLetter FROM city_names WHERE language=? AND firstLetter=? AND length(normalizedKey) BETWEEN 7 AND 10 LIMIT 1",
                        arrayOf(language.code, dense)).use { rows ->
                        if (rows.moveToFirst()) result[11] = Input(rows.getString(0), rows.getString(1), rows.getString(2).single())
                    }
                    result
                }
                assertEquals(12, exact.size)
                val fuzzy = exact.map { input ->
                    val replacement = if (language == GameLanguage.English) 'z' else 'я'
                    var text = if (input.key.length > 4) input.key.removeRange(1, 2) else input.key + replacement
                    var attempts = 0
                    while (owner.read { owner.query("SELECT 1 FROM city_names WHERE language=? AND normalizedKey=? LIMIT 1", arrayOf(language.code, text)).use { it.moveToFirst() } } && attempts++ < 4)
                        text = input.key.take(1) + replacement.toString().repeat(5 + attempts)
                    Input(text, text, input.first)
                }.toMutableList()
                val uncommon = if (language == GameLanguage.English) 'z' else 'я'
                for ((index, length) in listOf(6 to 4, 7 to 7, 8 to 8)) {
                    val text = exact[index].first.toString() + uncommon.toString().repeat(length-1)
                    fuzzy[index] = Input(text, text, exact[index].first)
                }
                fuzzy[9] = Input(uncommon.toString().repeat(9), uncommon.toString().repeat(9), uncommon)
                fuzzy[10] = Input("abc".takeIf { language == GameLanguage.English } ?: "аба", "", if (language == GameLanguage.English) 'a' else 'а')
                val outputs = linkedMapOf<Pair<String, Char?>, String>()
                val raw = JSONArray()
                val groups = linkedMapOf<String, MutableList<Long>>()
                for ((mode, inputs) in listOf("exact" to exact, "fuzzy" to fuzzy)) {
                    val values = ArrayList<Long>(); groups[mode] = values
                    for (input in inputs) {
                        resolver.resolve(input.display, input.first) // one warm-up per case
                        repeat(5) { pass ->
                            val begin = System.nanoTime()
                            val result = resolver.resolve(input.display, input.first)
                            val ns = System.nanoTime() - begin
                            values.add(ns)
                            val output = resolutionKey(result)
                            outputs[input.display to input.first] = output
                            raw.put(JSONObject().put("mode", mode).put("input", input.display).put("letter", input.first.toString())
                                .put("pass", pass).put("ns", ns).put("result", output))
                        }
                    }
                }
                val unrestrictedBegin = System.nanoTime()
                val unrestricted = resolver.resolve(fuzzy.first().display)
                val unrestrictedNs = System.nanoTime() - unrestrictedBegin
                // Reference is intentionally constructed AFTER all measurements, never during startup/memory profiling.
                val reference = CityNameResolver(owner.reference().lookup, owner.profile)
                for ((input, value) in outputs) assertEquals(value, resolutionKey(reference.resolve(input.first, input.second)))
                assertEquals(resolutionKey(reference.resolve(fuzzy.first().display)), resolutionKey(unrestricted))
                val report = JSONObject().put("language", language.code).put("first_resolver_ns", firstNs)
                    .put("first_query_note", "first resolver after open; no forced disk-cache reset")
                    .put("null_letter_ns", unrestrictedNs).put("samples", raw)
                fun percentile(values: List<Long>, p: Double) = values.sorted()[(ceil(values.size*p).toInt()-1).coerceAtLeast(0)]
                val aggregates = JSONObject()
                for ((mode, values) in groups) aggregates.put(mode, JSONObject().put("count", values.size)
                    .put("p50_ns", percentile(values,.5)).put("p95_ns",percentile(values,.95)).put("max_ns",values.max()))
                report.put("aggregate", aggregates)
                // Individual log lines avoid logcat truncation of the 120-sample report.
                val file = java.io.File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "on-demand-${language.code}.json")
                file.writeText(report.toString(2))
                Log.i("OnDemandLatency", JSONObject().put("language",language.code).put("file",file.path)
                    .put("first_resolver_ns",firstNs).put("null_letter_ns",unrestrictedNs).put("aggregate",aggregates).toString())
                assertTrue("${language.code} exact budget", percentile(groups.getValue("exact"),.95) <= 50_000_000)
                assertTrue("${language.code} fuzzy budget", percentile(groups.getValue("fuzzy"),.95) <= 200_000_000)
            }
        }
    }
}
