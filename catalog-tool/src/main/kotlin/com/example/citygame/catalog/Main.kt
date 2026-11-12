package com.example.citygame.catalog

import java.io.PrintStream
import java.nio.file.Path
import java.time.LocalDate
import kotlin.system.exitProcess

private const val HELP = """catalog-tool (JVM, local GeoNames TSV)
build --cities <tsv> --alternate-names <tsv> --country-info <tsv> --country-names-as-of <YYYY-MM-DD> --centers <tsv> --model <properties> [--name-overrides <tsv>] --catalog-version <id> --output-dir <new-dir>
enrich-countries --input <sqlite> --country-info <tsv> --alternate-names <tsv> --country-names-as-of <YYYY-MM-DD> --catalog-version <id> --output-dir <new-dir>
recalculate --input <sqlite> --centers <tsv> --model <properties> --catalog-version <new-id> --output-dir <new-dir>
validate --input <sqlite>
Paths are explicit. Existing outputs are never overwritten. --help prints this text.
"""

fun runCli(args: Array<String>, out: PrintStream = System.out, err: PrintStream = System.err): Int {
    if (args.contentEquals(arrayOf("--help"))) { out.println(HELP); return 0 }
    return try {
        require(args.isNotEmpty()) { "Command required. Use --help" }
        val command = args[0]
        val required = when (command) {
            "build" -> setOf("cities", "alternate-names", "centers", "model", "catalog-version", "output-dir", "country-info", "country-names-as-of")
            "enrich-countries" -> setOf("input","country-info","alternate-names","country-names-as-of","catalog-version","output-dir")
            "recalculate" -> setOf("input", "centers", "model", "catalog-version", "output-dir")
            "validate" -> setOf("input")
            else -> error("Unknown command: $command. Use --help")
        }
        require((args.size - 1) % 2 == 0) { "Each option needs a value" }
        val options = linkedMapOf<String, String>()
        args.drop(1).chunked(2).forEach { pair ->
            require(pair[0].startsWith("--") && !pair[1].startsWith("--")) { "Invalid option/value" }
            val key = pair[0].removePrefix("--")
            require(key !in options && (key in required || command == "build" && key == "name-overrides")) { "Unknown/duplicate option: $key" }
            options[key] = pair[1]
        }
        require(options.keys.containsAll(required)) { "Missing options: ${required - options.keys}" }
        fun path(key: String) = Path.of(options.getValue(key))
        val tool = CatalogTool()
        val result = when (command) {
            "build" -> tool.build(path("cities"), path("alternate-names"), path("centers"), path("model"), options["name-overrides"]?.let(Path::of), options.getValue("catalog-version"), path("output-dir"),path("country-info"),LocalDate.parse(options.getValue("country-names-as-of"))).toString()
            "enrich-countries" -> tool.enrichCountries(path("input"),path("country-info"),path("alternate-names"),LocalDate.parse(options.getValue("country-names-as-of")),options.getValue("catalog-version"),path("output-dir")).toString()
            "recalculate" -> tool.recalculate(path("input"), path("centers"), path("model"), options.getValue("catalog-version"), path("output-dir")).toString()
            else -> "VALID: " + tool.validate(path("input")).getValue("catalog_version")
        }
        if (command == "build") {
            out.println("Каталог для проверки: ${options.getValue("catalog-version")}")
            // Read the adjacent completed coverage report; never infer source coverage from SQLite alone.
            val coverage = java.nio.file.Files.readAllLines(Path.of(result).parent.resolve(PriorityAudit.COVERAGE))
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
