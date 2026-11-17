package com.example.citygame.benchmark

import com.example.citygame.domain.model.*
import java.nio.file.Files
import java.nio.file.Path
import java.security.DigestInputStream
import java.security.MessageDigest
import java.sql.DriverManager

data class BenchmarkCity(val city: City, val difficulty: Int)
data class Catalog(val version: String, val cities: List<BenchmarkCity>, val nameCount: Int)

fun fileHash(path: Path): String {
    val digest = MessageDigest.getInstance("SHA-256")
    DigestInputStream(Files.newInputStream(path), digest).use { it.transferTo(java.io.OutputStream.nullOutputStream()) }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

/** Benchmark-only mapping; the source catalog and all production APIs stay unchanged. */
fun loadCatalog(path: Path): Catalog {
    require(Files.isRegularFile(path)) { "SQLite file not found: $path. Prepare the catalog or use --db." }
    return DriverManager.getConnection("jdbc:sqlite:${path.toRealPath().toUri()}?mode=ro").use { connection ->
        connection.autoCommit = false
        try {
            val metadata = connection.createStatement().use { s -> s.executeQuery("SELECT key,value FROM catalog_metadata").use { r ->
                buildMap { while (r.next()) put(r.getString(1), r.getString(2)) }
            } }
            require(metadata["schema_version"] in setOf("1","2") && !metadata["catalog_version"].isNullOrBlank()) { "Incompatible catalog metadata" }
            require(metadata["algorithm_version"] in setOf("fr-v3", "fr-v4-pplc-bonus")) { "Unsupported ranking algorithm" }
            data class Source(val id: Long, val country: String, val latitude: Double, val longitude: Double, val population: Long)
            if(metadata["schema_version"]=="2") {
                val expected="CREATE TABLE country_names (countryCode TEXT NOT NULL, languageCode TEXT NOT NULL, name TEXT NOT NULL, PRIMARY KEY (countryCode, languageCode))"
                fun normalized(sql:String)=sql.lowercase(java.util.Locale.ROOT).replace(Regex("\\s+"),"")
                connection.createStatement().use { s ->
                    s.executeQuery("SELECT sql FROM sqlite_master WHERE name='country_names'").use { r ->
                        require(r.next() && normalized(r.getString(1))==normalized(expected)) { "Invalid country_names schema" }
                    }
                    s.executeQuery("SELECT COUNT(*) FROM country_names WHERE languageCode!='ru' OR trim(name)='' OR countryCode NOT IN (SELECT countryCode FROM cities)").use { r ->
                        require(r.next() && r.getLong(1)==0L) { "Invalid country translation" }
                    }
                }
                require(metadata["country_import_policy_version"]=="country-names-v1" &&
                    listOf("source_country_info_sha256","country_names_source_sha256").all { metadata[it]?.matches(Regex("[0-9a-f]{64}"))==true }) { "Invalid country provenance" }
            }
            data class Name(val display: String, val canonical: Boolean, val difficulty: Int)
            val sources = connection.createStatement().use { s -> s.executeQuery("SELECT * FROM cities ORDER BY id").use { r ->
                buildMap { while (r.next()) {
                    val id = r.getLong("id")
                    require(id > 0 && id !in this) { "Invalid/duplicate city ID: $id" }
                    put(id, Source(id, requireNotNull(r.getString("countryCode")), r.getDouble("latitude"), r.getDouble("longitude"), r.getLong("population")))
                } }
            } }
            val names = mutableMapOf<Long, MutableList<Name>>()
            connection.createStatement().use { s -> s.executeQuery("SELECT cityId,displayName,isCanonical,difficulty FROM city_names WHERE language='ru' ORDER BY cityId,nameId").use { r ->
                while (r.next()) {
                    val id = r.getLong("cityId")
                    require(id in sources) { "Orphan name for $id" }
                    val canonical = r.getInt("isCanonical")
                    val difficulty = r.getInt("difficulty")
                    require(canonical in 0..1 && difficulty in 1..4) { "Invalid name attributes for $id" }
                    names.getOrPut(id) { mutableListOf() }.add(Name(requireNotNull(r.getString("displayName")), canonical == 1, difficulty))
                }
            } }
            val cities = names.toSortedMap().map { (id, values) ->
                val canonical = values.singleOrNull { it.canonical } ?: error("Expected one canonical ru name for $id")
                require(values.all { it.difficulty == canonical.difficulty }) { "Alias difficulty differs for $id" }
                val source = sources.getValue(id)
                BenchmarkCity(City(id.toString(), mapOf(GameLanguage.Russian to CityNames(canonical.display,
                    values.filterNot { it.canonical }.map { it.display })), source.country,
                    population=source.population, location=GeoPoint(source.latitude,source.longitude)),canonical.difficulty)
            }
            require(cities.isNotEmpty()) { "Empty Russian catalog" }
            connection.commit()
            Catalog(metadata.getValue("catalog_version"),cities,names.values.sumOf { it.size })
        } catch (e: Exception) { connection.rollback(); throw IllegalArgumentException("Cannot read catalog $path: ${e.message}",e) }
    }
}
