package com.cosmicpickle.citychain.catalog

import com.cosmicpickle.citychain.domain.language.GameLanguageProfiles
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path

class EnglishPopulationTest {
    @get:Rule val temp = TemporaryFolder()
    private fun rows(db: Path, sql: String) = CatalogDatabase.connect(db, true).use { c -> c.createStatement().use { s ->
        s.executeQuery(sql).use { r -> buildList { while (r.next()) add((1..r.metaData.columnCount).map { r.getString(it) }) } }
    } }

    @Test fun populationExceptionsReportsValidationAndRecalculation() {
        val root = temp.root.toPath()
        val base = Files.readString(Path.of("catalog-tool/model-en.properties"))
        val en = ModelSnapshot.fromBytes(base.replace("weight.status=0.35", "weight.status=0")
            .replace("weight.distance=0.20", "weight.distance=1").replace("weight.population=0.45", "weight.population=0")
            .replace("bonus.pplc=0.5", "bonus.pplc=0").toByteArray(),
            "language\tcenterId\tname\tlatitude\tlongitude\nen\ttest\tTest\t0\t0\n".toByteArray())
        val ru = ImportLanguageProfile(GameLanguageProfiles.russian,
            ModelSnapshot.load(Path.of("catalog-tool/model.properties"), Path.of("catalog-tool/cultural-centers.tsv")), null, COUNTRY_TEST_DATE)
        val english = ImportLanguageProfile(GameLanguageProfiles.english, en, null, COUNTRY_TEST_DATE, minPopulation = 15000)
        val cities = Files.writeString(root.resolve("cities.tsv"), (1..11).joinToString("\n") { id -> MutableList(19) { "" }.also {
            it[0] = "$id"; it[1] = "Original"; it[2] = if (id == 9) "Area 1" else "City " + ('A' + id)
            it[4] = if (id in setOf(5, 6, 10)) "0" else "80"; it[5] = "0"
            it[7] = when (id) { 4, 6, 9 -> "PPLC"; 7, 10 -> "PPLA"; else -> "PPL" }
            it[8] = if (id == 8) "DE" else "RU"
            it[14] = when (id) { 1 -> "14999"; 2 -> "15000"; 3 -> "15001"; 8 -> "bad"; else -> "10000" }
        }.joinToString("\t") })
        fun n(id: Int, city: Int, lang: String, text: String) = listOf("$id", "$city", lang, text, "", "", "", "", "", "").joinToString("\t")
        val names = Files.writeString(root.resolve("names.tsv"), listOf(
            n(101, 1, "en", "Excluded alias"), n(102, 2, "en", "Included alias"), n(103, 4, "en", "Capital alias"),
            n(104, 5, "en", "Easy alias"), n(105, 6, "en", "Both alias"), n(106, 11, "ru", "Москва"),
            n(200, 8000000, "ru", "Россия"), n(201, 8000000, "en", "Russia"),
            n(202, 8000001, "ru", "Германия"), n(203, 8000001, "en", "Germany")
        ).joinToString("\n"))
        val tool = MultilanguageCatalogTool()
        val info = countryFixture(root)
        fun build(id: String, profile: ImportLanguageProfile) = tool.build(cities, names, info, listOf(ru, profile), id, root.resolve(id))
        val legacy = build("legacy", english.copy(minPopulation = 0))
        CatalogDatabase.connect(legacy).use { c ->
            c.createStatement().use { it.executeUpdate("DELETE FROM catalog_metadata WHERE key IN ('language.en.min_population','language.en.population_policy_version')") }
            CatalogDatabase.validate(c) // Legacy catalogs without either optional key remain readable.
        }
        val db = build("filtered", english)
        assertEquals(listOf("2", "3", "4", "5", "6", "10"), rows(db, "SELECT cityId FROM city_names WHERE language='en' AND isCanonical=1 ORDER BY cityId").flatten())
        assertEquals(rows(legacy, "SELECT * FROM city_names WHERE language='en' AND cityId IN (2,3,4,5,6,10) ORDER BY nameId"),
            rows(db, "SELECT * FROM city_names WHERE language='en' ORDER BY nameId"))
        for (query in listOf("SELECT * FROM city_names WHERE language='ru'", "SELECT * FROM country_names WHERE languageCode='ru'", "SELECT * FROM cities WHERE id=11"))
            assertEquals(rows(legacy, query), rows(db, query))
        assertEquals(listOf(listOf("RU")), rows(db, "SELECT countryCode FROM country_names WHERE languageCode='en'"))
        val retained = Files.readAllLines(db.parent.resolve("en/retained-below-population.tsv"))
        assertEquals(listOf("cityId\tpopulation\tdifficulty\tkeptByCapital\tkeptByEasy", "4\t10000\t3\ttrue\tfalse", "5\t10000\t1\tfalse\ttrue",
            "6\t10000\t1\ttrue\ttrue", "10\t10000\t1\tfalse\ttrue"), retained)
        val excluded = Files.readString(db.parent.resolve("en/excluded-en-cities.tsv"))
        assertTrue(excluded.contains("5000\t15000\t3\tcities.below_min_population"))
        assertTrue(excluded.contains("9\t9\tOriginal\tArea 1\t10000\t15000\t3\tno_usable_en_names"))
        val rawLegacy = Files.readAllLines(legacy.parent.resolve("en/missing-en-source.tsv")).drop(1).map { it.substringBeforeLast('\t') }
        assertEquals(rawLegacy, Files.readAllLines(db.parent.resolve("en/missing-en-source.tsv")).drop(1).map { it.substringBeforeLast('\t') })
        assertTrue(Files.readString(db.parent.resolve("en/priority-city-exclusions.tsv")).contains("cities.below_min_population"))
        val meta = CatalogDatabase.connect(db, true).use(CatalogDatabase::validate)
        assertEquals(EN_POPULATION_POLICY_VERSION, meta["language.en.population_policy_version"])
        for ((key, bad) in listOf("language.en.min_population" to "-1", "language.en.min_population" to "x",
            "language.en.min_population" to "999999999999999999999999", "language.en.population_policy_version" to "unknown")) {
            CatalogDatabase.connect(db).use { c ->
                CatalogDatabase.putMetadata(c, mapOf(key to bad))
                assertThrows(IllegalArgumentException::class.java) { CatalogDatabase.validate(c) }
                CatalogDatabase.putMetadata(c, mapOf(key to meta.getValue(key)))
            }
        }
        CatalogDatabase.connect(db).use { c ->
            c.createStatement().use { it.executeUpdate("DELETE FROM catalog_metadata WHERE key='language.en.min_population'") }
            assertThrows(IllegalArgumentException::class.java) { CatalogDatabase.validate(c) }
            CatalogDatabase.putMetadata(c, mapOf("language.en.min_population" to "15000"))
            // City 2 is non-capital, not easy: lowering its population must fail the complete predicate.
            c.createStatement().use { it.executeUpdate("UPDATE cities SET population=14999 WHERE id=2") }
            assertThrows(IllegalArgumentException::class.java) { CatalogDatabase.validate(c) }
            c.createStatement().use { it.executeUpdate("UPDATE cities SET population=15000 WHERE id=2") }
        }
        for ((id, result) in listOf("repack" to tool.repack(db, "repack", root.resolve("repack")),
            "same" to tool.recalculate(db, listOf(english), "same", root.resolve("same")),
            "ruonly" to tool.recalculate(db, listOf(ru), "ruonly", root.resolve("ruonly")))) {
            assertEquals(id, CatalogDatabase.connect(result, true).use { CatalogDatabase.validate(it)["catalog_version"] })
            assertEquals(rows(db, "SELECT * FROM city_names ORDER BY nameId"), rows(result, "SELECT * FROM city_names ORDER BY nameId"))
            assertEquals("15000", CatalogDatabase.connect(result, true).use { CatalogDatabase.metadata(it)["language.en.min_population"] })
        }
        for ((id, changed) in listOf("model" to ModelSnapshot.fromBytes((String(en.modelBytes) + "\n# changed\n").toByteArray(), en.centerBytes),
            "centers" to ModelSnapshot.fromBytes(en.modelBytes, String(en.centerBytes).replace("Test", "Changed").toByteArray()))) {
            val error = assertThrows(IllegalArgumentException::class.java) { tool.recalculate(db, listOf(english.copy(snapshot = changed)), id, root.resolve(id)) }
            assertTrue(error.message!!.contains("full rebuild")); assertFalse(Files.exists(root.resolve(id)))
        }
        for (value in listOf("-1", "invalid", "9223372036854775808")) assertThrows(IllegalArgumentException::class.java) { parseMinPopulation(value) }
        assertEquals(15000L, parseMinPopulation("15000"))
        assertThrows(IllegalArgumentException::class.java) { ru.copy(minPopulation = 1) }
        assertThrows(IllegalArgumentException::class.java) { english.copy(minPopulation = -1) }
    }
}
