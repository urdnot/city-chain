package com.example.citygame.benchmark

import com.example.citygame.domain.model.*
import java.nio.file.Files
import java.nio.file.Path
import java.security.DigestInputStream
import java.security.MessageDigest
import java.sql.DriverManager
import com.example.citygame.domain.catalog.CatalogLanguages
import com.example.citygame.domain.catalog.validateStoredName
import com.example.citygame.domain.language.*

data class BenchmarkCity(val city: City, val difficulty: Int, val familiarityRank: Double = 0.0)
data class Catalog(val version: String, val cities: List<BenchmarkCity>, val nameCount: Int, val profile: GameLanguageProfile = GameLanguageProfiles.russian)

fun fileHash(path: Path): String {
    val digest = MessageDigest.getInstance("SHA-256")
    DigestInputStream(Files.newInputStream(path), digest).use { it.transferTo(java.io.OutputStream.nullOutputStream()) }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

/** Benchmark-only mapping; the source catalog and all production APIs stay unchanged. */
@JvmOverloads
fun loadCatalog(path: Path, language: GameLanguage = GameLanguage.Russian,
    profiles: GameLanguageRegistry = GameLanguageProfiles.production): Catalog {
    require(Files.isRegularFile(path)) { "SQLite file not found: $path. Prepare the catalog or use --db." }
    return DriverManager.getConnection("jdbc:sqlite:${path.toRealPath().toUri()}?mode=ro").use { connection ->
        connection.autoCommit = false
        try {
            val metadata = connection.createStatement().use { s -> s.executeQuery("SELECT key,value FROM catalog_metadata").use { r ->
                buildMap { while (r.next()) put(r.getString(1), r.getString(2)) }
            } }
            require(metadata["schema_version"] in setOf("1","2") && !metadata["catalog_version"].isNullOrBlank()) { "Incompatible catalog metadata" }
            val descriptors = CatalogLanguages.read(if (metadata["schema_version"] == "1") metadata + ("schema_version" to "2") else metadata)
            val descriptor = requireNotNull(descriptors.find { it.language == language }) { "Language not in catalog: ${language.code}" }
            val storageProfile = profiles.require(language,descriptor.rulesVersion,descriptor.normalizationVersion)
            val profile = profiles.require(language)
            val languageCodes = descriptors.joinToString(",") { "'${it.language.code}'" }
            data class Source(val id: Long, val country: String, val latitude: Double, val longitude: Double, val population: Long)
            if(metadata["schema_version"]=="2") {
                val expected="CREATE TABLE country_names (countryCode TEXT NOT NULL, languageCode TEXT NOT NULL, name TEXT NOT NULL, PRIMARY KEY (countryCode, languageCode))"
                fun normalized(sql:String)=sql.lowercase(java.util.Locale.ROOT).replace(Regex("\\s+"),"")
                connection.createStatement().use { s ->
                    s.executeQuery("SELECT sql FROM sqlite_master WHERE name='country_names'").use { r ->
                        require(r.next() && normalized(r.getString(1))==normalized(expected)) { "Invalid country_names schema" }
                    }
                    s.executeQuery("SELECT COUNT(*) FROM country_names WHERE languageCode NOT IN ($languageCodes) OR trim(name)='' OR countryCode NOT IN (SELECT countryCode FROM cities)").use { r ->
                        require(r.next() && r.getLong(1)==0L) { "Invalid country translation" }
                    }
                }
                require(metadata["country_import_policy_version"]=="country-names-v1" &&
                    listOf("source_country_info_sha256","country_names_source_sha256").all { metadata[it]?.matches(Regex("[0-9a-f]{64}"))==true }) { "Invalid country provenance" }
            }
            data class Name(val display: String, val key: String, val canonical: Boolean, val difficulty: Int, val rank: Double)
            val countries = if(metadata["schema_version"] == "2") connection.createStatement().use { s -> s.executeQuery("SELECT countryCode,languageCode,name FROM country_names WHERE languageCode IN ('${language.code}','en')").use { r ->
                buildMap<String,MutableMap<String,String>> { while(r.next()) getOrPut(r.getString(1)){linkedMapOf()}[r.getString(2)] = r.getString(3) }
            } } else emptyMap()
            val sources = connection.createStatement().use { s -> s.executeQuery("SELECT * FROM cities ORDER BY id").use { r ->
                buildMap { while (r.next()) {
                    val id = r.getLong("id")
                    require(id > 0 && id !in this) { "Invalid/duplicate city ID: $id" }
                    put(id, Source(id, requireNotNull(r.getString("countryCode")), r.getDouble("latitude"), r.getDouble("longitude"), r.getLong("population")))
                } }
            } }
            val names = mutableMapOf<Long, MutableList<Name>>()
            connection.createStatement().use { s -> s.executeQuery("SELECT cityId,displayName,normalizedKey,firstLetter,lastLetter,lastStart,lastEnd,isCanonical,difficulty,familiarityRank FROM city_names WHERE language='${language.code}' ORDER BY cityId,nameId").use { r ->
                while (r.next()) {
                    val id = r.getLong("cityId")
                    require(id in sources) { "Orphan name for $id" }
                    val canonical = r.getInt("isCanonical")
                    val difficulty = r.getInt("difficulty")
                    require(canonical in 0..1 && difficulty in 1..4) { "Invalid name attributes for $id" }
                    val rank = r.getDouble("familiarityRank")
                    require(!r.wasNull() && rank.isFinite() && rank in 0.0..1.0)
                    val display = requireNotNull(r.getString("displayName"))
                    val key = requireNotNull(r.getString("normalizedKey"))
                    validateStoredName(storageProfile, display, key, r.getString("firstLetter"), r.getString("lastLetter"), r.getInt("lastStart"), r.getInt("lastEnd"))
                    names.getOrPut(id) { mutableListOf() }.add(Name(display, key, canonical == 1, difficulty, rank))
                }
            } }
            val cities = names.toSortedMap().map { (id, values) ->
                val canonical = values.singleOrNull { it.canonical } ?: error("Expected one canonical ru name for $id")
                require(values.all { it.difficulty == canonical.difficulty && it.rank == canonical.rank }) { "Alias indicators differ for $id" }
                require(values.map { it.key }.distinct().size == values.size) { "Duplicate stored name key for $id" }
                val source = sources.getValue(id)
                BenchmarkCity(City(id.toString(), mapOf(language to CityNames(canonical.display,
                    values.filterNot { it.canonical }.map { it.display })), source.country,
                    population=source.population, location=GeoPoint(source.latitude,source.longitude), countryNames=countries[source.country].orEmpty()),canonical.difficulty,canonical.rank)
            }
            require(cities.isNotEmpty()) { "Empty Russian catalog" }
            connection.commit()
            if (metadata["format_version"] == "2") {
                val counts = CatalogLanguages.counts(metadata,language)
                require(cities.size.toLong() == counts.cities && names.values.sumOf { it.size }.toLong() == counts.names)
            }
            Catalog(metadata.getValue("catalog_version"),cities,names.values.sumOf { it.size },profile)
        } catch (e: Exception) { connection.rollback(); throw IllegalArgumentException("Cannot read catalog $path: ${e.message}",e) }
    }
}
