package com.example.citygame.catalog

import java.nio.file.Path
import java.sql.Connection
import java.sql.DriverManager

const val SCHEMA_VERSION = "2"
const val GENERATOR_VERSION = "catalog-tool-4"
const val LANGUAGE_VERSION = "russian-stage2-v1"
const val LEGACY_ALGORITHM_VERSION = "fr-v3"
const val ALGORITHM_VERSION = "fr-v4-pplc-bonus"
val SUPPORTED_ALGORITHM_VERSIONS = setOf(LEGACY_ALGORITHM_VERSION, ALGORITHM_VERSION)

object CatalogDatabase {
    private val schema = listOf(
        """CREATE TABLE cities (id INTEGER PRIMARY KEY, countryCode TEXT NOT NULL, featureCode TEXT NOT NULL,
            latitude REAL NOT NULL CHECK(latitude BETWEEN -90 AND 90), longitude REAL NOT NULL CHECK(longitude BETWEEN -180 AND 180),
            population INTEGER NOT NULL DEFAULT 5000 CHECK(population > 0))""",
        """CREATE TABLE city_names (nameId INTEGER PRIMARY KEY, cityId INTEGER NOT NULL REFERENCES cities(id), language TEXT NOT NULL,
            displayName TEXT NOT NULL, normalizedKey TEXT NOT NULL, firstLetter TEXT NOT NULL, lastLetter TEXT NOT NULL,
            lastStart INTEGER NOT NULL CHECK(lastStart >= 0), lastEnd INTEGER NOT NULL CHECK(lastEnd > lastStart),
            isCanonical INTEGER NOT NULL DEFAULT 0 CHECK(isCanonical IN (0,1)), difficulty INTEGER NOT NULL CHECK(difficulty BETWEEN 1 AND 4),
            familiarityRank REAL NOT NULL CHECK(familiarityRank BETWEEN 0 AND 1))""",
        "CREATE TABLE catalog_metadata (key TEXT PRIMARY KEY, value TEXT NOT NULL)",
        "CREATE INDEX idx_city_names_lookup ON city_names(language, normalizedKey)",
        "CREATE INDEX idx_city_names_ai ON city_names(language, firstLetter, difficulty, familiarityRank) WHERE isCanonical = 1",
        "CREATE UNIQUE INDEX idx_city_names_canonical ON city_names(cityId, language) WHERE isCanonical = 1",
        "CREATE UNIQUE INDEX idx_city_names_unique ON city_names(cityId, language, normalizedKey)"
    )

    fun connect(path: Path, readOnly: Boolean = false): Connection {
        val url = if (readOnly) "jdbc:sqlite:${path.toRealPath().toUri()}?mode=ro" else "jdbc:sqlite:${path.toAbsolutePath()}"
        return DriverManager.getConnection(url).also { connection ->
            connection.createStatement().use { it.execute("PRAGMA foreign_keys=ON") }
        }
    }

    fun create(connection: Connection, version: String = SCHEMA_VERSION) {
        schema.forEach { sql -> connection.createStatement().use { it.execute(sql) } }
        if(version=="2") connection.createStatement().use { it.execute(COUNTRY_DDL) }
    }

    fun write(connection: Connection, imported: ImportedCatalog, model: RankingModel, metadata: Map<String, String>) {
        transaction(connection) {
            connection.prepareStatement("INSERT INTO cities VALUES (?,?,?,?,?,?)").use { statement ->
                imported.cities.forEach { c ->
                    statement.setLong(1, c.id); statement.setString(2, c.country); statement.setString(3, c.featureCode)
                    statement.setDouble(4, c.latitude); statement.setDouble(5, c.longitude); statement.setLong(6, c.population)
                    statement.addBatch()
                }
                statement.executeBatch()
            }
            val ranks = imported.cities.associate { it.id to model.calculate(it) }
            connection.prepareStatement("INSERT INTO city_names VALUES (?,?,?,?,?,?,?,?,?,?,?,?)").use { statement ->
                imported.names.forEach { n ->
                    val ranking = ranks.getValue(n.cityId)
                    statement.setLong(1, n.id); statement.setLong(2, n.cityId); statement.setString(3, "ru")
                    statement.setString(4, n.display); statement.setString(5, n.parsed.key); statement.setString(6, n.parsed.first)
                    statement.setString(7, n.parsed.last); statement.setInt(8, n.parsed.start); statement.setInt(9, n.parsed.end)
                    statement.setInt(10, if (n.canonical) 1 else 0); statement.setInt(11, ranking.difficulty)
                    statement.setDouble(12, ranking.rank)
                    statement.addBatch()
                }
                statement.executeBatch()
            }
            putMetadata(connection, metadata)
        }
    }

