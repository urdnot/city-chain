package com.cosmicpickle.citychain.catalog

import com.cosmicpickle.citychain.domain.language.GameLanguageProfiles
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path

class EnglishFeatureTest {
    @get:Rule val temp = TemporaryFolder()
    private fun rows(db: Path, sql: String) = CatalogDatabase.connect(db, true).use { c -> c.createStatement().use { s ->
        s.executeQuery(sql).use { r -> buildList { while (r.next()) add((1..r.metaData.columnCount).map { r.getString(it) }) } }
    } }

    @Test fun featureAdmissionPrecedesPopulationNamesAndRankingWithLegacyCompatibility() {
        val root = temp.root.toPath()
        val base = Files.readString(Path.of("catalog-tool/model-en.properties"))
        val en = ModelSnapshot.fromBytes(base.replace("weight.status=0.35", "weight.status=0")
            .replace("weight.distance=0.20", "weight.distance=1").replace("weight.population=0.45", "weight.population=0")
            .replace("bonus.pplc=0.5", "bonus.pplc=0").toByteArray(),
            "language\tcenterId\tname\tlatitude\tlongitude\nen\ttest\tTest\t0\t0\n".toByteArray())
        val ru = ImportLanguageProfile(GameLanguageProfiles.russian,
            ModelSnapshot.load(Path.of("catalog-tool/model.properties"), Path.of("catalog-tool/cultural-centers.tsv")), null, COUNTRY_TEST_DATE)
        val english = ImportLanguageProfile(GameLanguageProfiles.english, en, null, COUNTRY_TEST_DATE, minPopulation = 15000)
        val codes = listOf("PPL", "PPLA", "PPLA2", "PPLA3", "PPLA4", "PPLA5", "PPLC", "PPLCD",
            "PPLX", "PPLH", "PPLQ", "PPLL", "PPLR", "PPLF", "PPLG", "PPLS", "PPLW", "STLMT", "ZZZ", "PPLCD", "PPL")
        val cities = Files.writeString(root.resolve("cities.tsv"), codes.mapIndexed { i, code -> MutableList(19) { "" }.also {
            val id = i + 1
            it[0] = "$id"; it[1] = "Original"; it[2] = if (id in listOf(10, 21)) "Bad 1" else "City " + ('A' + i)
            it[4] = if (id == 20) "80" else "0"; it[5] = "0"; it[7] = code
            it[8] = if (id == 9) "DE" else "RU"; it[14] = if (id in listOf(10, 20)) "5000" else "1000000"
        }.joinToString("\t") }.joinToString("\n"))
        fun n(id: Int, city: Int, lang: String, name: String) = listOf("$id", "$city", lang, name, "", "", "", "", "", "").joinToString("\t")
        val names = Files.writeString(root.resolve("names.tsv"), ((1..19).map { n(100 + it, it, "en", "Alias " + ('A' + it)) } + listOf(
            n(299, 2, "ru", "Москва"), n(300, 9, "ru", "Берлин"), n(400, 8000000, "ru", "Россия"), n(401, 8000000, "en", "Russia"),
            n(402, 8000001, "ru", "Германия"), n(403, 8000001, "en", "Germany")
        )).joinToString("\n"))
        val tool = MultilanguageCatalogTool()
        val db = tool.build(cities, names, countryFixture(root), listOf(ru, english), "features", root.resolve("features"))
        assertEquals((1..8).map { "$it" }, rows(db, "SELECT cityId FROM city_names WHERE language='en' AND isCanonical=1 ORDER BY cityId").flatten())
        assertEquals(16, rows(db, "SELECT * FROM city_names WHERE language='en'").size)
        // Both current import profiles reject PPLX; keep a separate admitted RU fixture.
        assertTrue(rows(db, "SELECT featureCode FROM cities WHERE id=9").isEmpty())
        assertTrue(rows(db, "SELECT displayName FROM city_names WHERE language='ru' AND cityId=9").isEmpty())
        assertEquals(listOf(listOf("Москва")), rows(db, "SELECT displayName FROM city_names WHERE language='ru' AND cityId=2"))
        assertEquals(listOf(listOf("RU")), rows(db, "SELECT countryCode FROM country_names WHERE languageCode='en'"))
        assertEquals(listOf(listOf("RU")), rows(db, "SELECT countryCode FROM country_names WHERE languageCode='ru'"))
        CatalogDatabase.connect(db, true).use { c -> CatalogDatabase.verifyModel(c, en.model, "en") }
        val exclusions = Files.readAllLines(db.parent.resolve("en/excluded-en-cities.tsv")).drop(1).map { it.split('\t') }.associateBy { it[0].toInt() }
        for (id in 9..19) {
            assertEquals("cities.unsupported_en_feature_code", exclusions.getValue(id)[7])
            assertEquals("", exclusions.getValue(id)[6]) // No ranking was fabricated for rejected features.
            assertEquals(codes[id - 1], exclusions.getValue(id)[8])
        }
        assertEquals("cities.below_min_population", exclusions.getValue(20)[7])
        assertEquals("no_usable_en_names", exclusions.getValue(21)[7])
        assertTrue(Files.readString(db.parent.resolve("en/quality-report.json")).contains("\"cities.feature_allowed\": 10"))
        assertTrue(Files.readString(db.parent.resolve("en/quality-report.json")).contains("\"source.raw_en_cities\": 19"))
        assertFalse(Files.readString(db.parent.resolve("en/en-name-provenance.tsv")).contains("\t9\t"))
        assertFalse(Files.readString(db.parent.resolve("en/priority-city-exclusions.tsv")).contains("pending"))
        val meta = CatalogDatabase.connect(db, true).use(CatalogDatabase::validate)
        assertEquals(EN_FEATURE_POLICY_VERSION, meta["language.en.feature_policy_version"])
        for ((key, value) in listOf("language.en.feature_policy_version" to "unknown", "language.en.allowed_feature_codes" to "PPL,PPLX"))
            CatalogDatabase.connect(db).use { c ->
                CatalogDatabase.putMetadata(c, mapOf(key to value))
                assertThrows(IllegalArgumentException::class.java) { CatalogDatabase.validate(c) }
                CatalogDatabase.putMetadata(c, mapOf(key to meta.getValue(key)))
            }
        for (key in listOf("language.en.feature_policy_version", "language.en.allowed_feature_codes")) CatalogDatabase.connect(db).use { c ->
            c.prepareStatement("DELETE FROM catalog_metadata WHERE key=?").use { it.setString(1, key); it.executeUpdate() }
            assertThrows(IllegalArgumentException::class.java) { CatalogDatabase.validate(c) }
            CatalogDatabase.putMetadata(c, mapOf(key to meta.getValue(key)))
        }
        for ((id, copy) in listOf("repack" to tool.repack(db, "repack", root.resolve("repack")),
            "recalc" to tool.recalculate(db, listOf(english), "recalc", root.resolve("recalc")))) {
            val after = CatalogDatabase.connect(copy, true).use(CatalogDatabase::validate)
            assertEquals(id, after["catalog_version"])
            for (key in listOf("language.en.feature_policy_version", "language.en.allowed_feature_codes")) assertEquals(meta[key], after[key])
            assertEquals(rows(db, "SELECT * FROM city_names ORDER BY nameId"), rows(copy, "SELECT * FROM city_names ORDER BY nameId"))
        }
        CatalogDatabase.connect(db).use { c ->
            c.createStatement().use { it.executeUpdate("UPDATE cities SET featureCode='PPLX' WHERE id=1") }
            assertThrows(IllegalArgumentException::class.java) { CatalogDatabase.validate(c) }
            c.createStatement().use { it.executeUpdate("DELETE FROM catalog_metadata WHERE key IN ('language.en.feature_policy_version','language.en.allowed_feature_codes')") }
            CatalogDatabase.validate(c) // Same rank under the controlled distance-only model; old feature semantics remain valid.
        }
        for ((id, copy) in listOf("legacy-repack" to tool.repack(db, "legacy-repack", root.resolve("legacy-repack")),
            "legacy-recalc" to tool.recalculate(db, listOf(english), "legacy-recalc", root.resolve("legacy-recalc")))) {
            val after = CatalogDatabase.connect(copy, true).use(CatalogDatabase::validate)
            assertEquals(id, after["catalog_version"])
            assertNull(after["language.en.feature_policy_version"]); assertNull(after["language.en.allowed_feature_codes"])
        }
    }
}
