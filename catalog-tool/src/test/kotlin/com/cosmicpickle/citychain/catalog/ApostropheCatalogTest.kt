package com.cosmicpickle.citychain.catalog

import com.cosmicpickle.citychain.catalog.compat.OfflineLanguageProfiles

import com.cosmicpickle.citychain.domain.language.GameLanguageProfiles
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path

class ApostropheCatalogTest {
    @get:Rule val temp = TemporaryFolder()
    @Test fun formatTwoBuildUsesCurrentProfilesAndLegacyBuildKeepsDeclaredSemantics() {
        val root=temp.root.toPath()
        val cities=Files.writeString(root.resolve("cities.tsv"),(1..2).joinToString("\n") { id -> MutableList(19){""}.also {
            it[0]="$id";it[1]="Original";it[2]=if(id==1) "--John’’s--" else "London";it[4]="55";it[5]="37";it[7]="PPL";it[8]="RU";it[14]="20000"
        }.joinToString("\t") })
        fun n(id:Int,city:Int,lang:String,text:String)=listOf("$id","$city",lang,text,"","","","","","").joinToString("\t")
        val names=Files.writeString(root.resolve("names.tsv"),listOf(n(100,1,"ru","А’Б"),n(101,2,"ru","Москва"),
            n(102,1,"en","John's"),n(103,1,"en","John--s"),n(104,1,"en","John-s"),
            n(200,8000000,"ru","Россия"),n(201,8000000,"en","Russia")).joinToString("\n"))
        val ru=ModelSnapshot.load(Path.of("catalog-tool/model.properties"),Path.of("catalog-tool/cultural-centers.tsv"))
        val en=ModelSnapshot.load(Path.of("catalog-tool/model-en.properties"),Path.of("catalog-tool/cultural-centers-en.tsv"))
        val info=countryFixture(root)
        val modern=MultilanguageCatalogTool().build(cities,names,info,listOf(
            ImportLanguageProfile(GameLanguageProfiles.russian,ru,null,COUNTRY_TEST_DATE),
            ImportLanguageProfile(GameLanguageProfiles.english,en,null,COUNTRY_TEST_DATE)),"apostrophe-current",root.resolve("current"))
        CatalogDatabase.connect(modern,true).use { c ->
            val meta=CatalogDatabase.validate(c)
            assertEquals(GameLanguageProfiles.RUSSIAN_VERSION,meta["language.ru.normalization_version"])
            assertEquals(GameLanguageProfiles.ENGLISH_VERSION,meta["language.en.normalization_version"])
            assertEquals(2L,CatalogDatabase.count(c,"SELECT COUNT(*) FROM city_names WHERE cityId=1 AND language='en'"))
            c.createStatement().use { s -> s.executeQuery("SELECT language,normalizedKey FROM city_names WHERE cityId=1 AND isCanonical=1 ORDER BY language").use {
                assertTrue(it.next());assertEquals("en",it.getString(1));assertEquals("john's",it.getString(2))
                assertTrue(it.next());assertEquals("ru",it.getString(1));assertEquals("а'б",it.getString(2))
            } }
            c.createStatement().use { s -> s.executeQuery("SELECT displayName FROM city_names WHERE cityId=1 AND language='en' AND isCanonical=1").use {
                assertTrue(it.next());assertEquals("--John’’s--",it.getString(1))
            } }
        }
        val provenance=Files.readString(modern.parent.resolve("en/en-name-provenance.tsv"))
        assertTrue(provenance.contains("\tmerged\t"))
        val legacy=CatalogTool().build(cities,names,Path.of("catalog-tool/cultural-centers.tsv"),Path.of("catalog-tool/model.properties"),null,
            "apostrophe-legacy",root.resolve("legacy"),info,COUNTRY_TEST_DATE)
        CatalogDatabase.connect(legacy,true).use { c ->
            val meta=CatalogDatabase.validate(c)
            assertEquals(OfflineLanguageProfiles.LEGACY_RUSSIAN_VERSION,meta["normalization_version"])
            assertNull(meta["format_version"])
            assertEquals(0,CatalogDatabase.count(c,"SELECT COUNT(*) FROM city_names WHERE cityId=1").toInt())
            assertEquals(1,CatalogDatabase.count(c,"SELECT COUNT(*) FROM city_names").toInt())
        }
    }
}