    fun metadata(connection: Connection): Map<String, String> = connection.createStatement().use { statement ->
        statement.executeQuery("SELECT key,value FROM catalog_metadata ORDER BY key").use { rows ->
            buildMap { while (rows.next()) put(rows.getString(1), rows.getString(2)) }
        }
    }

    fun putMetadata(connection: Connection, values: Map<String, String>) {
        connection.prepareStatement("INSERT OR REPLACE INTO catalog_metadata(key,value) VALUES (?,?)").use { statement ->
            values.toSortedMap().forEach { (key, value) -> statement.setString(1, key); statement.setString(2, value); statement.addBatch() }
            statement.executeBatch()
        }
    }

    fun recalculate(connection: Connection, model: RankingModel, metadata: Map<String, String>, afterUpdate: () -> Unit = {}) {
        transaction(connection) {
            val cities = connection.createStatement().use { statement ->
                statement.executeQuery("SELECT DISTINCT c.*,n.language FROM cities c JOIN city_names n ON n.cityId=c.id ORDER BY c.id,n.language").use { rows ->
                    buildList { while (rows.next()) add(SourceCity(rows.getLong("id"), rows.getString("countryCode"), rows.getString("featureCode"),
                        rows.getDouble("latitude"), rows.getDouble("longitude"), rows.getLong("population")) to rows.getString("language")) }
                }
            }
            connection.prepareStatement("UPDATE city_names SET familiarityRank=?,difficulty=? WHERE cityId=? AND language=?").use { statement ->
                cities.forEach { (city, language) ->
                    val ranking = model.calculate(city, language)
                    statement.setDouble(1, ranking.rank); statement.setInt(2, ranking.difficulty)
                    statement.setLong(3, city.id); statement.setString(4, language)
                    check(statement.executeUpdate() > 0)
                    afterUpdate()
                }
            }
            putMetadata(connection, metadata)
        }
    }

