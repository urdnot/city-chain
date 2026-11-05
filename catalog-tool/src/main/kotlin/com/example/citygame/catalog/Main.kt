package com.example.citygame.catalog

import java.io.PrintStream
import java.nio.file.Path
import kotlin.system.exitProcess

private const val HELP = """catalog-tool (JVM, local GeoNames TSV)
build --cities <tsv> --alternate-names <tsv> --centers <tsv> --model <properties> [--name-overrides <tsv>] --catalog-version <id> --output-dir <new-dir>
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
            "build" -> setOf("cities", "alternate-names", "centers", "model", "catalog-version", "output-dir")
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
            "build" -> tool.build(path("cities"), path("alternate-names"), path("centers"), path("model"), options["name-overrides"]?.let(Path::of), options.getValue("catalog-version"), path("output-dir")).toString()
            "recalculate" -> tool.recalculate(path("input"), path("centers"), path("model"), options.getValue("catalog-version"), path("output-dir")).toString()
            else -> "VALID: " + tool.validate(path("input")).getValue("catalog_version")
        }
        out.println(result)
        0
    } catch (e: Exception) {
        err.println("ERROR (${e.javaClass.simpleName}): ${e.message ?: "No details"}")
        1
    }
}

fun main(args: Array<String>) { exitProcess(runCli(args)) }
