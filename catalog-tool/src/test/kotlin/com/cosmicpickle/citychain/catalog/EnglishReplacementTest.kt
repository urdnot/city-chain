package com.cosmicpickle.citychain.catalog

import com.cosmicpickle.citychain.catalog.compat.OfflineLanguageProfiles

import com.cosmicpickle.citychain.domain.language.GameLanguageProfiles
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path

class EnglishReplacementTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun replacesOnlyEnglishAndRejectsIncompatibleInputsWithoutPublishing() {
        val root = temp.root.toPath()
        val cities = Files.writeString(root.resolve("cities.tsv"), (1..3).joinToString("\n") { id ->
            MutableList(19) { "" }.also {
                it[0] = "$id"; it[1] = "Original"; it[2] = listOf("Johns", "Other", "Bad 1")[id-1]
                it[4] = "55"; it[5] = "37"; it[7] = "PPL"; it[8] = "RU"; it[14] = "20000"
            }.joinToString("\t")
        })
        fun n(id: Int, city: Int, lang: String, text: String) = listOf("$id","$city",lang,text,"","","","","","").joinToString("\t")
        val names = Files.writeString(root.resolve("names.tsv"), listOf(n(100,1,"en","John’s"),
            n(101,1,"ru","Москва"),n(102,3,"ru","Тверь"), n(200,8000000,"ru","Россия"),n(201,8000000,"en","Russia")).joinToString("\n"))
        val ru = ImportLanguageProfile(OfflineLanguageProfiles.legacyRussian,
            ModelSnapshot.load(Path.of("catalog-tool/model.properties"),Path.of("catalog-tool/cultural-centers.tsv")),null,COUNTRY_TEST_DATE)
        val model = ModelSnapshot.load(Path.of("catalog-tool/model-en.properties"),Path.of("catalog-tool/cultural-centers-en.tsv"))
        val en = ImportLanguageProfile(GameLanguageProfiles.english,model,null,COUNTRY_TEST_DATE,minPopulation=15000)
        val oldEn = en.copy(game=OfflineLanguageProfiles.legacyEnglish)
        val tool = MultilanguageCatalogTool()
        val info = countryFixture(root)
        val baseline = tool.build(cities,names,info,listOf(ru,oldEn),"baseline",root.resolve("baseline"))
        val incoming = tool.build(cities,names,info,listOf(en),"incoming",root.resolve("incoming"))
        val before = fileHash(baseline); val enBefore = fileHash(incoming)
        val out = ByteArrayOutputStream()
        assertEquals(0, runCli(arrayOf("replace-english","--input",baseline.toString(),"--english-input",incoming.toString(),
            "--catalog-version","replaced","--output-dir",root.resolve("replaced").toString()),PrintStream(out),PrintStream(out)))
        val result = root.resolve("replaced").resolve(CatalogTool.DB_NAME)
        CatalogDatabase.connect(result,true).use { c ->
            val meta = CatalogDatabase.validate(c)
            assertEquals(OfflineLanguageProfiles.LEGACY_RUSSIAN_VERSION,meta["language.ru.normalization_version"])
            assertEquals(GameLanguageProfiles.ENGLISH_VERSION,meta["language.en.normalization_version"])
            assertEquals(3L,CatalogDatabase.count(c,"SELECT COUNT(*) FROM cities"))
            assertEquals(2L,CatalogDatabase.count(c,"SELECT COUNT(*) FROM city_names WHERE language='ru'"))
            assertEquals(2L,CatalogDatabase.count(c,"SELECT COUNT(*) FROM city_names WHERE cityId=1 AND language='en'"))
            assertEquals(1L,CatalogDatabase.count(c,"SELECT COUNT(*) FROM city_names WHERE normalizedKey='john''s'"))
            assertEquals(before,meta["source_catalog_sha256"])
            assertEquals(enBefore,meta["replacement_en_catalog_sha256"])
        }
        assertTrue(Files.exists(result.parent.resolve("catalog-manifest.json")))
        assertThrows(IllegalArgumentException::class.java) { tool.replaceEnglish(baseline,incoming,"replaced",result.parent) }
        fun rejected(label: String, sql: String) {
            val bad = root.resolve("$label.sqlite"); Files.copy(incoming,bad)
            CatalogDatabase.connect(bad).use { c -> c.createStatement().use { it.executeUpdate(sql) } }
            assertThrows(Exception::class.java) { tool.replaceEnglish(baseline,bad,label,root.resolve(label)) }
            assertFalse(Files.exists(root.resolve(label)))
            assertEquals(before,fileHash(baseline)); assertEquals(enBefore,fileHash(incoming))
        }
        rejected("corrupt","UPDATE city_names SET normalizedKey='corrupt' WHERE nameId=1000000000001")
        rejected("unknown","UPDATE catalog_metadata SET value='unknown' WHERE key='language.en.normalization_version'")
        rejected("sources","UPDATE catalog_metadata SET value='${"0".repeat(64)}' WHERE key='source_cities_sha256'")
        rejected("config","UPDATE catalog_metadata SET value='2026-11-13' WHERE key='language.en.country_names_as_of'")
        rejected("name-conflict","UPDATE city_names SET nameId=101 WHERE nameId=1000000000001")
        val conflict = root.resolve("city-conflict.sqlite"); Files.copy(incoming,conflict)
        CatalogDatabase.connect(conflict).use { c ->
            c.createStatement().use { it.executeUpdate("UPDATE cities SET population=30000 WHERE id=1") }
            val rank = model.model.calculate(SourceCity(1,"RU","PPL",55.0,37.0,30000),"en")
            c.prepareStatement("UPDATE city_names SET familiarityRank=?,difficulty=? WHERE cityId=1").use {
                it.setDouble(1,rank.rank);it.setInt(2,rank.difficulty);it.executeUpdate()
            }
            CatalogDatabase.validate(c)
        }
        assertThrows(IllegalArgumentException::class.java) { tool.replaceEnglish(baseline,conflict,"city-conflict",root.resolve("city-conflict")) }
        assertFalse(Files.exists(root.resolve("city-conflict")))
        assertEquals(before,fileHash(baseline)); assertEquals(enBefore,fileHash(incoming))
    }
}
