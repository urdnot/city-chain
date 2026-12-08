package com.cosmicpickle.citychain.catalog

import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection

const val IMPORT_POLICY_VERSION = "pplc-ppla-current-v1"

internal data class PriorityCityRow(val fields: List<String>, val source: String, val line: Long, val language: String = "ru") {
    val rawId get() = fields.getOrElse(0) { "" }
    val id get() = rawId.toLongOrNull()?.takeIf { it > 0 }
    val name get() = fields.getOrElse(1) { "" }
    val code get() = fields[7]
    val country get() = fields.getOrElse(8) { "" }
    var rejection: String? = null
    val names = mutableListOf<PriorityNameRow>()
    var canonical: SourceName? = null
    val included get() = canonical != null
    val reason get() = if (included) "" else rejection ?: if (names.isEmpty()) "no_${language}_candidates" else "all_${language}_candidates_rejected"
}

internal data class PriorityNameRow(val city: PriorityCityRow, val fields: List<String>, val source: String, val line: Long) {
    val rawId get() = fields.getOrElse(0) { "" }
    val id get() = rawId.toLongOrNull()?.takeIf { it > 0 }
    var outcome = "pending"
    var reason = ""
    var retainedId: Long? = null
    fun reject(code: String) { check(outcome == "pending"); outcome = "excluded"; reason = code }
}

/** Full source inventory, deliberately independent of QualityReport's bounded examples. */
class PriorityAudit(private val language: String = "ru") {
    internal val cities = mutableListOf<PriorityCityRow>()
    private val byId = mutableMapOf<Long, PriorityCityRow>()
    private var expectedNames = emptyList<SourceName>()
    var finished = false
        private set

    internal fun city(fields: List<String>, source: String, line: Long): PriorityCityRow? {
        if (!isPriorityCity(fields.getOrNull(7) ?: "")) return null
        val row = PriorityCityRow(fields.toList(), source, line, language)
        cities.add(row)
        row.id?.let { require(byId.putIfAbsent(it, row) == null) { "Duplicate priority city ID $it" } }
        return row
    }

    internal fun name(fields: List<String>, source: String, line: Long): PriorityNameRow? {
        if (fields.getOrNull(2) != language) return null
        val city = fields.getOrNull(1)?.toLongOrNull()?.let(byId::get) ?: return null
        return PriorityNameRow(city, fields.toList(), source, line).also { city.names.add(it) }
    }

    internal fun finish(candidates: List<SourceName>, retained: List<SourceName>) {
        val candidatesById = candidates.associateBy { it.id }
        val representatives = retained.associateBy { it.cityId to it.parsed.key }
        expectedNames = retained.filter { it.cityId in byId }
        for (city in cities) {
            city.canonical = expectedNames.singleOrNull { it.cityId == city.id && it.canonical }
            for (row in city.names) if (row.outcome == "pending") {
                val candidate = requireNotNull(candidatesById[row.id]) { "Unaccounted priority name at ${row.source}:${row.line}" }
                val representative = representatives.getValue(candidate.cityId to candidate.parsed.key)
                row.retainedId = representative.id
                row.outcome = if (candidate.id == representative.id) "accepted" else "merged"
                if (row.outcome == "merged") row.reason = "duplicate_normalized_key"
            }
        }
        finished = true
    }

    /** Compare identities and values with the actual published candidate, not just matching counts. */
    fun reconcile(connection: Connection) {
        check(finished) { "Priority audit is incomplete" }
        val expectedCities = cities.filter { it.included }.associate { requireNotNull(it.id) to it.code }
        val actualCities = connection.createStatement().use { statement ->
            statement.executeQuery("SELECT id,featureCode FROM cities WHERE featureCode IN ('PPLC','PPLA') AND id IN (SELECT cityId FROM city_names WHERE language='$language')").use { rows ->
                buildMap { while (rows.next()) put(rows.getLong(1), rows.getString(2)) }
            }
        }
        require(expectedCities == actualCities) { "Priority city source/SQLite identity mismatch" }
        val expected = expectedNames.associate { it.id to listOf(it.cityId.toString(), it.display, it.parsed.key, if (it.canonical) "1" else "0") }
        val actual = connection.createStatement().use { statement ->
            statement.executeQuery("""SELECT n.nameId,n.cityId,n.displayName,n.normalizedKey,n.isCanonical FROM city_names n
                JOIN cities c ON c.id=n.cityId WHERE c.featureCode IN ('PPLC','PPLA') AND n.language='$language'""").use { rows ->
                buildMap { while (rows.next()) put(rows.getLong(1), (2..5).map { rows.getString(it) }) }
            }
        }
        require(expected == actual) { "Priority name source/SQLite identity mismatch" }
        for (city in cities) {
            require(city.names.all { it.outcome in setOf("accepted", "merged", "excluded") })
            require(city.names.count { it.outcome == "accepted" } == expectedNames.count { it.cityId == city.id })
            for (row in city.names.filter { it.outcome != "excluded" }) {
                val retainedId = requireNotNull(row.retainedId)
                require(retainedId in expected && expected.getValue(retainedId)[0] == city.id.toString())
            }
        }
    }

