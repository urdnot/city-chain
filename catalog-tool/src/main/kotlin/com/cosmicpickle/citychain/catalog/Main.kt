package com.cosmicpickle.citychain.catalog

import com.cosmicpickle.citychain.catalog.compat.OfflineLanguageProfiles
import com.cosmicpickle.citychain.catalog.compat.OfflineCatalogLanguages

import java.io.PrintStream
import java.nio.file.Path
import java.time.LocalDate
import com.cosmicpickle.citychain.domain.model.GameLanguage
import kotlin.system.exitProcess

private const val HELP = """catalog-tool (JVM, local GeoNames TSV)
add-ukrainian --input <baseline> --cities <tsv> --alternate-names <tsv> --country-info <tsv> --translations <tsv> --model <properties> --centers <tsv> [--name-overrides <tsv>] --catalog-version <id> --output-dir <new-dir>
build --cities <tsv> --alternate-names <tsv> --country-info <tsv> --country-names-as-of <YYYY-MM-DD> --centers <tsv> --model <properties> [--name-overrides <tsv>] --catalog-version <id> --output-dir <new-dir>
enrich-countries --input <sqlite> --country-info <tsv> --alternate-names <tsv> --country-names-as-of <YYYY-MM-DD> --catalog-version <id> --output-dir <new-dir>
recalculate --input <sqlite> --centers <tsv> --model <properties> --catalog-version <new-id> --output-dir <new-dir>
validate --input <sqlite>
repack --input <sqlite> --catalog-version <new-id> --output-dir <new-dir>
replace-russian --input <ru-en-baseline> --russian-input <ru-only-sqlite> --catalog-version <new-id> --output-dir <new-dir>
replace-english --input <ru-en-baseline> --english-input <en-only-sqlite> --catalog-version <new-id> --output-dir <new-dir>
For format2 build/recalculate add --languages ru,en (or a selected subset). --profile-config <UTF-8-properties> replaces model/centers/overrides/country-date options and requires --languages.
build, add-ukrainian and replace-* accept --city-exclusions <UTF-8 TSV> (default catalog-tool/city-exclusions.tsv).
Paths are explicit. Existing outputs are never overwritten. --help prints this text.
"""

