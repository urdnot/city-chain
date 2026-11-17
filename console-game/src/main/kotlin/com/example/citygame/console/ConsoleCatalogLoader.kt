package com.example.citygame.console

import com.example.citygame.domain.ai.KotlinRandomSource
import com.example.citygame.domain.ai.RandomSource
import com.example.citygame.domain.catalog.*
import com.example.citygame.domain.engine.GameEngine
import com.example.citygame.domain.model.*
import com.example.citygame.domain.scoring.PlayerScoreCalculator
import com.example.citygame.domain.search.*
import java.nio.file.Files
import java.nio.file.Path
import java.sql.DriverManager
import java.sql.ResultSet
import java.util.Collections
import com.example.citygame.domain.language.*

class ConsoleCatalog internal constructor(cities: List<City>, indicators: Map<String, CityGameplayData>,
    val version: String, val rulesVersion: String, val profile: GameLanguageProfile = GameLanguageProfiles.russian) {
    val cities: List<City> = Collections.unmodifiableList(ArrayList(cities))
    val indicators: Map<String, CityGameplayData> = Collections.unmodifiableMap(LinkedHashMap(indicators))
    val playerLookup = InMemoryPlayerCitiesLookup(this.cities, version, profile.language, profile)
    val aiStore = InMemoryAICitiesStore(this.cities.map { AICandidate(it, this.indicators.getValue(it.id)) }, version, profile.language, profile)

    fun config(difficulty: Difficulty) = SessionConfig(profile.language, difficulty, rulesVersion, version, PlayerScoreCalculator.VERSION)
    fun newEngine(random: RandomSource = KotlinRandomSource()) = GameEngine(playerLookup, aiStore, aiStore, random, rulesVersion, languageProfile = profile)
}

