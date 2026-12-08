package com.cosmicpickle.citychain.benchmark

import com.cosmicpickle.citychain.domain.search.*
import java.io.PrintStream
import java.nio.file.Path
import java.util.Locale
import com.cosmicpickle.citychain.domain.model.GameLanguage
import kotlin.system.exitProcess

data class Options(val db: Path, val seed: Long = 42, val warmup: Int = 5, val iterations: Int = 20, val language: GameLanguage = GameLanguage.Russian) {
    init { require(warmup >= 0 && iterations >= 1) { "warmup must be >=0; iterations must be >=1" } }
    companion object {
        fun parse(args: Array<String>, root: Path): Options {
            require(args.size % 2 == 0) { "Options require values; use --help" }
            val options = mutableMapOf<String,String>()
            args.toList().chunked(2).forEach { (key,value) ->
                require(key in setOf("--db","--seed","--warmup","--iterations","--language") && key !in options) { "Unknown/duplicate option: $key" }
                options[key] = value
            }
            return Options(root.resolve(options["--db"] ?: "app/src/main/assets/catalog/cities-ru.sqlite").normalize(),
                options["--seed"]?.toLong() ?: 42, options["--warmup"]?.toInt() ?: 5, options["--iterations"]?.toInt() ?: 20,
                options["--language"]?.let { requireNotNull(GameLanguage.fromCode(it)) { "Unknown language: $it" } } ?: GameLanguage.Russian)
        }
    }
}

fun micros(ns: Number): String = String.format(Locale.ROOT,"%.3f",ns.toDouble()/1000)
private fun escaped(value: String) = value.replace("\t","\\t").replace("\n","\\n").replace("\r","\\r")

fun printMeasurements(result: RunResult, out: PrintStream) {
    Phase.entries.forEach { phase ->
        out.println("\n=== $phase ===")
        (1..3).forEach { difficulty ->
            out.println("\nСложность $difficulty")
            out.println("№\tdifficulty\tcityId\tcanonicalName\tinput\tedits\tmedian_us\tp95_us\tmin_us\tmax_us\tn\tstatus\tfuzzyExecuted\ttargetFound\ttargetRank")
            val group = result.measurements.filter { it.query.phase==phase && it.query.target.difficulty==difficulty }
            group.forEachIndexed { index,m ->
                val s = m.statistics; val o = m.outcome; val q = m.query
                out.println(listOf(index+1,q.target.difficulty,q.cityId,escaped(q.canonicalName),escaped(q.input),q.edits,micros(s.medianNs),micros(s.p95Ns),micros(s.minNs),micros(s.maxNs),s.count,o.status,o.fuzzyExecuted,o.targetFound,o.targetRank ?: "-").joinToString("\t"))
                out.println("  note=${o.note}; candidates="+o.candidates.joinToString(" | ") { "${it.name.cityId}:${escaped(it.name.playedName)}(d=${it.distance})" }.ifEmpty { "-" })
            }
            out.println("Итог $phase difficulty=$difficulty: targets=${group.count { it.outcome.targetFound }}/${group.size}; statuses=${group.groupingBy { it.outcome.status }.eachCount().toSortedMap()}")
            group.groupBy { it.outcome.fuzzyExecuted }.toSortedMap().forEach { (executed,values) ->
                val stats = Statistics.of(values.flatMap { it.samples })
                out.println("  fuzzyExecuted=$executed; queries=${values.size}; calls=${stats.count}; median_us=${micros(stats.medianNs)}; p95_us=${micros(stats.p95Ns)}")
            }
        }
        val all = result.measurements.filter { it.query.phase==phase }
        out.println("ИТОГО $phase: queries=${all.size}; targets=${all.count { it.outcome.targetFound }}/${all.size}")
        all.groupBy { it.outcome.fuzzyExecuted }.toSortedMap().forEach { (executed,values) ->
            val stats = Statistics.of(values.flatMap { it.samples })
            out.println("  ALL $phase fuzzyExecuted=$executed; queries=${values.size}; calls=${stats.count}; median_us=${micros(stats.medianNs)}; p95_us=${micros(stats.p95Ns)}")
        }
    }
    out.println("checksum=${result.checksum}")
    out.println("JVM-измерение на этой машине; это не время SQL lookup каждого запроса и не benchmark Android.")
}

fun runCli(args: Array<String>, root: Path, out: PrintStream = System.out, err: PrintStream = System.err): Int {
    if (args.contentEquals(arrayOf("--help"))) {
        out.println("City search benchmark: --db <sqlite> --seed <Long> --warmup <Int> --iterations <Int> --language <ru>")
        out.println("Defaults: app/src/main/assets/catalog/cities-ru.sqlite; seed=42; warmup=5; iterations=20. 20 cities per difficulty (1..3).")
        return 0
    }
    return try {
        val options = Options.parse(args,root.toAbsolutePath())
        val startDb = System.nanoTime()
        val catalog = loadCatalog(options.db,options.language)
        val dbNs = System.nanoTime()-startDb
        val startLookup = System.nanoTime()
        val lookup = InMemoryPlayerCitiesLookup(catalog.cities.map { it.city },catalog.version,options.language,catalog.profile)
        val resolver = CityNameResolver(lookup)
        val lookupNs = System.nanoTime()-startLookup
        val initialHash = fileHash(options.db)
        val selected = selectCities(catalog.cities,options.seed)
        val queries = QueryPreparer(lookup,options.seed).prepare(selected)
        val results = MeasurementRunner(resolver::resolve).run(queries,options.seed,options.warmup,options.iterations)
        out.println("City search benchmark: существующий CityNameResolver.resolve; полный каталог в памяти")
        out.println("db=${options.db}; version=${catalog.version}; sha256=$initialHash")
        out.println("cities=${catalog.cities.size}; names=${catalog.nameCount}; levels=${catalog.cities.groupingBy { it.difficulty }.eachCount().toSortedMap()}")
        out.println("seed=${options.seed}; warmup=${options.warmup}; iterations=${options.iterations}; samplesPerDifficulty=20")
        out.println("java=${System.getProperty("java.version")}; vm=${System.getProperty("java.vm.name")}; os=${System.getProperty("os.name")}; arch=${System.getProperty("os.arch")}; cpus=${Runtime.getRuntime().availableProcessors()}; maxHeap=${Runtime.getRuntime().maxMemory()}")
        out.printf(Locale.ROOT,"dbLoadMs=%.3f; lookupBuildMs=%.3f; preparationTotalMs=%.3f (excluded from queries)%n",dbNs/1e6,lookupNs/1e6,(dbNs+lookupNs)/1e6)
        printMeasurements(results,out)
        check(fileHash(options.db)==initialHash) { "Database changed during benchmark" }
        if (results.measurements.any { it.query.phase==Phase.Exact && (it.outcome.status!="Exact" || !it.outcome.targetFound) }) {
            err.println("ERROR: exact phase did not find every selected city; see individual results")
            1
        } else 0
    } catch(e: Exception) {
        err.println("ERROR (${e.javaClass.simpleName}): ${e.message}")
        1
    }
}

fun main(args: Array<String>) {
    val out = PrintStream(System.out,true,Charsets.UTF_8)
    val err = PrintStream(System.err,true,Charsets.UTF_8)
    exitProcess(runCli(args,Path.of(System.getProperty("cityGameRoot", ".")),out,err))
}
