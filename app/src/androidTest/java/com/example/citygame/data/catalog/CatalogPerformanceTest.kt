package com.example.citygame.data.catalog

import android.content.pm.ApplicationInfo
import android.database.sqlite.SQLiteDatabase
import android.os.Build
import android.os.Debug
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.example.citygame.domain.ai.*
import com.example.citygame.domain.catalog.*
import com.example.citygame.domain.model.*
import com.example.citygame.domain.search.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.ceil
import kotlin.random.Random

internal fun percentile(values: List<Long>, fraction: Double): Long {
    require(values.isNotEmpty() && fraction > 0.0 && fraction <= 1.0)
    return values.sorted()[ceil(fraction * values.size).toInt() - 1]
}

class CatalogPerformanceTest {
    @Test fun percentileGoldens() {
        assertEquals(50L, percentile((1L..100L).toList(), 0.50))
        assertEquals(95L, percentile((1L..100L).toList().reversed(), 0.95))
        assertEquals(9L, percentile(listOf(9L), 0.95))
        assertEquals(2L, percentile(listOf(1L, 2L, 3L), 0.50))
    }

    @Test fun measurePreparedCatalog() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue("Use -Pstage7Benchmark=true; debug runs are not measurements",
            context.packageName.endsWith(".benchmark") && context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0)
        val emulator = Build.FINGERPRINT.startsWith("generic") || Build.MODEL.contains("Emulator") || Build.HARDWARE in listOf("goldfish", "ranchu")
        assumeTrue("Acceptance measurements require physical hardware", !emulator)
        val runId = InstrumentationRegistry.getArguments().getString("stage7Run") ?: System.currentTimeMillis().toString()
        require(runId.matches(Regex("[A-Za-z0-9_-]+")))
        val output = File(context.getExternalFilesDir("stage7-benchmarks"), runId)
        check(output.mkdirs() || output.isDirectory)
        val memory = JSONArray()
        val peakHeap = AtomicLong()
        val peakPss = AtomicLong()
        fun sampleMemory(): Pair<Long, Long> {
            val runtime = Runtime.getRuntime()
            val heap = runtime.totalMemory() - runtime.freeMemory()
            val pss = Debug.getPss().toLong() * 1024
            peakHeap.updateAndGet { maxOf(it, heap) }; peakPss.updateAndGet { maxOf(it, pss) }
            return heap to pss
        }
        fun memoryPoint(phase: String) {
            val (heap, pss) = sampleMemory()
            memory.put(JSONObject().put("phase", phase).put("java_heap_bytes", heap).put("pss_bytes", pss))
        }
        val sampler = Executors.newSingleThreadScheduledExecutor()
        memoryPoint("before_prepare")
        sampler.scheduleWithFixedDelay({ sampleMemory() }, 0, 50, TimeUnit.MILLISECONDS)
        // This test owns a unique install directory; no user catalog is deleted to simulate first install.
        val installDir = File(context.noBackupFilesDir, "stage7-benchmark-$runId")
        require(!installDir.exists()) { "Use a fresh runId for a first-install measurement" }
        val provider = AndroidCatalogProvider(CatalogInstaller(installDir, BundledCatalogSource(context)))
        var owner: AndroidCatalogBundle? = null
        val raw = StringBuilder("operation,case_id,pass,nanos,status,count\n")
        val groups = linkedMapOf<String, MutableList<Long>>()
        val corpusJson = JSONArray()
        val plans = JSONArray()
        val setup = JSONObject()
        fun record(operation: String, caseId: String, pass: Int, nanos: Long, status: String, count: Int) {
            raw.append("$operation,$caseId,$pass,$nanos,$status,$count\n")
            groups.getOrPut(operation) { ArrayList() }.add(nanos)
            groups.getOrPut("$operation/$caseId") { ArrayList() }.add(nanos)
        }
        fun <T> timed(action: () -> T): Pair<T, Long> {
            val start = SystemClock.elapsedRealtimeNanos()
            val result = action()
            return result to (SystemClock.elapsedRealtimeNanos() - start)
        }
        try {
            val (installed, firstNanos) = timed { provider.getOrOpen() }
            owner = installed
            setup.put("first_install_total_ns", firstNanos).put("first_install_phases_ns", JSONObject(installed.preparationTimingsNanos))
            memoryPoint("prepared_first_install")
            val expected = InMemoryPlayerCitiesLookup(installed.snapshot.cities.values.toList(), installed.catalogVersion)
            val resolver = CityNameResolver(installed.playerLookup)
            val reference = CityNameResolver(expected)
            data class Input(val id: String, val level: Int, val exact: String, val fuzzy: String)
            val rng = Random(7007)
            fun mutated(name: String): String {
                val letters = name.indices.filter { name[it] in 'а'..'я' || name[it] in 'А'..'Я' || name[it] == 'ё' || name[it] == 'Ё' }
                val positions = letters.drop(1).ifEmpty { letters }
                val position = positions[rng.nextInt(positions.size)]
                val replacement = if (name[position].lowercaseChar() == 'а') 'о' else 'а'
                return name.replaceRange(position, position + 1, replacement.toString())
            }
            val corpus = (1..4).flatMap { level ->
                installed.snapshot.cities.values.filter { installed.snapshot.gameplay.getValue(it.id).difficulty == level }
                    .sortedBy { it.id.toLong() }.shuffled(rng).take(20).map { city ->
                        val exact = city.names.getValue(GameLanguage.Russian).canonicalName
                        Input(city.id, level, exact, mutated(exact))
                    }
            }
            assertEquals(80, corpus.size)
            var intendedFuzzyFound = 0
            for (input in corpus) {
                for (name in listOf(input.exact, input.fuzzy)) assertEquals(resolutionKey(reference.resolve(name)), resolutionKey(resolver.resolve(name)))
                val fuzzy = resolver.resolve(input.fuzzy)
                val candidates = when (fuzzy) { is NameResolution.Exact -> fuzzy.candidates; is NameResolution.Fuzzy -> fuzzy.candidates; else -> emptyList() }
                if (candidates.any { it.name.cityId == input.id }) intendedFuzzyFound++
                corpusJson.put(JSONObject().put("id", input.id).put("difficulty", input.level).put("exact", input.exact).put("fuzzy", input.fuzzy)
                    .put("fuzzy_result", resolutionKey(fuzzy)).put("intended_found", candidates.any { it.name.cityId == input.id }))
            }
            memoryPoint("prepared_with_reference_and_corpus")
            // Search timers contain only the existing resolver call; status formatting is outside.
            for (pass in -5 until 30) for (mode in listOf("exact", "fuzzy")) for (input in corpus) {
                val text = if (mode == "exact") input.exact else input.fuzzy
                val (result, nanos) = timed { resolver.resolve(text) }
                if (pass >= 0) {
                    val count = when (result) { is NameResolution.Exact -> result.candidates.size; is NameResolution.Fuzzy -> result.candidates.size; else -> 0 }
                    record(mode, "d${input.level}_${input.id}", pass, nanos, result.javaClass.simpleName, count)
                }
            }
            val candidates = installed.snapshot.cities.values.map { AICandidate(it, installed.snapshot.gameplay.getValue(it.id)) }
            val referenceAi = InMemoryAICitiesStore(candidates, installed.catalogVersion)
            for (level in 1..4) for (letter in listOf<Char?>(null, 'к', 'щ', 'ъ')) {
                val query = AICandidateQuery(letter, level)
                val expectedSet = linkedMapOf<String, CityGameplayData>()
                val actualSet = linkedMapOf<String, CityGameplayData>()
                referenceAi.visitCandidates(query) { expectedSet[it.cityId] = it.data }
                installed.aiStore.visitCandidates(query) { actualSet[it.cityId] = it.data }
                assertEquals(expectedSet, actualSet)
                val ids = expectedSet.keys.sortedBy { it.toLong() }
                val label = "d${level}_${letter ?: "initial"}"
                val (sql, args) = SQLiteAICitiesStore.statement(query)
                installed.read {
                    installed.query("EXPLAIN QUERY PLAN $sql", args).use { rows ->
                        val details = JSONArray()
                        while (rows.moveToNext()) details.put(rows.getString(3))
                        plans.put(JSONObject().put("case", label).put("sql", sql).put("args", JSONArray(args.toList())).put("details", details))
                    }
                }
                for (pass in -5 until 30) {
                    var count = 0
                    val (_, nanos) = timed { installed.aiStore.visitCandidates(query) { count++ } }
                    assertEquals(ids.size, count)
                    if (pass >= 0) record("sql_candidates", label, pass, nanos, "ok", count)
                }
                for (occupancy in listOf(0, 50, 95, 100)) {
                    val used = HashSet(ids.take(ids.size * occupancy / 100))
                    val planner = AIMovePlanner(installed.aiStore, KotlinRandomSource(Random(7007)))
                    val difficulty = Difficulty.entries.first { DifficultyProfile.forDifficulty(it).maxCityDifficulty == level }
                    for (pass in -5 until 30) {
                        val (unused, containsNanos) = timed { var remaining = 0; for (id in ids) if (id !in used) remaining++; remaining }
                        val (selected, aiNanos) = timed { planner.chooseMove(difficulty, letter, used) }
                        assertEquals(unused == 0, selected == null)
                        if (selected != null) assertTrue(selected.cityId in expectedSet && selected.cityId !in used)
                        if (pass >= 0) {
                            record("hashset_contains", "${label}_used$occupancy", pass, containsNanos, "ok", unused)
                            record("ai_choice", "${label}_used$occupancy", pass, aiNanos, if (selected == null) "exhausted" else "selected", unused)
                        }
                    }
                }
            }
            installed.read {
                val sql = "SELECT cityId FROM city_names WHERE language=? AND normalizedKey=?"
                installed.query("EXPLAIN QUERY PLAN $sql", arrayOf("ru", "москва")).use { rows ->
                    val details = JSONArray(); while (rows.moveToNext()) details.put(rows.getString(3))
                    plans.put(JSONObject().put("case", "diagnostic_sql_exact_not_resolve").put("sql", sql).put("details", details))
                }
            }
            memoryPoint("after_ai_with_reference_and_corpus")
            val sha = installed.catalogSha256
            val version = installed.catalogVersion
            val rules = installed.rulesVersion
            val size = installed.databaseFile.length()
            val cachedNanos = (0 until 30).map { timed { assertSame(installed, provider.getOrOpen()) }.second }
            installed.close()
            val (reopened, reopenNanos) = timed { provider.getOrOpen() }
            owner = reopened
            setup.put("reopen_same_process_total_ns", reopenNanos).put("reopen_phases_ns", JSONObject(reopened.preparationTimingsNanos))
                .put("cached_get_or_open_raw_ns", JSONArray(cachedNanos))
            val summary = JSONObject()
            groups.forEach { (name, values) -> summary.put(name, JSONObject().put("samples", values.size)
                .put("p50_ns", percentile(values, 0.5)).put("p95_ns", percentile(values, 0.95))) }
            val budgetsPassed = percentile(groups.getValue("exact"), 0.95) <= 50_000_000L && percentile(groups.getValue("fuzzy"), 0.95) <= 200_000_000L
            val sqlite = SQLiteDatabase.create(null).use { db -> db.rawQuery("SELECT sqlite_version()", null).use { it.moveToFirst(); it.getString(0) } }
            val report = JSONObject().put("run_id", runId).put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
                .put("fingerprint", Build.FINGERPRINT).put("api", Build.VERSION.SDK_INT).put("abi", JSONArray(Build.SUPPORTED_ABIS.toList()))
                .put("sqlite_version", sqlite).put("physical", true).put("debuggable", false).put("application_id", context.packageName)
                .put("catalog_sha256", sha).put("catalog_version", version).put("rules_version", rules).put("seed", 7007)
                .put("warmup_passes", 5).put("measured_passes", 30).put("percentile_method", "nearest-rank; ceil(p*n), 1-based")
                .put("asset_and_installed_bytes", size).put("setup", setup).put("summary", summary).put("plans", plans)
                .put("memory", memory).put("sampled_peak_java_heap_bytes", peakHeap.get()).put("sampled_peak_pss_bytes", peakPss.get())
                .put("memory_method", "50ms scheduled samples, Java used heap + Debug.getPss; whole test incl reference/corpus/report buffers; sampled, not absolute peak")
                .put("cold_definition", "fresh instrumentation process; new private install path; OS page cache not controlled; reopen is same process")
                .put("intended_fuzzy_found", intendedFuzzyFound).put("search_budgets_passed", budgetsPassed)
            File(output, "raw.csv").writeText(raw.toString(), Charsets.UTF_8)
            File(output, "corpus.json").writeText(corpusJson.toString(2), Charsets.UTF_8)
            File(output, "report.json").writeText(report.toString(2), Charsets.UTF_8)
            println("Stage7 $runId: ${output.path}; exact p95=${percentile(groups.getValue("exact"), .95) / 1e6} ms; fuzzy p95=${percentile(groups.getValue("fuzzy"), .95) / 1e6} ms; intended=$intendedFuzzyFound/80; budgets=$budgetsPassed")
            assertTrue("Search budgets exceeded; retain raw report and review separately", budgetsPassed)
        } finally {
            sampler.shutdownNow(); sampler.awaitTermination(5, TimeUnit.SECONDS)
            owner?.close()
            installDir.listFiles()?.forEach { it.delete() }; installDir.delete()
        }
    }
}
