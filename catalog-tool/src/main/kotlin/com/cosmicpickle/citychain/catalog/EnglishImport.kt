package com.cosmicpickle.citychain.catalog

import com.cosmicpickle.citychain.domain.language.GameLanguageProfile
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate

const val EN_IMPORT_POLICY_VERSION = "english-ascii-latin-source-order-v1"
const val EN_POPULATION_POLICY_VERSION = "minimum-population-capital-easy-v1"
const val EN_FEATURE_POLICY_VERSION = "allowed-feature-codes-v1"
const val EN_ALLOWED_FEATURE_CODES = "PPL,PPLA,PPLA2,PPLA3,PPLA4,PPLA5,PPLC,PPLCD"
private val allowedEnglishFeatures = EN_ALLOWED_FEATURE_CODES.split(',').toSet()
internal fun isAllowedEnglishFeature(code: String) = code in allowedEnglishFeatures
private const val ID_BASE = 1_000_000_000_000L

/** Independent admission policy: Russian source identities, filtering and ordering stay untouched. */
class EnglishImporter(private val report: QualityReport, private val profile: GameLanguageProfile,
    private val asOf: LocalDate, private val directory: Path,
    private val minPopulation: Long = 0, private val model: RankingModel? = null) {
    fun load(citiesPath: Path, namesPath: Path, countries: CountryImport,
        originalNames: Path = namesPath, originalLines: List<Long>? = null,
        exclusions: CityExclusions = CityExclusions.load()): ImportedCatalog {
        require(profile.language.code == "en")
        require(minPopulation >= 0 && (minPopulation == 0L || model != null))
        val cities = sortedMapOf<Long, SourceCity>()
        val difficulty = mutableMapOf<Long, Int>()
        val excludedPopulation = hashSetOf<Long>()
        val excludedFeature = hashSetOf<Long>()
        val candidates = mutableListOf<SourceName>()
        val rawEnglish = hashSetOf<Long>()
        val seenIds = hashSetOf<Long>()
        fun checkedId(raw: String): Long = raw.toLong().also { require(it in 1 until ID_BASE) { "EN source ID out of namespace bounds: $raw" } }
        fun clean(value: Any?) = value.toString().replace("\t", "\\t").replace("\r", "\\r").replace("\n", "\\n").replace("\u0000", "\\0")
        Files.newBufferedWriter(directory.resolve("en-name-provenance.tsv")).use { provenance ->
            provenance.appendLine("nameId\tcityId\tsourceKind\tsourceId\tsourceLine\tsourceLanguage\tdisplayName\tretainedId\tdecision\toriginalCityName")
            fun record(id: Long, cityId: Long, kind: String, sourceId: Long, line: Long, language: String,
                display: String, retained: Long?, decision: String) {
                provenance.appendLine(listOf(id, cityId, kind, sourceId, line, language, display, retained ?: "", decision,
                    cities[cityId]?.sourceName.orEmpty()).joinToString("\t", transform = ::clean))
            }
            val citiesHash = readSource(citiesPath) { line, f ->
                report.count("cities.rows")
                val audit = report.priorityAudit.city(f, citiesPath.fileName.toString(), line)
                fun reject(code: String) { report.reject(code, "line=$line"); audit?.rejection = code }
                if (f.size != 19) { reject("cities.bad_fields"); return@readSource }
                val id = checkedId(f[0])
                require(id !in cities) { "Duplicate city ID $id" }
                if (exclusions.skip(id, "en.cities")) { reject("cities.excluded_id"); return@readSource }
                val lat = f[4].toDoubleOrNull(); val lon = f[5].toDoubleOrNull()
                if (lat == null || lon == null || !validCoordinates(lat, lon)) { reject("cities.bad_coordinates"); return@readSource }
                if (!f[8].matches(Regex("[A-Z]{2}")) || f[7].isBlank()) { reject("cities.bad_attributes"); return@readSource }
                val population = f[14].toLongOrNull()?.takeIf { it > 0 } ?: 5000L.also {
                    report.reject("cities.population_fallback", "id=$id line=$line")
                    report.populationFallbacks.add(listOf(id.toString(), line.toString(), f[14]))
                }
                cities[id] = SourceCity(id, f[8], f[7], lat, lon, population, f[1], f[2], line)
                report.count("cities.valid")
                if (!isAllowedEnglishFeature(f[7])) {
                    excludedFeature.add(id)
                    reject("cities.unsupported_en_feature_code")
                    report.count("cities.feature_rejected." + f[7])
                    return@readSource
                }
                report.count("cities.feature_allowed")
                val level = model?.calculate(cities.getValue(id), "en")?.difficulty ?: 3
                difficulty[id] = level
                if (population < minPopulation) report.count("cities.source_below_min_population")
                if (population >= minPopulation) report.count("cities.admitted_by_population")
                if (f[7] == "PPLC") report.count("cities.admitted_by_capital")
                if (level == 1) report.count("cities.admitted_by_easy")
                if (population < minPopulation && f[7] != "PPLC" && level != 1) {
                    excludedPopulation.add(id)
                    reject("cities.below_min_population")
                } else report.count("cities.admitted_unique")
            }
            fun add(fields: List<String>, line: Long, kind: String, sourceId: Long, language: String) {
                val cityId = fields[1].toLong()
                val city = cities.getValue(cityId)
                val id = if (kind == "main") ID_BASE + cityId else 2 * ID_BASE + sourceId
                val auditFields = fields.toMutableList().also { it[0] = id.toString(); it[2] = "en" }
                val audit = report.priorityAudit.name(auditFields, if (kind == "main") citiesPath.fileName.toString() else originalNames.fileName.toString(), line)
                fun reject(reason: String) {
                    report.reject(reason, "id=$sourceId city=$cityId line=$line name=${fields[3]}")
                    audit?.reject(reason)
                    record(id, cityId, kind, sourceId, line, language, fields[3], null, reason)
                }
                if (kind != "main") {
                    if (language.isNotEmpty() && !language.matches(Regex("[a-z]{2,3}(?:-[A-Za-z0-9]+)*")) ||
                        language in setOf("link", "post", "iata", "icao", "faac", "abbr", "wkdt", "unlc") ||
                        fields[3].contains("://") || fields[3].startsWith("www.")) { reject("names.service_record"); return }
                    if (fields.subList(4, 8).any { it !in setOf("", "0", "1") }) { reject("names.bad_flags"); return }
                    if (fields[7] == "1") { reject("names.historic"); return }
                    if (fields[6] == "1" && !isPriorityCity(city.featureCode)) { reject("names.colloquial"); return }
                    val period = try {
                        val from = CountryImport.boundary(fields[8], false); val to = CountryImport.boundary(fields[9], true)
                        when {
                            from != null && to != null && from > to -> "names.invalid_period"
                            from != null && from > asOf -> "names.future"
                            to != null && to < asOf -> "names.expired"
                            else -> null
                        }
                    } catch (_: IllegalArgumentException) { "names.invalid_period" }
                      catch (_: java.time.DateTimeException) { "names.invalid_period" }
                    if (period != null) { reject(period); return }
                }
                if (fields[3].codePoints().anyMatch(Character::isDigit)) { reject("names.contains_digits"); return }
                val parsed = parseName(fields[3], profile)
                if (parsed == null) { reject("names.invalid_or_unplayable"); return }
                candidates.add(SourceName(id, cityId, fields[3], parsed, language == "en" && fields[4] == "1", fields[5] == "1",
                    language = "en", sourceId = sourceId, sourceLanguage = language, sourceLine = line, sourceKind = kind))
                report.count("names.eligible")
                if (kind == "main") report.count("main.admitted")
            }
            cities.values.filter { it.id !in excludedFeature && it.id !in excludedPopulation }.forEach { city ->
                add(listOf("", city.id.toString(), "", city.asciiName, "", "", "", "", "", ""), city.sourceLine, "main", city.id, "")
            }
            val namesHash = readSource(namesPath) { routedLine, fields ->
                val line = originalLines?.get(Math.toIntExact(routedLine - 1)) ?: routedLine
                require(fields.size == 10) { "Invalid alternateNames structure at $line" }
                countries.accept(line, fields)
                report.count("names.rows")
                val cityId = fields[1].toLongOrNull()
                if (cityId !in cities) return@readSource
                if (fields[2] == "en") rawEnglish.add(cityId!!)
                if (cityId in excludedFeature || cityId in excludedPopulation) return@readSource
                val id = checkedId(fields[0])
                require(seenIds.add(id)) { "Duplicate relevant alternateNameId $id" }
                add(fields, line, "alternate", id, fields[2])
            }
            val names = candidates.groupBy { it.cityId }.toSortedMap().flatMap { (_, group) ->
                val canonical = group.filter { it.preferred }.minByOrNull { it.sourceLine }
                    ?: group.find { it.sourceKind == "main" } ?: group.minBy { it.sourceLine }
                report.count("canonical." + when {
                    canonical.preferred -> "preferred_en"
                    canonical.sourceKind == "main" -> "main_fallback"
                    else -> "other_fallback"
                })
                val unique = group.distinctBy { it.parsed.key }
                val representatives = unique.associateBy { it.parsed.key }
                group.forEach { name ->
                    val retained = representatives.getValue(name.parsed.key)
                    record(name.id, name.cityId, name.sourceKind, name.sourceId, name.sourceLine, name.sourceLanguage,
                        name.display, retained.id, if (retained.id == name.id) "accepted" else "merged")
                }
                report.count("names.duplicate_key", (group.size - unique.size).toLong())
                unique.map { it.copy(canonical = it.parsed.key == canonical.parsed.key) }
            }.sortedBy { it.id }
            val populated = names.mapTo(hashSetOf()) { it.cityId }
            Files.newBufferedWriter(directory.resolve("missing-en-source.tsv")).use { writer ->
                writer.appendLine("cityId\tfeatureCode\tasciiname\tincludedInGame")
                cities.values.filter { it.id !in rawEnglish }.forEach {
                    writer.appendLine(listOf(it.id, it.featureCode, it.asciiName, it.id in populated).joinToString("\t", transform = ::clean))
                }
            }
            Files.newBufferedWriter(directory.resolve("excluded-en-cities.tsv")).use { writer ->
                writer.appendLine("cityId\tsourceLine\toriginalName\tasciiname\tpopulation\tminPopulation\tdifficulty\treason\tfeatureCode")
                cities.values.filter { it.id !in populated }.forEach {
                    val reason = when (it.id) {
                        in excludedFeature -> "cities.unsupported_en_feature_code"
                        in excludedPopulation -> "cities.below_min_population"
                        else -> "no_usable_en_names"
                    }
                    if (it.id !in excludedFeature && it.id !in excludedPopulation) report.reject("cities.no_usable_en", "id=${it.id}")
                    writer.appendLine(listOf(it.id, it.sourceLine, it.sourceName, it.asciiName, it.population, minPopulation, difficulty[it.id] ?: "", reason, it.featureCode).joinToString("\t", transform = ::clean))
                }
            }
            Files.newBufferedWriter(directory.resolve("retained-below-population.tsv")).use { writer ->
                writer.appendLine("cityId\tpopulation\tdifficulty\tkeptByCapital\tkeptByEasy")
                cities.values.filter { it.id in populated && it.population < minPopulation }.forEach {
                    report.count("cities.retained_below_min_population")
                    writer.appendLine(listOf(it.id, it.population, difficulty.getValue(it.id), it.featureCode == "PPLC", difficulty.getValue(it.id) == 1).joinToString("\t"))
                }
            }
            report.count("source.raw_en_cities", rawEnglish.size.toLong())
            report.count("source.missing_en_cities", (cities.size - rawEnglish.size).toLong())
            report.priorityAudit.finish(candidates, names)
            require(populated.isNotEmpty()) { "Empty EN catalog" }
            return ImportedCatalog(cities.values.filter { it.id in populated }, names,
                mapOf("source_cities_sha256" to citiesHash, "source_names_sha256" to namesHash, "source_overrides_sha256" to "none"), null)
        }
    }
}
