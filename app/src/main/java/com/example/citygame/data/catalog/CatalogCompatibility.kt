package com.example.citygame.data.catalog

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.os.CancellationSignal
import android.os.Looper
import android.os.OperationCanceledException
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.CancellationException
import com.example.citygame.domain.catalog.*
import com.example.citygame.domain.model.GameLanguage

internal fun checkWorker() = check(Looper.myLooper() != Looper.getMainLooper()) {
    "Catalog access requires a worker thread"
}

internal fun checkCancellation(signal: CancellationSignal?) {
    if (signal?.isCanceled == true || Thread.currentThread().isInterrupted) throw CancellationException("Catalog read cancelled")
}

internal inline fun <T> cancelling(signal: CancellationSignal?, block: () -> T): T {
    checkCancellation(signal)
    try { return block() } catch (cancelled: OperationCanceledException) {
        throw CancellationException("Catalog read cancelled").apply { initCause(cancelled) }
    }
}

internal fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 255) }
internal fun digest(text: String) = hex(MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)))

internal fun fileHash(file: File, signal: CancellationSignal?): String = file.inputStream().buffered().use { input ->
    val hash = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    while (true) {
        checkCancellation(signal)
        val count = input.read(buffer)
        if (count < 0) break
        hash.update(buffer, 0, count)
    }
    checkCancellation(signal)
    hex(hash.digest())
}

internal data class CatalogManifest(
    val sha256: String,
    val sizeBytes: Long,
    val metadata: Map<String, String>,
    val cities: Int,
    val names: Int,
    val aliases: Int,
    val difficultyCounts: List<Int>,
    val countryCodes: Int = 0,
    val countryNames: Int = 0,
    val canonical: Int = cities,
) {
    val descriptors get() = CatalogLanguages.read(metadata)
    val format2 get() = metadata["format_version"] == "2"
    init {
        require(sha256.matches(Regex("[0-9a-f]{64}")))
        require(sizeBytes > 0 && cities > 0 && names == canonical + aliases && aliases >= 0)
        require(difficultyCounts.size == 4 && difficultyCounts.all { it >= 0 } && difficultyCounts.sum() == canonical)
        require(countryCodes >= 0 && countryNames >= 0)
        if (format2) validateCatalogCounts(cities.toLong(),names.toLong(),canonical.toLong(),aliases.toLong(),countryNames.toLong(),
            descriptors.map { CatalogLanguages.counts(metadata,it.language) })
        else require(canonical == cities && countryNames <= countryCodes)
    }

    fun checkFile(file: File, signal: CancellationSignal?) {
        checkWorker()
        require(file.length() == sizeBytes && fileHash(file, signal) == sha256) { "Catalog checksum/size mismatch" }
    }

    companion object {
        fun read(context: Context): CatalogManifest {
            checkWorker()
            val json = context.assets.open("catalog/catalog-manifest.json").bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
            return parse(json)
        }

        internal fun parse(json: JSONObject): CatalogManifest {
            require(json.getString("file") == "cities-ru.sqlite")
            val format2 = json.has("format_version")
            if (format2) require(json.getInt("format_version") == 2) else require(json.getString("language") == "ru")
            val metadata = json.getJSONObject("metadata")
            val counts = json.getJSONObject("counts")
            val values = Collections.unmodifiableMap(metadata.keys().asSequence().associateWith { metadata.getString(it) })
            require((values["format_version"] == "2") == format2)
            val descriptors = CatalogLanguages.read(values)
            if (format2) {
                val languages = json.getJSONObject("languages")
                require(languages.keys().asSequence().toSet() == descriptors.map { it.language.code }.toSet())
                for (descriptor in descriptors) {
                    val entry = languages.getJSONObject(descriptor.language.code)
                    val info = entry.getJSONObject("metadata")
                    require(descriptor.metadata.all { (key,value) -> info.getString(key) == value })
                    val scoped = CatalogLanguages.counts(values,descriptor.language)
                    val actual = entry.getJSONObject("counts")
                    require(actual.getLong("cities") == scoped.cities && actual.getLong("names") == scoped.names &&
                        actual.getLong("canonical") == scoped.canonical && actual.getLong("aliases") == scoped.aliases &&
                        actual.getLong("country_names") == scoped.countryNames)
                    require((1..4).map { entry.getJSONObject("difficulty_canonical").getLong(it.toString()) } == scoped.difficulty)
                }
            }
            return CatalogManifest(json.getString("sha256"), json.getLong("size_bytes"), values,
                counts.getInt("cities"), counts.getInt("names"), counts.getInt("aliases"),
                (1..4).map { json.getJSONObject("difficulty_canonical").getInt(it.toString()) }, counts.getInt("country_codes"),counts.getInt("country_names"), counts.getInt("canonical"))
        }
    }
}

internal object CatalogCompatibility {
    // Producer v2 DDL; installation copies a new release, never migrates the live read-only file.
    val ddl = listOf(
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
        "CREATE UNIQUE INDEX idx_city_names_unique ON city_names(cityId, language, normalizedKey)",
        "CREATE TABLE country_names (countryCode TEXT NOT NULL, languageCode TEXT NOT NULL, name TEXT NOT NULL, PRIMARY KEY (countryCode, languageCode))",
    )

    fun open(file: File): SQLiteDatabase = SQLiteDatabase.openDatabase(file.path, null,
        SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS)

    fun query(db: SQLiteDatabase, sql: String, signal: CancellationSignal?, args: Array<String> = emptyArray()): Cursor =
        cancelling(signal) { db.rawQuery(sql, args, signal) }