fun runCli(args: Array<String>, out: PrintStream = System.out, err: PrintStream = System.err): Int {
    if (args.contentEquals(arrayOf("--help"))) { out.println(HELP); return 0 }
    return try {
        require(args.isNotEmpty()) { "Command required. Use --help" }
        val command = args[0]
        val required = when (command) {
            "add-ukrainian" -> setOf("input","cities","alternate-names","country-info","translations","model","centers","catalog-version","output-dir")
            "build" -> setOf("cities", "alternate-names", "centers", "model", "catalog-version", "output-dir", "country-info", "country-names-as-of")
            "enrich-countries" -> setOf("input","country-info","alternate-names","country-names-as-of","catalog-version","output-dir")
            "recalculate" -> setOf("input", "centers", "model", "catalog-version", "output-dir")
            "validate" -> setOf("input")
            "repack" -> setOf("input","catalog-version","output-dir")
            "replace-english" -> setOf("input","english-input","catalog-version","output-dir")
            "replace-russian" -> setOf("input","russian-input","catalog-version","output-dir")
            else -> error("Unknown command: $command. Use --help")
        }.toMutableSet()
        if ("--profile-config" in args && command in setOf("build","recalculate")) {
            required.removeAll(setOf("centers","model","country-names-as-of"))
            required.addAll(setOf("profile-config","languages"))
        }
        require((args.size - 1) % 2 == 0) { "Each option needs a value" }
        val options = linkedMapOf<String, String>()
        args.drop(1).chunked(2).forEach { pair ->
            require(pair[0].startsWith("--") && !pair[1].startsWith("--")) { "Invalid option/value" }
            val key = pair[0].removePrefix("--")
            require(key !in options && (key in required ||
                key == "city-exclusions" && command in setOf("build","add-ukrainian","replace-russian","replace-english") ||
                command in setOf("build","add-ukrainian") && key == "name-overrides" ||
                command in setOf("build","recalculate") && key in setOf("languages","profile-config"))) { "Unknown/duplicate option: $key" }
            options[key] = pair[1]
        }
        require(options.keys.containsAll(required)) { "Missing options: ${required - options.keys}" }
        fun path(key: String) = Path.of(options.getValue(key))
        val exclusionsPath = options["city-exclusions"]?.let(Path::of) ?: CityExclusions.defaultPath
        val tool = CatalogTool(exclusionsPath)
        val selectedProfiles = options["languages"]?.let { selected ->
            val codes = selected.split(',')
            require(codes.distinct().size == codes.size && codes.isNotEmpty())
            val config = options["profile-config"]?.let { file -> java.util.Properties().apply {
                java.nio.file.Files.newBufferedReader(Path.of(file),Charsets.UTF_8).use(::load)
            } }
            if (config != null) require(options.keys.none { it in setOf("model","centers","name-overrides","country-names-as-of") }) { "Do not mix legacy and profile configuration" }
            fun configured(code: String,key: String): String = requireNotNull(config?.getProperty("$code.$key")) { "Missing $code.$key" }
            codes.map { code ->
                val language = requireNotNull(GameLanguage.fromCode(code)) { "Unknown language: $code" }
                val profile = OfflineLanguageProfiles.registry.require(language)
                val modelPath = if (config != null) Path.of(configured(code,"model")) else path("model")
                val centersPath = if (config != null) Path.of(configured(code,"centers")) else path("centers")
                val overrides = if (config != null) config.getProperty("$code.overrides")?.let(Path::of) else options["name-overrides"]?.let(Path::of)
                val asOf = if (config != null) LocalDate.parse(configured(code,"countryNamesAsOf"))
                    else options["country-names-as-of"]?.let(LocalDate::parse) ?: CatalogDatabase.connect(path("input"),true).use { c ->
                        val metadata=CatalogDatabase.metadata(c)
                        val descriptor=OfflineCatalogLanguages.read(metadata).single { it.language == language }
                        LocalDate.parse(descriptor.metadata.getValue("country_names_as_of"))
                    }
                val algorithm = config?.getProperty("$code.algorithmVersion") ?: ALGORITHM_VERSION
                val minimum = config?.getProperty("$code.minPopulation")?.let(::parseMinPopulation) ?: 0L
                ImportLanguageProfile(profile,ModelSnapshot.load(modelPath,centersPath,algorithm),overrides,asOf, minPopulation = minimum,
                    supplementalNames = config?.getProperty("$code.supplementalNames")?.let(Path::of))
            }
        }
        val result = when (command) {
            "add-ukrainian" -> UkrainianCatalogTool(exclusionsPath).add(path("input"),path("cities"),path("alternate-names"),path("country-info"),path("translations"),
                ModelSnapshot.load(path("model"),path("centers")),options.getValue("catalog-version"),path("output-dir"),
                overrides=options["name-overrides"]?.let(Path::of)).toString()
            "replace-russian" -> MultilanguageCatalogTool(exclusionsPath = exclusionsPath).replaceRussian(path("input"),path("russian-input"),options.getValue("catalog-version"),path("output-dir")).toString()
            "replace-english" -> MultilanguageCatalogTool(exclusionsPath = exclusionsPath).replaceEnglish(path("input"),path("english-input"),options.getValue("catalog-version"),path("output-dir")).toString()
            "repack" -> MultilanguageCatalogTool().repack(path("input"),options.getValue("catalog-version"),path("output-dir")).toString()
            "build" -> if (selectedProfiles != null) MultilanguageCatalogTool(exclusionsPath = exclusionsPath).build(path("cities"),path("alternate-names"),path("country-info"),selectedProfiles,options.getValue("catalog-version"),path("output-dir")).toString()
                else tool.build(path("cities"), path("alternate-names"), path("centers"), path("model"), options["name-overrides"]?.let(Path::of), options.getValue("catalog-version"), path("output-dir"),path("country-info"),LocalDate.parse(options.getValue("country-names-as-of"))).toString()
            "enrich-countries" -> tool.enrichCountries(path("input"),path("country-info"),path("alternate-names"),LocalDate.parse(options.getValue("country-names-as-of")),options.getValue("catalog-version"),path("output-dir")).toString()
            "recalculate" -> if (selectedProfiles != null) MultilanguageCatalogTool().recalculate(path("input"),selectedProfiles,options.getValue("catalog-version"),path("output-dir")).toString()
                else tool.recalculate(path("input"), path("centers"), path("model"), options.getValue("catalog-version"), path("output-dir")).toString()
            else -> "VALID: " + tool.validate(path("input")).getValue("catalog_version")
        }
        if (command == "build") {
            out.println("Каталог для проверки: ${options.getValue("catalog-version")}")
            // Read the adjacent completed coverage report; never infer source coverage from SQLite alone.
            val coverageDirectory = if (selectedProfiles != null) Path.of(result).parent.resolve(selectedProfiles.first().game.language.code) else Path.of(result).parent
            val coverage = java.nio.file.Files.readAllLines(coverageDirectory.resolve(PriorityAudit.COVERAGE))
                .drop(1).map { it.split('\t') }
            out.println(listOf("PPLC", "PPLA").joinToString("; ") { code ->
                val rows = coverage.filter { it[3] == code }
                "$code: ${rows.count { it[5] == "true" }}/${rows.size}, missing=${rows.count { it[5] != "true" }}"
            } + "; coverage_complete=${coverage.all { it[5] == "true" }}")
        }
        out.println(result)
        0
    } catch (e: Exception) {
        err.println("ERROR (${e.javaClass.simpleName}): ${e.message ?: "No details"}")
        1
    }
}

fun main(args: Array<String>) {
    exitProcess(runCli(args, PrintStream(System.out, true, Charsets.UTF_8), PrintStream(System.err, true, Charsets.UTF_8)))
}

internal fun parseMinPopulation(value: String): Long = requireNotNull(value.toLongOrNull()?.takeIf { it >= 0 }) {
    "minPopulation must be a nonnegative Long"
}
