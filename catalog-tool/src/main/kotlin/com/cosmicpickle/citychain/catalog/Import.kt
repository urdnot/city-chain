package com.cosmicpickle.citychain.catalog

import com.cosmicpickle.citychain.domain.language.*
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.file.Files
import java.nio.file.Path
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.TreeMap

data class SourceCity(val id: Long, val country: String, val featureCode: String, val latitude: Double, val longitude: Double, val population: Long,
    val sourceName: String = "", val asciiName: String = "", val sourceLine: Long = 0)
data class ParsedName(val key: String, val first: String, val last: String, val start: Int, val end: Int)
data class SourceName(val id: Long, val cityId: Long, val display: String, val parsed: ParsedName, val preferred: Boolean, val short: Boolean, val canonical: Boolean = false, val language: String = "ru",
    val sourceId: Long = id, val sourceLanguage: String = language, val sourceLine: Long = 0, val sourceKind: String = "alternate")
data class OverrideName(val cityId: Long, val display: String, val reason: String)
data class ImportedCatalog(val cities: List<SourceCity>, val names: List<SourceName>, val hashes: Map<String, String>, val overridesBytes: ByteArray?)

fun isPriorityCity(featureCode: String) = featureCode == "PPLC" || featureCode == "PPLA"

fun parseName(display: String, profile: GameLanguageProfile = GameLanguageProfiles.russian): ParsedName? {
    val key = profile.normalizer.normalize(display) as? NameNormalizationResult.Success ?: return null
    val first = profile.letterRules.firstSymbol(display) as? CitySymbolResult.Found ?: return null
    val last = profile.letterRules.lastSymbol(display) as? CitySymbolResult.Found ?: return null
    return ParsedName(key.key, first.letter.toString(), last.letter.toString(), last.range.startInclusive, last.range.endExclusive)
}

fun strictUtf8(bytes: ByteArray): String = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
fun digestHex(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).hex()
fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
fun fileHash(path: Path): String {
    val digest = MessageDigest.getInstance("SHA-256")
    Files.newInputStream(path).use { stream -> DigestInputStream(stream, digest).use { it.transferTo(java.io.OutputStream.nullOutputStream()) } }
    return digest.digest().hex()
}

/** Hashes exactly the bytes consumed by the strict streaming reader. */
fun readSource(path: Path, action: (Long, List<String>) -> Unit): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val decoder = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
    DigestInputStream(Files.newInputStream(path), digest).use { stream ->
        BufferedReader(InputStreamReader(stream, decoder)).use { reader ->
            var lineNumber = 0L
            while (true) {
                val line = reader.readLine() ?: break
                action(++lineNumber, line.split('\t'))
            }
        }
    }
    return digest.digest().hex()
}