    fun validate(db: SQLiteDatabase, manifest: CatalogManifest, signal: CancellationSignal?) {
        checkWorker()
        check(db.isReadOnly) { "Catalog must be read-only" }
        cancelling(signal) {
            fun scalar(sql: String): String = query(db, sql, signal).use {
                check(it.moveToFirst()) { "No result for $sql" }
                it.getString(0).also { checkCancellation(signal) }
            }
            fun zero(sql: String) = require(scalar(sql) == "0") { "Catalog inconsistency: $sql" }
            val metadata = query(db, "SELECT key,value FROM catalog_metadata", signal).use { rows ->
                buildMap { while (rows.moveToNext()) { checkCancellation(signal); put(rows.getString(0), rows.getString(1)) } }
            }
            require(metadata == manifest.metadata) { "Catalog metadata differs from manifest" }
            val descriptors = CatalogLanguages.read(metadata)
            require(metadata["algorithm_version"] in setOf("fr-v3", "fr-v4-pplc-bonus")) { "Unsupported global ranking version" }
            descriptors.forEach { descriptor ->
                require(descriptor.metadata["algorithm_version"] in setOf("fr-v3", "fr-v4-pplc-bonus"))
                for (name in listOf("model", "centers")) require(digest(descriptor.metadata.getValue("${name}_config")) == descriptor.metadata["${name}_sha256"])
            }
            val required = listOf("catalog_version", "generator_version", "license", "attribution", "source_snapshot_date",
                "source_cities", "source_names", "source_cities_sha256", "source_names_sha256", "source_overrides_sha256",
                "model_sha256", "centers_sha256", "model_config", "centers_config")
            require(required.all { !metadata[it].isNullOrBlank() }) { "Missing provenance metadata" }
            require(metadata["country_import_policy_version"]=="country-names-v1" && !metadata["source_country_info"].isNullOrBlank()) { "Missing country policy/source" }
            for(key in listOf("source_country_info_sha256","country_names_source_sha256"))
                require(metadata[key]?.matches(Regex("[0-9a-f]{64}"))==true) { "Missing country source hash" }
            require(metadata["country_names_as_of"]?.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}"))==true) { "Missing country reference date" }
            for (name in listOf("model", "centers")) require(digest(metadata.getValue("${name}_config")) == metadata["${name}_sha256"]) {
                "Configuration hash mismatch: $name"
            }
            fun normalize(sql: String) = sql.lowercase(java.util.Locale.ROOT).replace(Regex("\\s+"), "")
            val actualDdl = query(db, "SELECT sql FROM sqlite_master WHERE name NOT LIKE 'sqlite_%'", signal).use { rows ->
                buildSet { while (rows.moveToNext()) { checkCancellation(signal); add(normalize(rows.getString(0))) } }
            }
            require(actualDdl == ddl.map(::normalize).toSet()) { "Incompatible catalog schema/indexes" }
            query(db, "PRAGMA integrity_check", signal).use { rows ->
                require(rows.moveToFirst() && rows.getString(0) == "ok" && !rows.moveToNext()) { "SQLite integrity_check failed" }
            }
            query(db, "PRAGMA foreign_key_check", signal).use { require(!it.moveToFirst()) { "Foreign key violation" } }
            require(scalar("SELECT COUNT(*) FROM cities").toInt() == manifest.cities)
            require(scalar("SELECT COUNT(*) FROM city_names").toInt() == manifest.names)
            require(scalar("SELECT COUNT(*) FROM city_names WHERE isCanonical=0").toInt() == manifest.aliases)
            require(scalar("SELECT COUNT(DISTINCT countryCode) FROM cities").toInt()==manifest.countryCodes)
            require(scalar("SELECT COUNT(*) FROM country_names").toInt()==manifest.countryNames)
            val codes = descriptors.joinToString(",") { "'${it.language.code}'" }
            zero("SELECT COUNT(*) FROM country_names WHERE languageCode NOT IN ($codes) OR countryCode NOT IN (SELECT countryCode FROM cities)")
            zero("SELECT COUNT(*) FROM city_names WHERE language NOT IN ($codes)")
            query(db,"SELECT name FROM country_names",signal).use { rows -> while(rows.moveToNext()) {
                val name=rows.getString(0)
                require(name.isNotBlank() && !name.any { Character.isISOControl(it) }) { "Invalid country name" }
            } }
            for (level in 1..4) require(scalar("SELECT COUNT(*) FROM city_names WHERE isCanonical=1 AND difficulty=$level").toInt() == manifest.difficultyCounts[level - 1])
            zero("""SELECT COUNT(*) FROM cities c WHERE NOT EXISTS
                (SELECT 1 FROM city_names n WHERE n.cityId=c.id AND n.isCanonical=1)""")
            zero("""SELECT COUNT(*) FROM (SELECT cityId,language FROM city_names GROUP BY cityId,language
                HAVING SUM(isCanonical)!=1 OR MIN(difficulty)!=MAX(difficulty) OR MIN(familiarityRank)!=MAX(familiarityRank))""")
            zero("""SELECT COUNT(*) FROM (SELECT cityId,language,normalizedKey FROM city_names GROUP BY cityId,language,normalizedKey HAVING COUNT(*)>1)""")
            if (manifest.format2) for (descriptor in descriptors) {
                val code = descriptor.language.code
                val expected = CatalogLanguages.counts(metadata,descriptor.language)
                fun count(where: String) = scalar("SELECT COUNT(*) FROM city_names WHERE language='$code' $where").toLong()
                require(count("") == expected.names && count("AND isCanonical=1") == expected.canonical &&
                    count("AND isCanonical=0") == expected.aliases)
                require(scalar("SELECT COUNT(*) FROM country_names WHERE languageCode='$code'").toLong() == expected.countryNames)
                for (level in 1..4) require(count("AND isCanonical=1 AND difficulty=$level") == expected.difficulty[level-1])
            }
            checkCancellation(signal)
        }
    }
}