object ConsoleCatalogLoader {
    fun load(path: Path, language: GameLanguage = GameLanguage.Russian,
        profiles: GameLanguageRegistry = GameLanguageProfiles.production): ConsoleCatalog {
        val absolute = path.toAbsolutePath().normalize()
        try {
            require(Files.isRegularFile(absolute) && Files.isReadable(absolute)) { "Файл базы не найден или недоступен" }
            return DriverManager.getConnection("jdbc:sqlite:${absolute.toRealPath().toUri()}?mode=ro").use { db ->
                db.autoCommit = false
                db.createStatement().use { statement ->
                    statement.executeQuery("PRAGMA integrity_check").use { rows ->
                        require(rows.next() && rows.getString(1) == "ok" && !rows.next()) { "SQLite integrity_check failed" }
                    }
                    statement.executeQuery("PRAGMA foreign_key_check").use { require(!it.next()) { "Foreign key violation" } }
                    val metadata = statement.executeQuery("SELECT key,value FROM catalog_metadata").use { rows ->
                        buildMap { while (rows.next()) {
                            val key = rows.text("key")
                            require(put(key, rows.text("value")) == null) { "Duplicate metadata $key" }
                        } }
                    }
                    require(metadata["schema_version"] in setOf("1","2"))
                    val descriptors = CatalogLanguages.read(if(metadata["schema_version"] == "1") metadata + ("schema_version" to "2") else metadata)
                    val descriptor = requireNotNull(descriptors.find { it.language == language }) { "Language not in catalog: ${language.code}" }
                    val profile = profiles.require(language,descriptor.rulesVersion,descriptor.normalizationVersion)
                    val languageCodes = descriptors.joinToString(",") { "'${it.language.code}'" }
                    val version = requireNotNull(metadata["catalog_version"]).also { require(it.isNotBlank()) }
            if(metadata["schema_version"]=="2") {
                val expected="CREATE TABLE country_names (countryCode TEXT NOT NULL, languageCode TEXT NOT NULL, name TEXT NOT NULL, PRIMARY KEY (countryCode, languageCode))"
                fun normalized(sql:String)=sql.lowercase(java.util.Locale.ROOT).replace(Regex("\\s+"),"")
                db.createStatement().use { s ->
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
                    data class Source(val country: String, val population: Long, val location: GeoPoint)
                    data class Name(val display: String, val key: String, val first: String, val last: String, val start: Int, val end: Int,
                        val canonical: Boolean, val difficulty: Int, val rank: Double)
                    val selectedCities = if (metadata["format_version"] == "2") "WHERE id IN (SELECT cityId FROM city_names WHERE language='${language.code}')" else ""
                    val countries = if(metadata["schema_version"] == "2") statement.executeQuery("SELECT countryCode,languageCode,name FROM country_names WHERE languageCode IN ('${language.code}','en')").use { rows ->
                        buildMap<String,MutableMap<String,String>> { while(rows.next()) getOrPut(rows.getString(1)){linkedMapOf()}[rows.getString(2)] = rows.getString(3) }
                    } else emptyMap()
                    val sources = statement.executeQuery("SELECT id,countryCode,featureCode,latitude,longitude,population FROM cities $selectedCities ORDER BY id").use { rows ->
                        buildMap { while (rows.next()) {
                            val id = rows.integer("id").also { require(it > 0) }.toString()
                            val country = rows.text("countryCode").also { require(it.matches(Regex("[A-Z]{2}"))) }
                            require(rows.text("featureCode").isNotBlank())
                            val population = rows.integer("population").also { require(it > 0) }
                            val point = GeoPoint(rows.number("latitude"), rows.number("longitude"))
                            require(put(id, Source(country, population, point)) == null) { "Duplicate city $id" }
                        } }
                    }
                    require(sources.isNotEmpty()) { "Пустой каталог" }
                    val names = LinkedHashMap<String, MutableList<Name>>()
                    val nameIds = HashSet<Long>()
                    statement.executeQuery("""SELECT nameId,cityId,language,displayName,normalizedKey,firstLetter,lastLetter,lastStart,lastEnd,
                        isCanonical,difficulty,familiarityRank FROM city_names WHERE language='${language.code}' ORDER BY cityId,nameId""").use { rows ->
                        while (rows.next()) {
                            val nameId = rows.integer("nameId")
                            require(nameId > 0 && nameIds.add(nameId)) { "Invalid/duplicate name ID" }
                            val id = rows.integer("cityId").toString()
                            require(id in sources) { "Orphan name $nameId" }
                            require(rows.text("language") == language.code) { "Unsupported name language" }
                            val canonical = rows.integer("isCanonical").also { require(it in 0L..1L) }
                            val difficulty = rows.integer("difficulty").also { require(it in 1L..4L) }.toInt()
                            val rank = rows.number("familiarityRank").also { require(it.isFinite() && it in 0.0..1.0) }
                            val start = rows.integer("lastStart").also { require(it in 0L..Int.MAX_VALUE.toLong()) }.toInt()
                            val end = rows.integer("lastEnd").also { require(it in 1L..Int.MAX_VALUE.toLong()) }.toInt()
                            names.getOrPut(id) { ArrayList() }.add(Name(rows.text("displayName"), rows.text("normalizedKey"), rows.text("firstLetter"),
                                rows.text("lastLetter"), start, end, canonical == 1L, difficulty, rank))
                        }
                    }
                    require(names.keys == sources.keys) { "Missing city names" }
                    val indicators = LinkedHashMap<String, CityGameplayData>()
                    val cities = sources.map { (id, source) ->
                        val entries = names.getValue(id)
                        val canonical = entries.singleOrNull { it.canonical } ?: error("Expected one canonical name for $id")
                        require(entries.map { it.key }.toSet().size == entries.size) { "Duplicate name key for $id" }
                        require(entries.all { it.difficulty == canonical.difficulty && it.rank == canonical.rank }) { "Alias indicators differ for $id" }
                        indicators[id] = CityGameplayData(id, language, canonical.difficulty, canonical.rank)
                        City(id, mapOf(language to CityNames(canonical.display, entries.filterNot { it.canonical }.map { it.display })),
                            countryCode = source.country, population = source.population, location = source.location, countryNames = countries[source.country].orEmpty())
                    }
                    val catalog = ConsoleCatalog(cities, indicators, version, descriptor.rulesVersion, profile)
                    if (metadata["format_version"] == "2") {
                        val counts = CatalogLanguages.counts(metadata,language)
                        require(cities.size.toLong() == counts.cities && names.values.sumOf { it.size }.toLong() == counts.names)
                    }
                    names.forEach { (id, entries) -> entries.forEach { stored ->
                        val prepared = requireNotNull(catalog.playerLookup.findName(id, stored.display))
                        require(prepared.normalizedKey == stored.key && prepared.firstSymbol.letter.toString() == stored.first &&
                            prepared.lastSymbol.letter.toString() == stored.last && prepared.lastSymbol.range == LetterRange(stored.start, stored.end)) {
                            "Invalid stored key/letters/range for $id"
                        }
                    } }
                    db.commit()
                    catalog
                }
            }
        } catch (failure: Exception) {
            throw IllegalArgumentException("Не удалось загрузить базу $absolute: ${failure.message ?: failure.javaClass.simpleName}", failure)
        }
    }
}

private fun ResultSet.text(column: String): String = getObject(column).let { value ->
    require(value is String) { "Expected non-null TEXT: $column" }; value
}
private fun ResultSet.integer(column: String): Long = getObject(column).let { value ->
    require(value is Int || value is Long) { "Expected non-null INTEGER: $column" }; (value as Number).toLong()
}
private fun ResultSet.number(column: String): Double = getObject(column).let { value ->
    require(value is Number) { "Expected non-null numeric value: $column" }; value.toDouble()
}
