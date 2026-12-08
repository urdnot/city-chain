package com.cosmicpickle.citychain.catalog

import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection

/** Explicit full-catalog checks, run with :catalog-tool:catalogSanityTest. */
class CitiesDbHumanSanityCheckTest {
    @Test fun difficulty1() = printExtremes(1)
    @Test fun difficulty2() = printExtremes(2)
    @Test fun difficulty3() = printExtremes(3)

    private data class CityRow(val id: Long, val name: String, val country: String, val rank: Double, val difficulty: Int)

    private fun printExtremes(difficulty: Int) {
        val path = Path.of(System.getProperty("catalogDb",
            "app/src/main/assets/catalog/cities-ru.sqlite")).toAbsolutePath().normalize()
        val context = "difficulty=$difficulty, database=$path"
        assertTrue("$context: файл не найден. Подготовьте каталог или укажите -PcatalogDb=<path>.", Files.isRegularFile(path))
        val sha256 = fileHash(path)
        try {
            CatalogDatabase.connect(path, readOnly = true).use { connection ->
                val version = connection.prepareStatement("SELECT value FROM catalog_metadata WHERE key='catalog_version'").use { statement ->
                    statement.executeQuery().use { rows ->
                        check(rows.next()) { "Отсутствует catalog_version" }
                        rows.getString(1).also { check(!it.isNullOrBlank()) { "Пустая catalog_version" } }
                    }
                }
                val available = connection.prepareStatement("SELECT COUNT(*) FROM city_names WHERE language='ru' AND isCanonical=1 AND difficulty=?").use { statement ->
                    statement.setInt(1, difficulty)
                    statement.executeQuery().use { rows -> rows.next(); rows.getLong(1) }
                }
                assertTrue("$context: требуется не менее 50 canonical ru-городов, доступно $available.", available >= 50)
                val highest = select(connection, difficulty, descending = true)
                val lowest = select(connection, difficulty, descending = false)
                verify(highest, difficulty, descending = true, context)
                verify(lowest, difficulty, descending = false, context)
                // Print only after both samples pass; failures never look like successful short lists.
                println(buildString {
                    appendLine("База: $path")
                    appendLine("SHA-256=$sha256")
                    appendLine("catalog_version=$version; language=ru; difficulty=$difficulty")
                    appendSample("50 наибольших familiarityRank (DESC, cityId ASC)", highest)
                    appendSample("50 наименьших familiarityRank (ASC, cityId ASC)", lowest)
                })
            }
        } catch (e: Exception) {
            throw AssertionError("$context: не удалось прочитать пригодный каталог: ${e.message}", e)
        }
    }

    private fun select(connection: Connection, difficulty: Int, descending: Boolean): List<CityRow> {
        val direction = if (descending) "DESC" else "ASC"
        return connection.prepareStatement("""
            SELECT c.id AS cityId, n.displayName, c.countryCode, n.familiarityRank, n.difficulty
            FROM city_names n JOIN cities c ON c.id=n.cityId
            WHERE n.language='ru' AND n.isCanonical=1 AND n.difficulty=?
            ORDER BY n.familiarityRank $direction, c.id ASC LIMIT 50
        """.trimIndent()).use { statement ->
            statement.setInt(1, difficulty)
            statement.executeQuery().use { rows ->
                buildList {
                    while (rows.next()) {
                        val rank = rows.getDouble("familiarityRank")
                        check(!rows.wasNull()) { "NULL familiarityRank у cityId=${rows.getLong("cityId")}" }
                        add(CityRow(rows.getLong("cityId"), requireNotNull(rows.getString("displayName")),
                            requireNotNull(rows.getString("countryCode")), rank, rows.getInt("difficulty")))
                    }
                }
            }
        }
    }

    private fun verify(rows: List<CityRow>, difficulty: Int, descending: Boolean, context: String) {
        assertEquals("$context: размер выборки", 50, rows.size)
        assertEquals("$context: повторные cityId", rows.size, rows.map { it.id }.toSet().size)
        rows.forEach { city ->
            assertEquals("$context: уровень cityId=${city.id}", difficulty, city.difficulty)
            assertTrue("$context: недопустимый F у cityId=${city.id}", city.rank.isFinite() && city.rank in 0.0..1.0)
            assertTrue("$context: пустое имя/страна или неверный ID", city.name.isNotBlank() && city.country.isNotBlank() && city.id > 0)
        }
        rows.zipWithNext().forEach { (a, b) ->
            val ordered = if (a.rank == b.rank) a.id < b.id else if (descending) a.rank > b.rank else a.rank < b.rank
            assertTrue("$context: нарушен порядок между cityId=${a.id} и ${b.id}", ordered)
        }
    }

    private fun StringBuilder.appendSample(title: String, rows: List<CityRow>) {
        appendLine(); appendLine(title)
        appendLine("№\tcityId\tdisplayName\tcountryCode\tfamiliarityRank")
        rows.forEachIndexed { index, city ->
            appendLine("${index + 1}\t${city.id}\t${escape(city.name)}\t${escape(city.country)}\t${city.rank}")
        }
    }

    private fun escape(value: String) = value.replace("\\", "\\\\").replace("\t", "\\t").replace("\r", "\\r").replace("\n", "\\n")
}
