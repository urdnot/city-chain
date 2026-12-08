package com.cosmicpickle.citychain.data.catalog

import android.database.sqlite.SQLiteDatabase
import android.os.CancellationSignal
import com.cosmicpickle.citychain.domain.catalog.*
import com.cosmicpickle.citychain.diagnostics.profiledUse
import com.cosmicpickle.citychain.data.catalog.CatalogCompatibility.query

/** Full qualification of the bundled reference; never packaged in the application runtime. */
internal object CatalogQualification {
    /** Semantic derivatives are qualified before delivery, not recalculated while loading rows. */
    fun validateStoredNames(db: SQLiteDatabase, manifest: CatalogManifest, signal: CancellationSignal?) {
        checkWorker()
        check(db.isReadOnly) { "Catalog must be read-only" }
        val profiles = PublishedCatalog.read(manifest.metadata).associate { descriptor ->
            descriptor.language.code to com.cosmicpickle.citychain.domain.language.GameLanguageProfiles.production.require(
                descriptor.language, descriptor.rulesVersion, descriptor.normalizationVersion)
        }
        cancelling(signal) {
            query(db, "SELECT language,displayName,normalizedKey,firstLetter,lastLetter,lastStart,lastEnd FROM city_names ORDER BY nameId", signal).use { rows ->
                while (rows.moveToNext()) {
                    checkCancellation(signal)
                    validateStoredName(requireNotNull(profiles[rows.getString(0)]), rows.getString(1), rows.getString(2),
                        rows.getString(3), rows.getString(4), rows.getInt(5), rows.getInt(6))
                }
            }
        }
    }

    // Producer v2 DDL; installation copies a new release, never migrates the live read-only file.
    val ddl = listOf(
        """CREATE TABLE cities (id INTEGER PRIMARY KEY, countryCode TEXT NOT NULL, featureCode TEXT NOT NULL,
            latitude REAL NOT NULL CHECK(latitude BETWEEN -90 AND 90), longitude REAL NOT NULL CHECK(longitude BETWEEN -180 AND 180),
            population INTEGER NOT NULL DEFAULT 5000 CHECK(population > 0))""",
        """CREATE TABLE city_names (nameId INTEGER PRIMARY KEY, cityId INTEGER NOT NULL REFERENCES cities(id), language TEXT NOT NULL,
            displayName TEXT NOT NULL, normalizedKey TEXT NOT NULL, firstLetter TEXT NOT NULL, lastLetter TEXT NOT NULL,
            lastStart INTEGER NOT NULL CHECK(lastStart >= 0), lastEnd INTEGER NOT NULL CHECK(lastEnd > lastStart),
            isCanonical INTEGER NOT NULL DEFAULT 0 CHECK(isCanonical IN (0,1)), difficulty INTEGER NOT NULL CHECK(difficulty BETWEEN 1 AND 3),
            familiarityRank REAL NOT NULL CHECK(familiarityRank BETWEEN 0 AND 1))""",
        "CREATE TABLE catalog_metadata (key TEXT PRIMARY KEY, value TEXT NOT NULL)",
        "CREATE INDEX idx_city_names_lookup ON city_names(language, normalizedKey)",
        "CREATE INDEX idx_city_names_ai ON city_names(language, firstLetter, difficulty, familiarityRank) WHERE isCanonical = 1",
        "CREATE UNIQUE INDEX idx_city_names_canonical ON city_names(cityId, language) WHERE isCanonical = 1",
        "CREATE UNIQUE INDEX idx_city_names_unique ON city_names(cityId, language, normalizedKey)",
        "CREATE TABLE country_names (countryCode TEXT NOT NULL, languageCode TEXT NOT NULL, name TEXT NOT NULL, PRIMARY KEY (countryCode, languageCode))",
    )

    fun validate(db: SQLiteDatabase, manifest: CatalogManifest, signal: CancellationSignal?,
        profiles: com.cosmicpickle.citychain.domain.language.GameLanguageRegistry = com.cosmicpickle.citychain.domain.language.GameLanguageProfiles.production) {
        checkWorker()
        check(db.isReadOnly) { "Catalog must be read-only" }
        cancelling(signal) {
            fun scalar(sql: String): String = query(db, sql, signal).profiledUse("validation.sql", sql) {
                check(it.moveToFirst()) { "No result for $sql" }
                it.getString(0).also { checkCancellation(signal) }
            }
            fun zero(sql: String) = require(scalar(sql) == "0") { "Catalog inconsistency: $sql" }
            val metadata = query(db, "SELECT key,value FROM catalog_metadata", signal).use { rows ->
                buildMap { while (rows.moveToNext()) { checkCancellation(signal); put(rows.getString(0), rows.getString(1)) } }
            }
            require(metadata == manifest.metadata) { "Catalog metadata differs from manifest" }
            val descriptors = PublishedCatalog.read(metadata, profiles)
            descriptors.forEach { descriptor ->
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
            query(db, "PRAGMA integrity_check", signal).profiledUse("validation.integrity_check") { rows ->
                require(rows.moveToFirst() && rows.getString(0) == "ok" && !rows.moveToNext()) { "SQLite integrity_check failed" }
            }
            query(db, "PRAGMA foreign_key_check", signal).profiledUse("validation.foreign_key_check") { require(!it.moveToFirst()) { "Foreign key violation" } }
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
            for (level in 1..3) require(scalar("SELECT COUNT(*) FROM city_names WHERE isCanonical=1 AND difficulty=$level").toInt() == manifest.difficultyCounts[level - 1])
            zero("""SELECT COUNT(*) FROM cities c WHERE NOT EXISTS
                (SELECT 1 FROM city_names n WHERE n.cityId=c.id AND n.isCanonical=1)""")
            zero("""SELECT COUNT(*) FROM (SELECT cityId,language FROM city_names GROUP BY cityId,language
                HAVING SUM(isCanonical)!=1 OR MIN(difficulty)!=MAX(difficulty) OR MIN(familiarityRank)!=MAX(familiarityRank))""")
            zero("""SELECT COUNT(*) FROM (SELECT cityId,language,normalizedKey FROM city_names GROUP BY cityId,language,normalizedKey HAVING COUNT(*)>1)""")
            for (descriptor in descriptors) {
                val code = descriptor.language.code
                val expected = CatalogLanguages.counts(metadata,descriptor.language)
                fun count(where: String) = scalar("SELECT COUNT(*) FROM city_names WHERE language='$code' $where").toLong()
                require(count("") == expected.names && count("AND isCanonical=1") == expected.canonical &&
                    count("AND isCanonical=0") == expected.aliases)
                require(scalar("SELECT COUNT(*) FROM country_names WHERE languageCode='$code'").toLong() == expected.countryNames)
                for (level in 1..3) require(count("AND isCanonical=1 AND difficulty=$level") == expected.difficulty[level-1])
            }
            checkCancellation(signal)
        }
    }
}
