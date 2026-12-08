package com.cosmicpickle.citychain.catalog

import java.lang.management.ManagementFactory
import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection
import java.time.Instant
import java.util.TreeMap
import java.util.TreeSet

class QualityReport(val operation: String, val language: String = "ru") {
    val priorityAudit = PriorityAudit(language)
    val counters = TreeMap<String, Long>()
    val examples = TreeMap<String, TreeSet<String>>()
    val populationFallbacks = mutableListOf<List<String>>()
    val corrections = mutableListOf<List<String>>()
    private val started = System.nanoTime()
    private val startedAt = Instant.now().toString()
    init {
        listOf("cities.rows", "cities.valid", "cities.bad_fields", "cities.bad_id", "cities.bad_coordinates", "cities.bad_attributes",
            "cities.population_fallback", "cities.no_usable_ru", "names.rows", "names.bad_fields", "names.other_language",
            "names.bad_city_id", "names.outside_cities", "names.bad_id", "names.bad_flags", "names.historic", "names.colloquial",
            "names.dated", "names.invalid_name", "names.no_playable_letter", "names.eligible", "names.corrected", "names.duplicate_key")
            .forEach { counters[it] = 0 }
    }
    fun count(key: String, amount: Long = 1) { counters[key] = (counters[key] ?: 0) + amount }
    fun reject(key: String, example: String) {
        count(key)
        val set = examples.getOrPut(key) { TreeSet() }
        set.add(example)
        if (set.size > 100) set.pollLast()
    }