class Importer(private val report: QualityReport, private val profile: GameLanguageProfile = GameLanguageProfiles.russian,
    private val policy: String = IMPORT_POLICY_VERSION, private val reportDirectory: Path? = null) {
    fun load(citiesPath: Path, namesPath: Path, overridesPath: Path?, countryImport: CountryImport? = null,
        originalNamesPath: Path = namesPath, originalLines: List<Long>? = null, supplementalPath: Path? = null,
        exclusions: CityExclusions = CityExclusions.load()): ImportedCatalog {
        val modern = policy == RU_IMPORT_POLICY_VERSION
        require(policy == IMPORT_POLICY_VERSION || modern && currentRussian(profile)) { "Unsupported RU import profile/policy" }
        require(supplementalPath == null || modern) { "Supplemental names require current RU import policy" }
        val cities = TreeMap<Long, SourceCity>()
        val seenCityIds = hashSetOf<Long>()
        val rejectedTypes = mutableListOf<List<String>>()
        val decisions = mutableListOf<RussianNameDecision>()
        val citiesHash = readSource(citiesPath) { line, f ->
            report.count("cities.rows")
            val auditRow = report.priorityAudit.city(f, citiesPath.fileName.toString(), line)
            fun rejectCity(code: String, detail: String) { report.reject(code, detail); auditRow?.rejection = code }
            if (f.size != 19) { rejectCity("cities.bad_fields", line.toString()); return@readSource }
            val id = f[0].toLongOrNull()?.takeIf { it > 0 }
            if (id == null) { rejectCity("cities.bad_id", "line=$line"); return@readSource }
            require(seenCityIds.add(id)) { "Duplicate city ID $id at line $line" }
            if (exclusions.skip(id, profile.language.code + ".cities")) {
                rejectCity("cities.excluded_id", "id=$id line=$line")
                return@readSource
            }
            if (modern && f[7] !in russianFeatures) {
                rejectCity("cities.unsupported_ru_feature_code", "id=$id line=$line featureCode=${f[7]}")
                rejectedTypes.add(listOf(id.toString(),line.toString(),f[7],"cities.unsupported_ru_feature_code"))
                return@readSource
            }
            val latitude = f[4].toDoubleOrNull()
            val longitude = f[5].toDoubleOrNull()
            if (latitude == null || longitude == null || !validCoordinates(latitude, longitude)) {
                rejectCity("cities.bad_coordinates", "id=$id line=$line"); return@readSource
            }
            if (!f[8].matches(Regex("[A-Z]{2}")) || f[7].isBlank()) {
                rejectCity("cities.bad_attributes", "id=$id line=$line"); return@readSource
            }
            val population = f[14].toLongOrNull()?.takeIf { it > 0 } ?: 5000L.also {
                report.reject("cities.population_fallback", "id=$id line=$line")
                report.populationFallbacks.add(listOf(id.toString(), line.toString(), f[14]))
            }
            cities[id] = SourceCity(id, f[8], f[7], latitude, longitude, population, f[1], f[2], line)
            report.count("cities.valid")
        }
        val overrideBytes = overridesPath?.let { Files.readAllBytes(it) }
        val overrides = readOverrides(overrideBytes).filterValues { !exclusions.skip(it.cityId, "ru.overrides") }
        val seenOverrides = hashSetOf<Long>()
        val seenNameIds = hashSetOf<Long>()
        val candidates = mutableListOf<SourceName>()
        val namesHash = readSource(namesPath) { routedLine, f ->
            val line = originalLines?.get(Math.toIntExact(routedLine-1)) ?: routedLine
            countryImport?.accept(line,f)
            report.count("names.rows")
            val auditRow = report.priorityAudit.name(f, originalNamesPath.fileName.toString(), line)
            var tracked: RussianNameDecision? = null
            fun rejectName(code: String, detail: String) { report.reject(code, detail); auditRow?.reject(code); tracked?.reason = "$code: $detail" }
            if (f.size != 10) { rejectName("names.bad_fields", "line=$line"); return@readSource }
            if (f[2] != profile.language.code) { report.count("names.other_language"); return@readSource }
            val cityId = f[1].toLongOrNull()?.takeIf { it > 0 }
            if (cityId == null) { report.reject("names.bad_city_id", "line=$line"); return@readSource }
            val id = f[0].toLongOrNull()?.takeIf { it > 0 }
            if (id == null) { rejectName("names.bad_id", "line=$line city=$cityId"); return@readSource }
            if(modern && cityId in seenCityIds) {
                require(id < 1_000_000_000_000L) { "RU alternateNameId overlaps reserved namespace at line $line" }
                tracked = RussianNameDecision(id,cityId,originalNamesPath.toString(),line,"alternate",f[3]).also(decisions::add)
            }
            if (cityId !in cities) { report.count("names.outside_cities"); auditRow?.reject("parent_city_rejected"); tracked?.reason="parent_city_rejected"; return@readSource }
            require(seenNameIds.add(id)) { "Duplicate relevant alternateNameId $id" }
            val correction = overrides[id]
            if (correction != null) {
                require(correction.cityId == cityId) { "Override cityId mismatch for $id" }
                seenOverrides.add(id)
                report.corrections.add(listOf(id.toString(), cityId.toString(), f[3], correction.display, correction.reason))
                report.count("names.corrected")
            }
            if (f.subList(4, 8).any { it !in setOf("", "0", "1") }) {
                rejectName("names.bad_flags", "id=$id line=$line"); return@readSource
            }
            if (f[7] == "1") { rejectName("names.historic", "id=$id line=$line"); return@readSource }
            val priority = isPriorityCity(cities.getValue(cityId).featureCode)
            if (!priority && f[6] == "1") { rejectName("names.colloquial", "id=$id line=$line"); return@readSource }
            if (!priority && (f[8].isNotEmpty() || f[9].isNotEmpty())) { rejectName("names.dated", "id=$id line=$line"); return@readSource }
            val display = correction?.display ?: f[3]
            val parsed = parseName(display, profile)
            if (parsed == null) {
                val (reason,detail) = invalidRussianName(display,profile)
                rejectName(reason, "id=$id line=$line name=$display $detail"); return@readSource
            }
            candidates.add(SourceName(id, cityId, display, parsed, f[4] == "1", f[5] == "1", language = profile.language.code))
            report.count("names.eligible")
        }
        require(seenOverrides == overrides.keys) { "Unknown/ineligible override references: ${overrides.keys - seenOverrides}" }
        val supplementalBytes = supplementalPath?.let(Files::readAllBytes)
        if(supplementalBytes != null) {
            val lines = strictUtf8(supplementalBytes).removePrefix("\uFEFF").lineSequence().toList().let { if(it.lastOrNull()=="") it.dropLast(1) else it }
            require(lines.firstOrNull()=="geonameid\tasciiname\trussian_name") { "Invalid supplemental header: $supplementalPath:1" }
            val manualIds=hashSetOf<Long>()
            lines.drop(1).forEachIndexed { index,row ->
                val line=(index+2).toLong();val f=row.split('\t')
                require(f.size==3) { "Invalid supplemental fields at $supplementalPath:$line" }
                val id=requireNotNull(f[0].toLongOrNull()?.takeIf { it in 1 until 1_000_000_000_000L }) { "Invalid supplemental ID at $supplementalPath:$line" }
                require(manualIds.add(id)) { "Duplicate supplemental ID $id at $supplementalPath:$line" }
                if (exclusions.skip(id, "ru.supplemental")) return@forEachIndexed
                val city=requireNotNull(cities[id]) { "Unknown/rejected supplemental city $id at $supplementalPath:$line" }
                require(f[1]==city.asciiName) { "Supplemental asciiname mismatch for $id at $supplementalPath:$line" }
                val nameId=MANUAL_ID_BASE+id
                require(seenNameIds.add(nameId)) { "Supplemental nameId collision $nameId" }
                val tracked=RussianNameDecision(nameId,id,supplementalPath.toString(),line,"manual_supplement",f[2]).also(decisions::add)
                val fields=listOf(nameId.toString(),id.toString(),profile.language.code,f[2],"","","","","","")
                val audit=report.priorityAudit.name(fields,supplementalPath.fileName.toString(),line)
                val parsed=parseName(f[2],profile)
                if(parsed==null) {
                    val (reason,detail)=invalidRussianName(f[2],profile)
                    tracked.reason="$reason: $detail";audit?.reject(reason)
                    report.reject(reason,"source=$supplementalPath line=$line city=$id $detail")
                } else candidates.add(SourceName(nameId,id,f[2],parsed,false,false,language=profile.language.code,
                    sourceId=id,sourceLine=line,sourceKind="manual_supplement"))
            }
        }
        val names = candidates.groupBy { it.cityId }.toSortedMap().flatMap { (_, group) ->
            val sorted = group.sortedWith(compareBy<SourceName> { it.sourceKind == "manual_supplement" }.thenByDescending { it.preferred }.thenBy { it.short }.thenBy { it.id })
            val unique = sorted.distinctBy { it.parsed.key }
            report.count("names.duplicate_key", (sorted.size - unique.size).toLong())
            unique.mapIndexed { index, name -> name.copy(canonical = index == 0) }
        }.sortedBy { it.id }
        val populated = names.mapTo(hashSetOf()) { it.cityId }
        cities.keys.filter { it !in populated }.forEach { report.reject("cities.no_usable_${profile.language.code}", "id=$it") }
        report.priorityAudit.finish(candidates, names)
        if(modern) {
            val accepted=candidates.associateBy { it.id };val retained=names.associateBy { it.cityId to it.parsed.key }
            decisions.forEach { row -> accepted[row.nameId]?.let { candidate ->
                val name=retained.getValue(candidate.cityId to candidate.parsed.key)
                row.key=candidate.parsed.key;row.retainedId=name.id
                row.decision=if(name.id!=candidate.id) "merged" else if(name.canonical) "canonical" else "alias"
                row.reason=if(row.decision=="merged") "duplicate_normalized_key" else ""
            } }
            require(decisions.all { it.decision!="skipped" || it.reason.isNotEmpty() }) { "Unaccounted RU source row" }
            reportDirectory?.let { directory ->
                writeRussianDecisions(directory,decisions)
                Files.writeString(directory.resolve("excluded-ru-feature-cities.tsv"),"cityId\tsourceLine\tfeatureCode\treason\n"+rejectedTypes.joinToString("\n") { it.joinToString("\t") }+"\n")
                Files.writeString(directory.resolve("excluded-ru-no-name-cities.tsv"),"cityId\treason\n"+cities.keys.filter { it !in populated }.joinToString("\n") { "$it\tno_usable_ru_names" }+"\n")
                supplementalBytes?.let { Files.write(directory.resolve("supplemental-names.tsv"),it) }
            }
        }
        require(populated.isNotEmpty()) { "Empty catalog: no cities with usable ${profile.language.code} names" }
        return ImportedCatalog(cities.values.filter { it.id in populated }, names,
            mapOf("source_cities_sha256" to citiesHash, "source_names_sha256" to namesHash,
                "source_overrides_sha256" to (overrideBytes?.let(::digestHex) ?: "none")), overrideBytes)
    }

    private fun readOverrides(bytes: ByteArray?): Map<Long, OverrideName> {
        if (bytes == null) return emptyMap()
        val rows = strictUtf8(bytes).lineSequence().filter { it.isNotEmpty() }.toList()
        require(rows.firstOrNull() == "alternateNameId\tcityId\tdisplayName\treason") { "Invalid overrides header" }
        val result = linkedMapOf<Long, OverrideName>()
        rows.drop(1).forEach { row ->
            val f = row.split('\t')
            require(f.size == 4 && f[2].isNotBlank() && f[3].isNotBlank()) { "Invalid override row" }
            val id = f[0].toLong()
            val cityId = f[1].toLong()
            require(id > 0 && cityId > 0 && id !in result) { "Duplicate/invalid override ID" }
            result[id] = OverrideName(cityId, f[2], f[3])
        }
        return result
    }
}