    fun summary(): Map<String, Any> {
        if (!finished) return mapOf("evaluated" to false, "reason" to "TSV не читались; покрытие исходного набора не оценивалось")
        fun totals(rows: List<PriorityCityRow>) = linkedMapOf<String, Any>(
            "source" to rows.size, "included" to rows.count { it.included }, "missing" to rows.count { !it.included },
            "coverage_complete" to rows.all { it.included }, "${language}_candidates" to rows.sumOf { it.names.size },
            "accepted_names" to rows.sumOf { c -> c.names.count { it.outcome == "accepted" } },
            "merged_names" to rows.sumOf { c -> c.names.count { it.outcome == "merged" } },
            "rejected_names" to rows.sumOf { c -> c.names.count { it.outcome == "excluded" } })
        return linkedMapOf("evaluated" to true, "coverage_complete" to cities.all { it.included }, "total" to totals(cities),
            "PPLC" to totals(cities.filter { it.code == "PPLC" }), "PPLA" to totals(cities.filter { it.code == "PPLA" }))
    }

    fun consoleSummary(): String {
        check(finished)
        return listOf("PPLC", "PPLA").joinToString("; ") { code ->
            val rows = cities.filter { it.code == code }
            "$code: ${rows.count { it.included }}/${rows.size}, missing=${rows.count { !it.included }}"
        } + "; coverage_complete=${cities.all { it.included }}"
    }

    fun write(directory: Path): Map<String, String> {
        check(finished)
        writePriorityTsv(directory.resolve(EXCLUSIONS), exclusionHeader, exclusionRows(false))
        writePriorityTsv(directory.resolve(COVERAGE), coverageHeader.map { it.replace("ruCandidate", "${language}Candidate") }, sortedCities().map { city ->
            listOf(city.rawId, city.name, city.country, city.code, city.line.toString(), city.included.toString(),
                city.canonical?.display ?: "", city.canonical?.id?.toString() ?: "", city.names.size.toString(),
                city.names.count { it.outcome == "accepted" }.toString(), city.names.count { it.outcome == "merged" }.toString(),
                city.names.count { it.outcome == "excluded" }.toString(), city.reason)
        })
        return listOf(EXCLUSIONS, COVERAGE).associateWith { fileHash(directory.resolve(it)) }
    }

    /** Failure diagnostics cannot be mistaken for a completed, reconciled audit. */
    fun writePartial(directory: Path) {
        writePriorityTsv(directory.resolve("priority-city-exclusions.partial.tsv"), exclusionHeader, exclusionRows(true))
    }

    private fun sortedCities() = cities.sortedWith(compareBy<PriorityCityRow> { it.code }
        .thenBy { it.id ?: Long.MAX_VALUE }.thenBy { it.rawId }.thenBy { it.line })