    fun validate(connection: Connection): Map<String, String> {
        val meta = metadata(connection)
        val version=meta["schema_version"]
        require(version in setOf("1","2")) { "Incompatible schema_version" }
        require(meta["normalization_version"] == LANGUAGE_VERSION && meta["letter_rules_version"] == LANGUAGE_VERSION) { "Incompatible language rules" }
        val required = setOf("catalog_version", "generator_version", "algorithm_version", "model_sha256", "centers_sha256", "source_cities_sha256",
            "source_names_sha256", "source_overrides_sha256", "source_snapshot_date", "source_cities", "source_names", "license", "attribution")
        require(required.all { !meta[it].isNullOrBlank() }) { "Missing provenance metadata" }
        val actualSchema = connection.createStatement().use { statement ->
            statement.executeQuery("SELECT sql FROM sqlite_master WHERE name NOT LIKE 'sqlite_%' ORDER BY name").use { rows ->
                buildList { while (rows.next()) add(normalizeSql(rows.getString(1))) }.toSet()
            }
        }
        val expected=if(version=="2") schema+COUNTRY_DDL else schema
        require(actualSchema == expected.map(::normalizeSql).toSet()) { "Incompatible catalog schema/indexes" }
        if(version=="2") validateCountries(connection,meta)
        check(singleString(connection, "PRAGMA integrity_check") == "ok") { "SQLite integrity_check failed" }
        connection.createStatement().use { statement -> statement.executeQuery("PRAGMA foreign_key_check").use { require(!it.next()) { "Foreign key violation" } } }
        require(count(connection, "SELECT COUNT(*) FROM cities") > 0) { "Empty catalog" }
        require(count(connection, """SELECT COUNT(*) FROM cities c WHERE
            (SELECT COUNT(*) FROM city_names n WHERE n.cityId=c.id AND n.isCanonical=1 AND n.language='ru') != 1""") == 0L) { "Missing/duplicate canonical name" }
        require(count(connection, """SELECT COUNT(*) FROM (SELECT cityId,language FROM city_names GROUP BY cityId,language
            HAVING SUM(isCanonical) != 1 OR MIN(familiarityRank) != MAX(familiarityRank) OR MIN(difficulty) != MAX(difficulty))""") == 0L) { "Inconsistent canonical/alias ranks" }
        require(count(connection, "SELECT COUNT(*) FROM (SELECT cityId,language,normalizedKey FROM city_names GROUP BY cityId,language,normalizedKey HAVING COUNT(*)>1)") == 0L) { "Duplicate name key" }
        connection.createStatement().use { statement ->
            statement.executeQuery("SELECT * FROM cities").use { rows -> while (rows.next()) {
                require(rows.getLong("id") > 0 && rows.getString("countryCode").matches(Regex("[A-Z]{2}")) && rows.getString("featureCode").isNotBlank() &&
                    validCoordinates(rows.getDouble("latitude"), rows.getDouble("longitude")) && rows.getLong("population") > 0) { "Invalid city ${rows.getLong("id")}" }
            } }
            statement.executeQuery("SELECT * FROM city_names").use { rows -> while (rows.next()) {
                val id = rows.getLong("nameId")
                val parsed = parseName(rows.getString("displayName")) ?: error("Invalid display name $id")
                require(id > 0 && rows.getString("language") == "ru" && rows.getString("normalizedKey") == parsed.key &&
                    rows.getString("firstLetter") == parsed.first && rows.getString("lastLetter") == parsed.last &&
                    rows.getInt("lastStart") == parsed.start && rows.getInt("lastEnd") == parsed.end) { "Invalid name/letters/range $id" }
                val rank = rows.getDouble("familiarityRank")
                require(!rows.wasNull() && rank.isFinite() && rank in 0.0..1.0 && rows.getInt("difficulty") in 1..4 && rows.getInt("isCanonical") in 0..1) { "Invalid rank/difficulty $id" }
            } }
        }
        val snapshot = ModelSnapshot.fromBytes(meta.getValue("model_config").toByteArray(Charsets.UTF_8),
            meta.getValue("centers_config").toByteArray(Charsets.UTF_8), meta.getValue("algorithm_version"))
        require(digestHex(snapshot.modelBytes) == meta["model_sha256"] && digestHex(snapshot.centerBytes) == meta["centers_sha256"]) { "Configuration hash mismatch" }
        verifyModel(connection, snapshot.model)
        return meta
    }

    fun verifyModel(connection: Connection, model: RankingModel) {
        connection.createStatement().use { statement -> statement.executeQuery("SELECT c.*,n.language,n.familiarityRank,n.difficulty FROM cities c JOIN city_names n ON n.cityId=c.id").use { rows ->
            while (rows.next()) {
                val expected = model.calculate(SourceCity(rows.getLong("id"), rows.getString("countryCode"), rows.getString("featureCode"), rows.getDouble("latitude"), rows.getDouble("longitude"), rows.getLong("population")), rows.getString("language"))
                require(rows.getDouble("familiarityRank") == expected.rank && rows.getInt("difficulty") == expected.difficulty) { "Incorrect model result for ${rows.getLong("id")}" }
            }
        } }
    }

    fun count(connection: Connection, sql: String): Long = connection.createStatement().use { statement -> statement.executeQuery(sql).use { it.next(); it.getLong(1) } }
    private fun singleString(connection: Connection, sql: String): String = connection.createStatement().use { statement -> statement.executeQuery(sql).use { it.next(); it.getString(1) } }
    private fun normalizeSql(sql: String) = sql.replace(Regex("\\s+"), "").lowercase()
    fun <T> transaction(connection: Connection, action: () -> T): T {
        connection.autoCommit = false
        try { val result = action(); connection.commit(); return result }
        catch (e: Exception) { connection.rollback(); throw e }
        finally { connection.autoCommit = true }
    }
}
