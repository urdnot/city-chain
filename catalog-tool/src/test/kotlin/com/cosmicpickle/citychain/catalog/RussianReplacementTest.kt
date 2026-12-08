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

class RussianReplacementTest {
    @get:Rule val temp=TemporaryFolder()
    @Test fun activatesOnlyRussianAndRejectsIncompatibleOrCorruptPackages() {
        val root=temp.root.toPath()
        val cities=Files.writeString(root.resolve("cities.tsv"),(1..4).joinToString("\n") { id -> MutableList(19){""}.also {
            it[0]="$id";it[1]="Original";it[2]=listOf("Shared","English","Bad 1","Bad 2")[id-1]
            it[4]="55";it[5]="37";it[7]=if(id==3) "PPLX" else "PPL";it[8]="RU";it[14]="20000"
        }.joinToString("\t") })
        fun n(id:Int,city:Int,code:String,name:String)=listOf("$id","$city",code,name,"","","","","","").joinToString("\t")
        val names=Files.writeString(root.resolve("names.tsv"),listOf(n(101,1,"ru","Москва"),n(102,2,"ru","Bad"),n(103,3,"ru","Район"),
            n(900,8000000,"ru","Россия"),n(901,8000000,"en","Russia")).joinToString("\n"))
        val supplemental=Files.writeString(root.resolve("manual.tsv"),"geonameid\tasciiname\trussian_name\n2\tEnglish\tДобавленный\n4\tBad 2\tНовый\n")
        val ru=ImportLanguageProfile(GameLanguageProfiles.russian,ModelSnapshot.load(Path.of("catalog-tool/model.properties"),Path.of("catalog-tool/cultural-centers.tsv")),null,COUNTRY_TEST_DATE,supplementalNames=supplemental)
        val en=ImportLanguageProfile(GameLanguageProfiles.english,ModelSnapshot.load(Path.of("catalog-tool/model-en.properties"),Path.of("catalog-tool/cultural-centers-en.tsv")),null,COUNTRY_TEST_DATE,minPopulation=15000)
        val tool=MultilanguageCatalogTool();val info=countryFixture(root)
        val baseline=tool.build(cities,names,info,listOf(ru.copy(game=OfflineLanguageProfiles.legacyRussian,importPolicyVersion=IMPORT_POLICY_VERSION,supplementalNames=null),en),"old",root.resolve("old"))
        val incoming=tool.build(cities,names,info,listOf(ru),"ru-source",root.resolve("ru-source"))
        val hash=fileHash(baseline);val ruHash=fileHash(incoming)
        val output=ByteArrayOutputStream()
        assertEquals(0,runCli(arrayOf("replace-russian","--input",baseline.toString(),"--russian-input",incoming.toString(),"--catalog-version","new","--output-dir",root.resolve("new").toString()),PrintStream(output),PrintStream(output)))
        val result=root.resolve("new").resolve(CatalogTool.DB_NAME)
        CatalogDatabase.connect(result,true).use { c ->
            val meta=CatalogDatabase.validate(c)
            assertEquals(GameLanguageProfiles.RUSSIAN_VERSION,meta["normalization_version"])
            assertEquals(GameLanguageProfiles.RUSSIAN_VERSION,meta["language.ru.normalization_version"])
            assertEquals(RU_IMPORT_POLICY_VERSION,meta["import_policy_version"])
            assertEquals(RU_MANUAL_POLICY_VERSION,meta["language.ru.manual_names_policy_version"])
            assertEquals(hash,meta["source_catalog_sha256"]);assertEquals(ruHash,meta["replacement_ru_catalog_sha256"])
            assertEquals(0L,CatalogDatabase.count(c,"SELECT COUNT(*) FROM cities WHERE id=3"))
            assertEquals(1L,CatalogDatabase.count(c,"SELECT COUNT(*) FROM city_names WHERE cityId=4 AND language='ru'"))
            val previous=CatalogDatabase.connect(baseline,true).use(CatalogDatabase::metadata)
            assertEquals(previous.filterKeys { it.startsWith("language.en.") },meta.filterKeys { it.startsWith("language.en.") })
        }
        assertTrue(Files.exists(result.parent.resolve("catalog-manifest.json")))
        assertThrows(IllegalArgumentException::class.java) { tool.replaceRussian(baseline,incoming,"new",result.parent) }
        fun reject(label:String,sql:String) {
            val file=root.resolve("$label.sqlite");Files.copy(incoming,file)
            CatalogDatabase.connect(file).use { c -> c.createStatement().use { it.executeUpdate(sql) } }
            assertThrows(Exception::class.java) { tool.replaceRussian(baseline,file,label,root.resolve(label)) }
            assertFalse(Files.exists(root.resolve(label)))
            assertEquals(hash,fileHash(baseline));assertEquals(ruHash,fileHash(incoming))
        }
        reject("corrupt","UPDATE city_names SET normalizedKey='bad' WHERE nameId=101")
        reject("unknown","UPDATE catalog_metadata SET value='unknown' WHERE key='language.ru.normalization_version'")
        reject("source","UPDATE catalog_metadata SET value='${"0".repeat(64)}' WHERE key='source_cities_sha256'")
        reject("config","UPDATE catalog_metadata SET value='2026-11-13' WHERE key='language.ru.country_names_as_of'")
        reject("conflict-name","UPDATE city_names SET nameId=1000000000001 WHERE nameId=101")
        val conflict=root.resolve("conflict-city.sqlite");Files.copy(incoming,conflict)
        CatalogDatabase.connect(conflict).use { c ->
            c.createStatement().use { it.executeUpdate("UPDATE cities SET population=30000 WHERE id=1") }
            val rank=ru.snapshot.model.calculate(SourceCity(1,"RU","PPL",55.0,37.0,30000),"ru")
            c.prepareStatement("UPDATE city_names SET familiarityRank=?,difficulty=? WHERE cityId=1").use { it.setDouble(1,rank.rank);it.setInt(2,rank.difficulty);it.executeUpdate() }
            CatalogDatabase.validate(c)
        }
        assertThrows(IllegalArgumentException::class.java) { tool.replaceRussian(baseline,conflict,"conflict-city",root.resolve("conflict-city")) }
        assertFalse(Files.exists(root.resolve("conflict-city")))
        assertEquals(hash,fileHash(baseline));assertEquals(ruHash,fileHash(incoming))
    }
}
