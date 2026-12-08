package com.cosmicpickle.citychain.catalog

import com.cosmicpickle.citychain.domain.language.GameLanguageProfiles
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path

class EnglishImportTest {
    @get:Rule val temp = TemporaryFolder()
    private fun file(name: String, value: String) = Files.writeString(temp.root.toPath().resolve(name), value)
    private fun rows(db: Path, sql: String) = CatalogDatabase.connect(db, true).use { c -> c.createStatement().use { s ->
        s.executeQuery(sql).use { r -> buildList { while (r.next()) add((1..r.metaData.columnCount).map { r.getString(it) }) } }
    } }

    @Test fun mixedSourceAdmissionIdentityCanonicalProvenanceAndRussianIsolation() {
        val cities = file("cities.tsv", (1..7).joinToString("\n") { id -> MutableList(19) { "" }.also {
            it[0] = "$id"; it[1] = "Original $id"; it[2] = when (id) { 1 -> "Main"; 2 -> "Ascii fallback"; 3 -> "Area 1"; 4 -> "XXX"; 5 -> "Name ١"; 6 -> "Only 2"; else -> "New York" }
            it[4] = "55"; it[5] = "37"; it[7] = if (id == 2) "PPL" else "PPLC"; it[8] = if (id == 1) "RU" else "DE"; it[14] = "10000"
        }.joinToString("\t") })
        fun n(id: Int, city: Int, lang: String, text: String, preferred: String = "", colloquial: String = "", historic: String = "", from: String = "", to: String = "") =
            listOf("$id", "$city", lang, text, preferred, "", colloquial, historic, from, to).joinToString("\t")
        val names = file("names.tsv", listOf(
            n(900, 1, "en", "Máin", "1"), n(100, 1, "en", "Later", "1"), n(101, 1, "fr", "Autre"),
            n(102, 1, "ru", "Москва"), n(103, 1, "link", "https://example.com"), n(104, 1, "en", "Historic", historic = "1"),
            n(105, 1, "en", "Expired", to = "2025"), n(106, 1, "en", "Future", from = "2027"),
            n(107, 1, "en", "Invalid", from = "2026-99"), n(108, 1, "en", "Reversed", from = "2026-11-13", to = "2026-11-12"),
            n(109, 1, "en", "Current", from = "2026", to = "2026-11"), n(110, 1, "en", "Colloquial", colloquial = "1"),
            n(111, 2, "de", "Zweite"), n(112, 2, "de", "Colloquial", colloquial = "1"), n(113, 2, "en", "Old", to = "2025"),
            n(114, 3, "fr", "Secours"), n(115, 5, "en", "Valid", "1"), n(116, 6, "en", "Alias 2"), n(117, 7, "", "New-York"),
            n(200, 8000000, "ru", "Россия"), n(201, 8000000, "en", "Russia"),
            n(202, 8000001, "ru", "Германия"), n(203, 8000001, "en", "Germany")
        ).joinToString("\n"))
        val ru = ModelSnapshot.load(Path.of("catalog-tool/model.properties"), Path.of("catalog-tool/cultural-centers.tsv"))
        val en = ModelSnapshot.load(Path.of("catalog-tool/model-en.properties"), Path.of("catalog-tool/cultural-centers-en.tsv"))
        val profiles = listOf(ImportLanguageProfile(GameLanguageProfiles.russian, ru, null, COUNTRY_TEST_DATE),
            ImportLanguageProfile(GameLanguageProfiles.english, en, null, COUNTRY_TEST_DATE))
        val info = countryFixture(temp.root.toPath())
        fun build(suffix: String) = MultilanguageCatalogTool().build(cities, names, info, profiles, suffix, temp.root.toPath().resolve(suffix))
        val db = build("english-one")
        val again = build("english-two")
        assertEquals(rows(db, "SELECT * FROM city_names ORDER BY nameId"), rows(again, "SELECT * FROM city_names ORDER BY nameId"))
        assertEquals(listOf(listOf("1000000000001", "Main")), rows(db, "SELECT nameId,displayName FROM city_names WHERE language='en' AND cityId=1 AND isCanonical=1"))
        assertEquals(listOf(listOf("Secours")), rows(db, "SELECT displayName FROM city_names WHERE language='en' AND cityId=3"))
        assertEquals(listOf(listOf("Valid")), rows(db, "SELECT displayName FROM city_names WHERE language='en' AND cityId=5"))
        assertTrue(rows(db, "SELECT nameId FROM city_names WHERE language='en' AND cityId IN (4,6)").isEmpty())
        assertEquals(listOf(listOf("102", "Москва")), rows(db, "SELECT nameId,displayName FROM city_names WHERE language='ru'"))
        assertEquals(listOf(listOf("RU")), rows(db, "SELECT countryCode FROM country_names WHERE languageCode='ru'"))
        assertEquals(2, rows(db, "SELECT countryCode FROM country_names WHERE languageCode='en'").size)
        val provenance = Files.readString(db.parent.resolve("en/en-name-provenance.tsv"))
        for (reason in listOf("names.contains_digits", "names.historic", "names.future", "names.expired", "names.invalid_period", "names.service_record", "names.colloquial", "merged")) assertTrue(reason, provenance.contains(reason))
        assertTrue(provenance.contains("\tfr\tAutre\t"))
        val report = Files.readString(db.parent.resolve("en/quality-report.json"))
        assertTrue(report.contains("source.missing_en_cities"))
        assertTrue(Files.readString(db.parent.resolve("en/missing-en-source.tsv")).contains("7\tPPLC\tNew York\ttrue"))
        val fixtureDir = Files.createDirectories(Path.of("catalog-tool/build/test-fixtures/english"))
        Files.copy(db, fixtureDir.resolve("english-mixed.sqlite"), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        Files.copy(db.parent.resolve("catalog-manifest.json"), fixtureDir.resolve("catalog-manifest.json"), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        // Namespace bounds fail before publication, including an otherwise valid playable name.
        val bad = file("bad-cities.tsv", Files.readString(cities).replaceFirst("7\tOriginal", "1000000000000\tOriginal"))
        val destination = temp.root.toPath().resolve("bad")
        assertThrows(IllegalArgumentException::class.java) { MultilanguageCatalogTool().build(bad, names, info, profiles, "bad", destination) }
        assertFalse(Files.exists(destination))
    }
}
