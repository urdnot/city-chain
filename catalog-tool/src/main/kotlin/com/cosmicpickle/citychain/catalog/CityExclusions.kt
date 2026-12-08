package com.cosmicpickle.citychain.catalog

import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection

/** One immutable input snapshot and its per-build audit counters. */
class CityExclusions private constructor(bytes: ByteArray, private val reasons: Map<Long, String>) {
    val metadata = mapOf(
        "city_exclusions_sha256" to digestHex(bytes),
        "city_exclusions_count" to reasons.size.toString()
    )
    private val skipped = sortedMapOf<String, MutableMap<Long, Int>>()

    fun skip(id: Long, source: String): Boolean {
        if (id !in reasons) return false
        skipped.getOrPut(source) { mutableMapOf() }.merge(id, 1, Int::plus)
        return true
    }

    fun checkBaseline(connection: Connection, previous: Map<String, String>) {
        require(metadata.all { (key, value) -> previous[key] == value }) {
            "City exclusions differ or are missing. Rebuild the input catalog."
        }
        checkAbsent(connection)
    }

    private fun checkAbsent(connection: Connection) {
        connection.createStatement().use { statement ->
            statement.executeQuery("SELECT id FROM cities UNION ALL SELECT cityId FROM city_names").use { rows ->
                while (rows.next()) {
                    val id = rows.getLong(1)
                    require(id !in reasons) { "Excluded city $id in catalog. Rebuild the input catalog." }
                }
            }
        }
    }

    fun verifyAndReport(connection: Connection, directory: Path) {
        checkBaseline(connection, CatalogDatabase.metadata(connection))
        Files.newBufferedWriter(directory.resolve("city-exclusions-report.tsv")).use { out ->
            out.appendLine((listOf("geonameId", "reason") + skipped.keys).joinToString("\t"))
            for ((id, reason) in reasons) {
                out.appendLine((listOf(id, reason) + skipped.values.map { it[id] ?: 0 }).joinToString("\t"))
            }
        }
    }

    companion object {
        val defaultPath: Path = Path.of("catalog-tool/city-exclusions.tsv")

        fun load(path: Path = defaultPath): CityExclusions {
            val bytes = Files.readAllBytes(path)
            val input = ByteBuffer.wrap(bytes)
            val text = try {
                Charsets.UTF_8.newDecoder().decode(input).toString().removePrefix("\uFEFF")
            } catch (error: java.nio.charset.CharacterCodingException) {
                val line = 1 + (0 until input.position()).count { bytes[it] == 10.toByte() }
                throw IllegalArgumentException("$path:$line: invalid UTF-8", error)
            }
            val lines = text.lines().let { if (it.last().isEmpty()) it.dropLast(1) else it }
            require(lines.firstOrNull() == "geonameId\treason") { "$path:1: expected geonameId and reason" }
            val entries = sortedMapOf<Long, String>()
            for (index in 1 until lines.size) {
                val fields = lines[index].split('\t')
                val at = "$path:" + (index + 1)
                require(fields.size == 2 && fields[1].isNotBlank()) { "$at: expected ID and nonblank reason" }
                val id = requireNotNull(fields[0].takeIf { value -> value.all { it in '0'..'9' } }?.toLongOrNull()?.takeIf { it > 0 }) { "$at: invalid GeoNames ID" }
                require(entries.put(id, fields[1]) == null) { "$at: duplicate GeoNames ID $id" }
            }
            return CityExclusions(bytes, entries)
        }
    }
}
