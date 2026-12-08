package com.cosmicpickle.citychain.catalog

import com.cosmicpickle.citychain.catalog.compat.OfflineLanguageProfiles

import com.cosmicpickle.citychain.domain.language.GameLanguageProfiles
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID

class RussianImportTest {
    @get:Rule val temp=TemporaryFolder()
    private fun rows(db:Path,sql:String)=CatalogDatabase.connect(db,true).use { c -> c.createStatement().use { s -> s.executeQuery(sql).use { r ->
        buildList { while(r.next()) add((1..r.metaData.columnCount).map { r.getString(it) }) }
    } } }
    private data class Fixture(val cities:Path,val names:Path,val countries:Path,val manual:Path,val profile:ImportLanguageProfile)
    private fun fixture():Fixture {
        val root=temp.root.toPath()
        val codes=RU_ALLOWED_FEATURE_CODES.split(',')+listOf("PPLX","PPL","PPL","PPL","PPLA","PPL")+
            listOf("PPLH","PPLQ","PPLG","PPLL","PPLR","PPLS","PPLW","STLMT","ZZZ")
        val cities=Files.writeString(root.resolve("cities.tsv"),codes.mapIndexed { i,code -> MutableList(19){""}.also {
            it[0]="${i+1}";it[1]="Original";it[2]="City ${'A'+i}";it[4]="55";it[5]="37";it[7]=code;it[8]="RU";it[14]=if(i==6) "46" else "5001"
        }.joinToString("\t") }.joinToString("\n"))
        fun n(id:Int,city:Int,name:String,historic:String="",colloquial:String="",from:String="")=
            listOf("$id","$city","ru",name,"","",colloquial,historic,from,"").joinToString("\t")
        val names=Files.writeString(root.resolve("names.tsv"),listOf(n(101,1,"Москва"),n(102,2,"--Орёл''"),n(103,3,"BadLatin"),n(105,5,"Город2"),
            n(106,6,"Тест (город)"),n(206,6,"Второй"),n(107,7,"Столица"),n(108,8,"Низкий"),n(109,9,"Район"),n(111,11,"Другой"),
            n(112,12,"Датированный",from="1990"),n(113,13,"Областной",from="1990"),n(213,13,"Исторический",historic="1"),n(114,14,"Разговорный",colloquial="1"),
            listOf("900","8000000","ru","Россия","","","","","","").joinToString("\t")).joinToString("\n"))
        val manual=Files.writeString(root.resolve("manual.tsv"),"geonameid\tasciiname\trussian_name\n"+listOf(1 to "Ручное",2 to "Орел",3 to "Добавленный",4 to "Олтинко`л",
            5 to "---",10 to "Ручной(город)",11 to "Bad",12 to "Современный").joinToString("\n") { (id,name) -> "$id\tCity ${'A'+id-1}\t$name" }+"\n")
        val profile=ImportLanguageProfile(GameLanguageProfiles.russian,ModelSnapshot.load(Path.of("catalog-tool/model.properties"),Path.of("catalog-tool/cultural-centers.tsv")),null,COUNTRY_TEST_DATE,supplementalNames=manual)
        return Fixture(cities,names,countryFixture(root),manual,profile)
    }
    private fun build(f:Fixture,profile:ImportLanguageProfile=f.profile):Path {
        val id="test-${UUID.randomUUID()}"
        return MultilanguageCatalogTool().build(f.cities,f.names,f.countries,listOf(profile),id,temp.root.toPath().resolve(id))
    }
    @Test fun currentRulesFilterTypesAndAccountForEveryManualDecision() {
        val f=fixture();val db=build(f)
        assertEquals(listOf("1","2","3","6","7","8","11","12","13"),rows(db,"SELECT cityId FROM city_names WHERE isCanonical=1 ORDER BY cityId").flatten())
        assertEquals(listOf(listOf("Москва","1"),listOf("Ручное","0")),rows(db,"SELECT displayName,isCanonical FROM city_names WHERE cityId=1 ORDER BY isCanonical DESC"))
        assertEquals(listOf(listOf("--Орёл''","орел","5","6")),rows(db,"SELECT displayName,normalizedKey,lastStart,lastEnd FROM city_names WHERE cityId=2"))
        assertEquals(listOf(listOf((MANUAL_ID_BASE+3).toString(),"Добавленный","1")),rows(db,"SELECT nameId,displayName,isCanonical FROM city_names WHERE cityId=3"))
        assertTrue(rows(db,"SELECT * FROM city_names WHERE cityId IN (4,5,9,10,14)").isEmpty())
        val decisions=Files.readAllLines(db.parent.resolve("ru/supplemental-name-decisions.tsv")).drop(1).map { it.split('\t') }
        assertEquals(8,decisions.size)
        assertEquals(mapOf("alias" to 1,"merged" to 1,"canonical" to 2,"skipped" to 4),decisions.groupingBy { it[7] }.eachCount())
        assertTrue(decisions.single { it[1]=="4" }[8].contains("U+0060"))
        assertTrue(Files.readString(db.parent.resolve("ru/ru-name-provenance.tsv")).contains("parent_city_rejected"))
        assertTrue(Files.readString(db.parent.resolve("ru/excluded-ru-feature-cities.tsv")).contains("9\t9\tPPLX\tcities.unsupported_ru_feature_code"))
        for(code in listOf("PPLH","PPLQ","PPLG","PPLL","PPLR","PPLS","PPLW","STLMT","ZZZ"))
            assertTrue(Files.readString(db.parent.resolve("ru/excluded-ru-feature-cities.tsv")).contains("\t$code\tcities.unsupported_ru_feature_code"))
        val metadata=CatalogDatabase.connect(db,true).use(CatalogDatabase::validate)
        assertEquals(RU_IMPORT_POLICY_VERSION,metadata["language.ru.import_policy_version"])
        for(key in listOf("language.ru.feature_policy_version","language.ru.allowed_feature_codes","language.ru.manual_names_policy_version","language.ru.source_supplemental_names_sha256")) {
            CatalogDatabase.connect(db).use { c ->
                c.prepareStatement("DELETE FROM catalog_metadata WHERE key=?").use { it.setString(1,key);it.executeUpdate() }
                assertThrows(IllegalArgumentException::class.java) { CatalogDatabase.validate(c) }
                CatalogDatabase.putMetadata(c,mapOf(key to metadata.getValue(key)))
                CatalogDatabase.putMetadata(c,mapOf(key to "unknown"))
                assertThrows(IllegalArgumentException::class.java) { CatalogDatabase.validate(c) }
                CatalogDatabase.putMetadata(c,mapOf(key to metadata.getValue(key)))
            }
        }
        val tool=MultilanguageCatalogTool()
        for(copy in listOf(tool.repack(db,"repack",temp.root.toPath().resolve("repack")),tool.recalculate(db,listOf(f.profile),"recalc",temp.root.toPath().resolve("recalc")))) {
            val after=CatalogDatabase.connect(copy,true).use(CatalogDatabase::validate)
            assertEquals(metadata.filterKeys { it.startsWith("language.ru.") },after.filterKeys { it.startsWith("language.ru.") })
            assertEquals(rows(db,"SELECT * FROM city_names ORDER BY nameId"),rows(copy,"SELECT * FROM city_names ORDER BY nameId"))
        }
        // Same source city must remain accepted by the explicit legacy policy even though PPLX is no longer allowed in new RU builds.
        val legacy=build(f,f.profile.copy(game=OfflineLanguageProfiles.legacyRussian,importPolicyVersion=IMPORT_POLICY_VERSION,supplementalNames=null))
        assertEquals(listOf(listOf("9")),rows(legacy,"SELECT cityId FROM city_names WHERE cityId=9"))
        val original=Files.readAllLines(f.manual)
        Files.write(f.manual,listOf(original.first())+original.drop(1).reversed())
        val reordered=build(f)
        assertEquals(rows(db,"SELECT * FROM city_names ORDER BY nameId"),rows(reordered,"SELECT * FROM city_names ORDER BY nameId"))
    }
    @Test fun rejectsStructuralErrorsButNotInvalidNameContents() {
        val f=fixture();val original=Files.readAllBytes(f.manual)
        val header="geonameid\tasciiname\trussian_name\n"
        for(text in listOf("bad header\n",header+"1\tCity A\tОдин\n1\tCity A\tДва\n",header+"999\tUnknown\tГород\n",header+"1\tWrong\tГород\n",header+"9\tCity I\tРайон\n",header+"bad\tCity A\tГород\n",header+"1\tCity A\tГород\textra\n")) {
            Files.writeString(f.manual,text)
            assertThrows(IllegalArgumentException::class.java) { build(f) }
        }
        Files.write(f.manual,byteArrayOf(0xc3.toByte(),0x28))
        assertThrows(java.nio.charset.CharacterCodingException::class.java) { build(f) }
        Files.write(f.manual,original)
        // Source alternate IDs cannot enter the reserved manual namespace.
        Files.writeString(f.names,Files.readString(f.names).replace("101\t1\t", "${MANUAL_ID_BASE+1}\t1\t"))
        assertThrows(IllegalArgumentException::class.java) { build(f) }
    }
}
