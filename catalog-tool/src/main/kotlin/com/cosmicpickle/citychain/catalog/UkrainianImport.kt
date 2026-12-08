package com.cosmicpickle.citychain.catalog

import com.cosmicpickle.citychain.domain.language.GameLanguageProfiles
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection
import java.time.LocalDate

const val UK_IMPORT_POLICY_VERSION = "uk-ru-baseline-tsv-v1"
private const val UK_GEONAMES_BASE = 4_000_000_000_000L

internal fun ukrainianTranslationId(cityId: Long, key: String): Long {
    val bytes = java.security.MessageDigest.getInstance("SHA-256")
        .digest("uk-tsv-v1\n$cityId\n$key".toByteArray(Charsets.UTF_8))
    return (1L shl 62) + (ByteBuffer.wrap(bytes).long and ((1L shl 62) - 1))
}

internal data class RussianReference(val cityId: Long, val id: Long, val display: String, val canonical: Boolean)
internal data class UkrainianCandidate(val name: SourceName, val ruCanonical: Boolean = false)
internal data class UkrainianImportResult(val imported: ImportedCatalog, val countries: CountrySelection,
    val decisions: List<List<String>>, val coverage: List<List<String>>, val provenance: Map<String,String>)

/** Imports only the fixed RU view. Nothing in this importer translates text or changes review_status. */
internal class UkrainianImporter(private val asOf: LocalDate) {
    fun load(baseline: Connection, citiesFile: Path, alternateNames: Path, countryInfo: Path, translations: Path,
        overridesPath: Path? = null, exclusions: CityExclusions = CityExclusions.load()): UkrainianImportResult {
        val overrides = linkedMapOf<Long,OverrideName>()
        val overridesHash = overridesPath?.let { path -> readSource(path) { line,f ->
            if(line==1L) require(f==listOf("alternateNameId","cityId","displayName","reason")) { "Invalid UK overrides header" }
            else {
                require(f.size==4 && f[2].isNotBlank() && f[3].isNotBlank()) { "Invalid UK override at $line" }
                val id=f[0].toLong();val city=f[1].toLong()
                require(id>0 && city>0 && overrides.putIfAbsent(id,OverrideName(city,f[2],f[3]))==null) { "Duplicate/invalid UK override" }
            }
        }.also { require(Files.size(path)>0) { "Empty UK overrides" } } } ?: "none"
        overrides.entries.removeIf { exclusions.skip(it.value.cityId, "uk.overrides") }
        val seenOverrides=hashSetOf<Long>()
        val cities = linkedMapOf<Long,SourceCity>()
        baseline.createStatement().use { s -> s.executeQuery("SELECT * FROM cities WHERE id IN (SELECT cityId FROM city_names WHERE language='ru') ORDER BY id").use { r ->
            while(r.next()) cities[r.getLong("id")] = SourceCity(r.getLong("id"),r.getString("countryCode"),r.getString("featureCode"),r.getDouble("latitude"),r.getDouble("longitude"),r.getLong("population"))
        } }
        require(cities.isNotEmpty()) { "Missing RU baseline" }
        val references = hashMapOf<Long,RussianReference>()
        baseline.createStatement().use { s -> s.executeQuery("SELECT * FROM city_names WHERE language='ru'").use { r ->
            while(r.next()) references[r.getLong("nameId")] = RussianReference(r.getLong("cityId"),r.getLong("nameId"),r.getString("displayName"),r.getInt("isCanonical")==1)
        } }
        val direct = hashMapOf<Long,MutableList<UkrainianCandidate>>()
        val rawCities = hashSetOf<Long>()
        val decisions = mutableListOf<List<String>>()
        fun decision(city: Long, source: String, sourceId: Long, display: String, result: String, key: String = "") {
            decisions.add(listOf(city.toString(),source,sourceId.toString(),display,key,result))
        }
        val countries = CountryImport(countryInfo,asOf,"uk")
        val seen = hashSetOf<Long>()
        val namesHash = readSource(alternateNames) { line,f ->
            require(f.size==10) { "Invalid alternateNames structure at $line" }
            countries.accept(line,f)
            if(f[2]!="uk") return@readSource
            val city = f[1].toLongOrNull() ?: error("Invalid UK city ID at $line")
            val attributes = cities[city] ?: return@readSource
            rawCities.add(city)
            val id = f[0].toLongOrNull()?.takeIf { it in 1 until 1_000_000_000_000L } ?: error("Invalid UK name ID at $line")
            require(seen.add(id)) { "Duplicate UK alternateNameId $id" }
            val correction=overrides[id]
            if(correction!=null) {
                require(correction.cityId==city) { "UK override city mismatch: $id" }
                seenOverrides.add(id)
            }
            val display=correction?.display ?: f[3]
            val parsed = parseName(display,GameLanguageProfiles.ukrainian)
            val reason = when {
                f.subList(4,8).any { it !in setOf("","0","1") } -> "invalid_flags"
                f[7]=="1" -> "historic"
                f[6]=="1" && !isPriorityCity(attributes.featureCode) -> "colloquial"
                !isPriorityCity(attributes.featureCode) && (f[8].isNotEmpty() || f[9].isNotEmpty()) -> "dated"
                parsed==null -> "invalid_name_or_no_playable_letter"
                else -> null
            }
            if(reason!=null) decision(city,"geonames",id,f[3],reason)
            else {
                if(correction!=null) decision(city,"geonames",id,f[3],"override:${correction.reason}",parsed!!.key)
                direct.getOrPut(city) { mutableListOf() }.add(UkrainianCandidate(SourceName(UK_GEONAMES_BASE+id,city,display,parsed!!,
                    f[4]=="1",f[5]=="1",language="uk",sourceId=id,sourceLanguage="uk",sourceLine=line)))
            }
        }
        require(seenOverrides==overrides.keys) { "Unknown/outside-baseline UK overrides" }
        val fallback = hashMapOf<Long,MutableList<UkrainianCandidate>>()
        val translationHash = readSource(translations) { line,fields ->
            if(line==1L) {
                require(fields.mapIndexed { index,value -> if(index==0) value.removePrefix("\uFEFF") else value } ==
                    listOf("geonameid","ru_name_id","ru_display_name","uk_display_name","review_status")) { "Invalid UK translations header" }
                return@readSource
            }
            require(fields.size==5) { "Invalid UK TSV structure at $line" }
            val city = fields[0].toLongOrNull()?.takeIf { it>0 } ?: error("Invalid UK TSV city at $line")
            val id = fields[1].toLongOrNull()?.takeIf { it>0 } ?: error("Invalid UK TSV RU ID at $line")
            if (exclusions.skip(city, "uk.translations")) {
                decision(city,"tsv",id,fields[3],"excluded_city")
                return@readSource
            }
            val reference = references[id]
            require(city in cities && reference?.cityId==city && reference.display==fields[2]) { "UK TSV baseline mismatch at $line" }
            // Status is intentionally not an admission criterion, including empty and arbitrary values.
            if(city in direct) { decision(city,"tsv",id,fields[3],"direct_source_wins"); return@readSource }
            val parsed = parseName(fields[3],GameLanguageProfiles.ukrainian)
            if(parsed==null) { decision(city,"tsv",id,fields[3],"invalid_name_or_no_playable_letter"); return@readSource }
            fallback.getOrPut(city) { mutableListOf() }.add(UkrainianCandidate(SourceName(ukrainianTranslationId(city,parsed.key),city,fields[3],parsed,
                false,false,language="uk",sourceId=id,sourceLanguage="ru",sourceLine=line,sourceKind="translation"),reference.canonical))
        }
        require(Files.size(translations)>0) { "Empty UK TSV" }
        val selected = mutableListOf<SourceName>()
        val coverage = mutableListOf<List<String>>()
        cities.values.forEach { city ->
            val source = if(city.id in direct) "geonames" else "tsv"
            val candidates = if(source=="geonames") direct.getValue(city.id).sortedWith(
                compareByDescending<UkrainianCandidate> { it.name.preferred }.thenBy { it.name.short }.thenBy { it.name.sourceId })
            else fallback[city.id].orEmpty().sortedWith(compareByDescending<UkrainianCandidate> { it.ruCanonical }
                .thenBy { it.name.sourceId }.thenBy { it.name.parsed.key }.thenBy { it.name.display })
            val keys = hashSetOf<String>()
            val winners = candidates.filter { c ->
                val retained = keys.add(c.name.parsed.key)
                decision(city.id,source,c.name.sourceId,c.name.display,if(retained) "retained" else "duplicate_key",c.name.parsed.key)
                retained
            }
            selected.addAll(winners.mapIndexed { i,c -> c.name.copy(canonical=i==0) })
            coverage.add(listOf(city.id.toString(),city.featureCode,city.population.toString(),(city.id in rawCities).toString(),
                source, winners.size.toString(),if(winners.isEmpty()) "no_usable_name" else "included"))
        }
        require(selected.map { it.id }.distinct().size==selected.size) { "UK name ID collision" }
        val selectedIds = selected.map { it.cityId }.toSet()
        val provenance = mapOf("source_cities_sha256" to fileHash(citiesFile), "source_names_sha256" to namesHash,
            "source_translations_sha256" to translationHash,"review_status_policy" to "informational-any-v1",
            "source_overrides_sha256" to overridesHash)
        return UkrainianImportResult(ImportedCatalog(cities.values.filter { it.id in selectedIds },selected,provenance,null),
            countries.finish(cities.values.filter { it.id in selectedIds }.map { it.country }.toSet(),namesHash),decisions,coverage,provenance)
    }
}

internal fun writeUkrainianTsv(path: Path, header: List<String>, rows: List<List<String>>) {
    Files.newBufferedWriter(path,Charsets.UTF_8).use { w ->
        w.appendLine(header.joinToString("\t"))
        rows.forEach { row -> w.appendLine(row.joinToString("\t") { it.replace("\t","\\t").replace("\r","\\r").replace("\n","\\n").replace("\u0000","\\0") }) }
    }
}
