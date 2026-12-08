package com.cosmicpickle.citychain.catalog

import com.cosmicpickle.citychain.catalog.compat.OfflineCatalogLanguages

import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection

/** DDL is unchanged; only the envelope and language-scoped provenance change. */
object CatalogPackage {
    fun languageCounts(c: Connection, code: String): Map<String, Any> {
        require(code.matches(Regex("[a-z]{2}")))
        fun count(where: String) = CatalogDatabase.count(c, "SELECT COUNT(*) FROM city_names WHERE language='$code' $where")
        val canonical = count("AND isCanonical=1")
        return linkedMapOf("cities" to canonical, "names" to count(""), "canonical" to canonical,
            "aliases" to count("AND isCanonical=0"), "country_names" to CatalogDatabase.count(c,
                "SELECT COUNT(*) FROM country_names WHERE languageCode='$code'"))
    }

    fun finish(c: Connection, directory: Path) {
        val metadata = CatalogDatabase.metadata(c)
        val descriptors = OfflineCatalogLanguages.read(metadata)
        val countsMetadata = buildMap {
            descriptors.forEach { descriptor ->
                val code = descriptor.language.code
                languageCounts(c, code).forEach { (key, value) -> put("language.$code.count.$key", value.toString()) }
                for (i in 1..3) put("language.$code.count.difficulty.$i", CatalogDatabase.count(c,
                    "SELECT COUNT(*) FROM city_names WHERE language='$code' AND isCanonical=1 AND difficulty=$i").toString())
            }
        }
        CatalogDatabase.putMetadata(c, countsMetadata)
        writeManifest(c, directory)
    }

    fun writeManifest(c: Connection, directory: Path) {
        val metadata = CatalogDatabase.metadata(c)
        val file = directory.resolve(CatalogTool.DB_NAME)
        val languageData = OfflineCatalogLanguages.read(metadata).associate { descriptor ->
            val code = descriptor.language.code
            code to mapOf("metadata" to descriptor.metadata, "counts" to languageCounts(c, code),
                "difficulty_canonical" to (1..3).associate { it.toString() to CatalogDatabase.count(c,
                    "SELECT COUNT(*) FROM city_names WHERE language='$code' AND isCanonical=1 AND difficulty=$it") })
        }
        val counts = linkedMapOf<String, Any>()
        for (table in listOf("cities", "city_names", "country_names")) counts[when(table) {
            "city_names" -> "names"; else -> table
        }] = CatalogDatabase.count(c, "SELECT COUNT(*) FROM $table")
        counts["canonical"] = CatalogDatabase.count(c,"SELECT COUNT(*) FROM city_names WHERE isCanonical=1")
        counts["aliases"] = CatalogDatabase.count(c,"SELECT COUNT(*) FROM city_names WHERE isCanonical=0")
        counts["country_codes"] = countryCodes(c).size
        val manifest = mapOf("format_version" to 3, "file" to CatalogTool.DB_NAME,
            "sha256" to fileHash(file), "size_bytes" to Files.size(file), "metadata" to metadata.toSortedMap(),
            "counts" to counts, "languages" to languageData,
            "difficulty_canonical" to (1..3).associate { it.toString() to CatalogDatabase.count(c,
                "SELECT COUNT(*) FROM city_names WHERE isCanonical=1 AND difficulty=$it") })
        Files.writeString(directory.resolve("catalog-manifest.json"), json(manifest) + "\n")
    }
}