    private fun exclusionRows(partial: Boolean): List<List<String>> = sortedCities().flatMap { city ->
        val result = ArrayList<List<String>>()
        fun row(type: String, outcome: String, name: PriorityNameRow?, reason: String): List<String> = listOf(
            type, outcome, city.rawId, city.name, city.country, city.code, name?.rawId ?: "", name?.fields?.getOrNull(3) ?: "",
            name?.fields?.getOrNull(4) ?: "", name?.fields?.getOrNull(6) ?: "", name?.fields?.getOrNull(7) ?: "",
            name?.fields?.getOrNull(8) ?: "", name?.fields?.getOrNull(9) ?: "", name?.source ?: city.source,
            (name?.line ?: city.line).toString(), reason, reasonText(reason,language), name?.retainedId?.toString() ?: "")
        if (!city.included) result.add(row("city", if (partial) "unresolved" else "excluded", null, if (partial) "audit_incomplete" else city.reason))
        city.names.filter { it.outcome != "accepted" }.sortedWith(compareBy<PriorityNameRow> { it.source }.thenBy { it.line }
            .thenBy { it.id ?: Long.MAX_VALUE }.thenBy { it.rawId }).forEach { name ->
            result.add(row("name", if (name.outcome == "pending") "unresolved" else name.outcome, name,
                if (name.outcome == "pending") "audit_incomplete" else name.reason))
        }
        result
    }

    companion object {
        const val EXCLUSIONS = "priority-city-exclusions.tsv"
        const val COVERAGE = "priority-city-coverage.tsv"
        val exclusionHeader = listOf("entityType","outcome","cityId","sourceCityName","countryCode","featureCode","alternateNameId",
            "sourceName","sourcePreferred","sourceColloquial","sourceHistoric","sourceFrom","sourceTo","sourceFile","sourceLine","reasonCode","reason","retainedNameId")
        val coverageHeader = listOf("cityId","sourceCityName","countryCode","featureCode","sourceLine","included","canonicalName","canonicalNameId",
            "ruCandidateRows","acceptedNameRows","mergedNameRows","rejectedNameRows","cityReason")
    }
}

private fun reasonText(code: String, language: String = "ru"): String = when (code) {
    "cities.bad_fields" -> "Неверное число полей города"
    "cities.unsupported_en_feature_code" -> "Тип объекта не входит в разрешённые featureCode английского каталога"
    "cities.below_min_population" -> "Население ниже порога EN; город не PPLC и не относится к английской сложности 1"
    "cities.bad_id" -> "Недопустимый ID города"
    "cities.bad_coordinates" -> "Недопустимые координаты города"
    "cities.bad_attributes" -> "Недопустимые атрибуты города/код страны"
    "names.bad_fields" -> "Неверное число полей имени"
    "names.bad_id" -> "Недопустимый ID имени"
    "names.bad_flags" -> "Недопустимое значение флага имени"
    "names.historic" -> "Историческое название"
    "names.invalid_name" -> if (language == "ru") "Название не соответствует правилам русского ввода" else "Название не соответствует правилам $language"
    "names.no_playable_letter" -> "Нет допустимой игровой буквы"
    "names.invalid_or_unplayable" -> "Название не соответствует английским правилам или не имеет игровой буквы"
    "names.contains_digits" -> "Название с цифрами исключено целиком"
    "names.service_record" -> "Служебная запись, а не игровое название"
    "names.colloquial" -> "Разговорное имя не приоритетного города"
    "names.invalid_period" -> "Некорректный период действия имени"
    "names.future" -> "Период действия имени ещё не наступил"
    "names.expired" -> "Период действия имени завершился"
    "parent_city_rejected" -> "Город исключён из-за ошибки исходных атрибутов"
    "no_ru_candidates" -> "В источнике нет связанных русских названий"
    "all_ru_candidates_rejected" -> "Все русские названия исключены; см. записи имён"
    "duplicate_normalized_key" -> "Объединено с именем того же нормализованного ключа"
    "cities.excluded_id" -> "GeoNames ID входит в список исключений каталога"
    "audit_incomplete" -> "Запуск прерван; аудит не завершён"
    else -> when {
        code.matches(Regex("no_[a-z]{2}_candidates")) -> "Нет названий выбранного языка: $code"
        code.matches(Regex("all_[a-z]{2}_candidates_rejected")) -> "Все названия выбранного языка исключены: $code"
        else -> error("Undocumented priority audit reason: $code")
    }
}

internal fun priorityTsvEscape(value: String) = value.replace("\\", "\\\\").replace("\t", "\\t").replace("\r", "\\r").replace("\n", "\\n")
private fun writePriorityTsv(path: Path, header: List<String>, rows: List<List<String>>) {
    Files.newBufferedWriter(path, Charsets.UTF_8).use { writer ->
        writer.appendLine(header.joinToString("\t"))
        for (row in rows) { check(row.size == header.size); writer.appendLine(row.joinToString("\t", transform = ::priorityTsvEscape)) }
    }
}