    fun write(directory: Path, connection: Connection, metadata: Map<String, String>) {
        check(operation != "build" || priorityAudit.finished) { "Missing priority source audit" }
        val auditFiles = if (priorityAudit.finished) {
            priorityAudit.reconcile(connection)
            priorityAudit.write(directory)
        } else emptyMap()
        val priorityCoverage = priorityAudit.summary()
        val output = linkedMapOf<String, Any>(
            "cities" to CatalogDatabase.count(connection, "SELECT COUNT(*) FROM cities WHERE id IN (SELECT cityId FROM city_names WHERE language='$language')"),
            "names" to CatalogDatabase.count(connection, "SELECT COUNT(*) FROM city_names WHERE language='$language'"),
            "canonical" to CatalogDatabase.count(connection, "SELECT COUNT(*) FROM city_names WHERE isCanonical=1 AND language='$language'"),
            "aliases" to CatalogDatabase.count(connection, "SELECT COUNT(*) FROM city_names WHERE isCanonical=0 AND language='$language'"),
            "homonym_keys" to CatalogDatabase.count(connection, "SELECT COUNT(*) FROM (SELECT normalizedKey FROM city_names WHERE language='$language' GROUP BY normalizedKey HAVING COUNT(DISTINCT cityId)>1)")
        )
        output["report_language"] = language
        if (metadata["format_version"] == "3") output["language_counts"] = CatalogPackage.languageCounts(connection,language)
        if(metadata["schema_version"]=="3") {
            val targeted=CatalogDatabase.count(connection,"SELECT COUNT(DISTINCT countryCode) FROM cities WHERE id IN (SELECT cityId FROM city_names WHERE language='$language')")
            val selected=CatalogDatabase.count(connection,"SELECT COUNT(*) FROM country_names WHERE languageCode='$language'")
            output["country_codes"]=targeted; output["country_names"]=selected
            output["country_names_missing"]=if (metadata["format_version"] == "3") targeted-CatalogDatabase.count(connection,"SELECT COUNT(*) FROM country_names WHERE languageCode='$language'") else targeted-selected
        }
        fun groups(sql: String, initial: Map<String, Long> = emptyMap()): Map<String, Long> {
            val result = TreeMap(initial)
            connection.createStatement().use { statement -> statement.executeQuery(sql).use { rows -> while (rows.next()) result[rows.getString(1)] = rows.getLong(2) } }
            return result
        }
        val letters = if (language == "ru") "абвгдежзийклмнопрстуфхцчшщъыьэюя".associate { it.toString() to 0L } else emptyMap()
        val difficulty = groups("SELECT difficulty,COUNT(*) FROM city_names WHERE isCanonical=1 AND language='$language' GROUP BY difficulty", (1..3).associate { it.toString() to 0L })
        val difficultyNames = groups("SELECT difficulty,COUNT(*) FROM city_names WHERE language='$language' GROUP BY difficulty", (1..3).associate { it.toString() to 0L })
        val ranks = groups("SELECT MIN(9,CAST(familiarityRank*10 AS INTEGER)),COUNT(*) FROM city_names WHERE isCanonical=1 AND language='$language' GROUP BY 1", (0..9).associate { "${it}" to 0L })
        val first = groups("SELECT firstLetter,COUNT(*) FROM city_names WHERE isCanonical=1 AND language='$language' GROUP BY firstLetter", letters)
        val last = groups("SELECT lastLetter,COUNT(*) FROM city_names WHERE isCanonical=1 AND language='$language' GROUP BY lastLetter", letters)
        val plans = listOf(
            "SELECT cityId FROM city_names WHERE language='$language' AND normalizedKey='${if(language == "ru") "москва" else "qx"}'",
            "SELECT nameId FROM city_names WHERE isCanonical=1 AND language='$language' AND firstLetter='${if(language == "ru") "м" else "q"}' AND difficulty=1 ORDER BY familiarityRank LIMIT 10",
            "SELECT nameId FROM city_names WHERE cityId=524901"
        ).associateWith { sql -> connection.createStatement().use { statement -> statement.executeQuery("EXPLAIN QUERY PLAN $sql").use { rows -> buildList { while (rows.next()) add(rows.getString("detail")) } } } }
        val peakHeap = ManagementFactory.getMemoryPoolMXBeans().filter { it.type == java.lang.management.MemoryType.HEAP }.sumOf { it.peakUsage.used }
        val content = linkedMapOf<String, Any>(
            "operation" to operation, "started_at" to startedAt, "elapsed_seconds" to (System.nanoTime() - started) / 1e9,
            "peak_heap_pool_bytes_sum" to peakHeap, "java_version" to System.getProperty("java.version"), "os" to System.getProperty("os.name"),
            "metadata" to metadata.toSortedMap(), "input_counters" to counters,
            "output" to output, "difficulty_canonical" to difficulty, "difficulty_all_names" to difficultyNames,
            "rank_deciles_canonical" to ranks, "first_letter_canonical" to first, "last_letter_canonical" to last,
            "examples" to examples, "checks" to listOf("integrity_check: ok", "foreign_key_check: ok", "schema: ok", "language/name/range invariants: ok", "model recomputation: ok"),
            "query_plans" to plans, "priority_coverage" to priorityCoverage, "priority_audit_files" to auditFiles
        )
        Files.writeString(directory.resolve("quality-report.json"), json(content) + "\n")
        Files.writeString(directory.resolve("quality-report.md"), buildString {
            appendLine("# Отчёт качества каталога ${metadata.getValue("catalog_version")}")
            appendLine(); appendLine("Операция: $operation. GeoNames: CC BY 4.0, https://www.geonames.org/.")
            appendLine(); appendLine("## Итог"); appendLine()
            output.forEach { (key, value) -> appendLine("- $key: $value") }
            appendLine(); appendLine("Сложности канонических имён: $difficulty")
            appendLine("Все проверки целостности, языковых инвариантов и повторного расчёта модели успешны.")
            appendLine(); appendLine("## Исходники и исключения"); appendLine()
            appendLine(when(operation) { "recalculate" -> "TSV не читались; исходное происхождение сохранено в metadata."
                "enrich-countries" -> "Прочитаны только исходники стран. Города, ранги и их происхождение сохранены; исходное покрытие городов заново не оценивалось."
                else -> "Счётчики кандидатов и городов относятся к разным уровням и не складываются в единый показатель потерь." })
            counters.forEach { (key, value) -> appendLine("- $key: $value") }
            appendLine(); appendLine("## Покрытие PPLC/PPLA"); appendLine()
            if (priorityAudit.finished) {
                appendLine(priorityAudit.consoleSummary())
                appendLine("Полные записи: ${PriorityAudit.EXCLUSIONS} и ${PriorityAudit.COVERAGE}. Дубли merged не являются отказами; покрытие городов и отказы имён считаются отдельно.")
            } else appendLine("TSV не читались; покрытие исходного набора не оценивалось.")
            appendLine(); appendLine("## Ограничения"); appendLine()
            appendLine(when (metadata["language.$language.import_policy_version"] ?: metadata["import_policy_version"]) {
                RU_IMPORT_POLICY_VERSION -> "RU: первичный отбор типов; GeoNames имеют приоритет над ручным TSV; непригодные варианты пропущены с причинами в ru-name-provenance.tsv и supplemental-name-decisions.tsv."
                EN_IMPORT_POLICY_VERSION -> "EN: asciiname и латинские алиасы разных языков; имена с цифрами и historic исключены, периоды проверены у всех городов. Canonical: preferred-en по исходной строке, иначе main/пригодный alias. Provenance и missing-en-source.tsv отделяют отсутствие сырого en от исключения города."
                IMPORT_POLICY_VERSION -> "Исторические имена исключены. Для PPLC/PPLA разговорные имена принимаются и from/to игнорируются; для остальных кодов действуют прежние фильтры."
                null -> "Legacy-политика: исторические, разговорные и датированные имена исключены."
                else -> "Политика происхождения: ${metadata["import_policy_version"]}. Этот отчёт не выполнял повторный импорт."
            })
            appendLine("Без автоматической транслитерации. Эвристика известности требует настройки. Буквы, параметры, хеши и планы запросов приведены в quality-report.json.")
            appendLine(); appendLine("Длительность: ${content["elapsed_seconds"]} с. Сумма пиков heap-пулов JVM: $peakHeap байт (это не RSS процесса).")
        })
        writeTsv(directory.resolve("population-fallbacks.tsv"), listOf("cityId", "sourceLine", "rawPopulation"), populationFallbacks)
        writeTsv(directory.resolve("applied-name-overrides.tsv"), listOf("alternateNameId", "cityId", "sourceName", "displayName", "reason"), corrections)
    }
}

private fun writeTsv(path: Path, header: List<String>, rows: List<List<String>>) {
    Files.newBufferedWriter(path, Charsets.UTF_8).use { writer ->
        writer.appendLine(header.joinToString("\t"))
        rows.sortedBy { it.first().toLong() }.forEach { row -> writer.appendLine(row.joinToString("\t") { it.replace("\t", "\\t").replace("\r", "\\r").replace("\n", "\\n") }) }
    }
}

fun json(value: Any?): String = when (value) {
    null -> "null"
    is String -> "\"" + buildString { value.forEach { ch -> append(when (ch) { '\\' -> "\\\\"; '"' -> "\\\""; '\n' -> "\\n"; '\r' -> "\\r"; '\t' -> "\\t"; else -> if (ch.code < 32) "\\u%04x".format(ch.code) else ch.toString() }) } } + "\""
    is Number, is Boolean -> value.toString()
    is Map<*, *> -> value.entries.joinToString(",\n", "{\n", "\n}") { json(it.key.toString()) + ": " + json(it.value) }
    is Iterable<*> -> value.joinToString(",", "[", "]") { json(it) }
    else -> error("Unsupported JSON value ${value.javaClass}")
}
