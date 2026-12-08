package com.cosmicpickle.citychain.catalog

import com.cosmicpickle.citychain.domain.language.GameLanguageProfiles
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate

class UkrainianImportTest {
    @get:Rule val temp = TemporaryFolder()
    private fun scalar(c: java.sql.Connection, sql: String) = c.createStatement().use { s -> s.executeQuery(sql).use { r -> check(r.next()); r.getString(1) } }
    private val date = LocalDate.parse("2026-11-12")
    private val model get() = ModelSnapshot.load(Path.of("catalog-tool/model-uk.properties"),Path.of("catalog-tool/cultural-centers-uk.tsv"))
    private fun write(name: String,text: String) = Files.writeString(temp.root.toPath().resolve(name),text)
    private fun row(id: Long,city: Long,name: String,historic: String="",colloquial: String="",from: String="",preferred: String="",short: String="") =
        listOf("$id","$city","uk",name,preferred,short,colloquial,historic,from,"").joinToString("\t")
    private fun baseline(): Path {
        val path = temp.root.toPath().resolve("baseline.sqlite")
        CatalogDatabase.connect(path).use { c ->
            CatalogDatabase.create(c)
            val names = listOf("Город","Второй","Третий","Четвертый","Пятый","Шестой")
            CatalogDatabase.write(c,ImportedCatalog(names.mapIndexed { i,_ -> SourceCity(i+1L,"RU",when(i) { 0->"PPLC";1->"PPLA";2->"PPLA2";else->"PPL" },50.0,30.0,6000) },
                names.mapIndexed { i,n -> SourceName(i+101L,i+1L,n,parseName(n)!!,false,false,true) },emptyMap(),null),
                ModelSnapshot.load(Path.of("catalog-tool/model.properties"),Path.of("catalog-tool/cultural-centers.tsv")).model,emptyMap())
        }
        return path
    }
    private fun tsv(statuses: List<String> = listOf("draft","approved","","anything","draft","draft")): Path = write("translations.tsv",
        "geonameid\tru_name_id\tru_display_name\tuk_display_name\treview_status\n" +
            listOf("Город","Второй","Третий","Четвертый","Пятый","Шестой").mapIndexed { i,ru ->
                "${i+1}\t${i+101}\t$ru\t${listOf("Місто","Друге","Третє","Четверте","П’яте","Шосте")[i]}\t${statuses[i]}"
            }.joinToString("\n")+"\n")
    @Test fun excludedTranslationSkipsOnlyItsOwnReferenceCheck() {
        val db = baseline()
        val translated = tsv()
        Files.writeString(translated, Files.readString(translated)+"999\t999\tГород\tМісто\tdraft\n")
        val path = write("ids","geonameId\treason\n999\tdistrict")
        val names = write("names.tsv",row(1,1,"Київ")+ "\n"+row(2,2,"Львів"))
        fun load() = CatalogDatabase.connect(db,true).use {
            UkrainianImporter(date).load(it,Path.of("catalog-tool/model.properties"),names,
                countryFixture(temp.root.toPath()),translated, exclusions=CityExclusions.load(path))
        }
        assertTrue(load().decisions.any { it.last()=="excluded_city" })
        Files.writeString(path,"geonameId\treason")
        assertThrows(IllegalArgumentException::class.java) { load() }
    }

    @Test fun sourceAdmissionFallbackStatusesAndReports() {
        val db = baseline()
        val source = write("names.tsv",listOf(row(1,1,"Київ",colloquial="1",from="bad"),row(2,1,"Історичне",historic="1"),
            row(3,2,"Львів",from="future"),row(4,3,"Третє",colloquial="1"),row(5,3,"Третє",from="1990"),
            row(6,4,"Bad"),row(7,5,"Иїйь"),row(8,999,"Чуже")).joinToString("\n"))
        val translated = tsv()
        val result = CatalogDatabase.connect(db,true).use { UkrainianImporter(date).load(it,write("cities.tsv","fixture"),source,countryFixture(temp.root.toPath()),translated) }
        assertEquals(listOf("Київ","Львів","Третє","Четверте","П’яте","Шосте"),result.imported.names.map { it.display })
        assertTrue(result.decisions.any { it.last()=="historic" })
        assertTrue(result.decisions.any { it.last()=="colloquial" })
        assertTrue(result.decisions.any { it.last()=="dated" })
        assertEquals("informational-any-v1",result.provenance["review_status_policy"])
        assertEquals(4,result.imported.names.count { it.sourceKind=="translation" })
        val before = result.imported.names.map { it.id }
        val lines = Files.readAllLines(translated)
        Files.write(translated,listOf(lines.first())+lines.drop(1).reversed())
        val second = CatalogDatabase.connect(db,true).use { UkrainianImporter(date).load(it,Path.of("catalog-tool/model.properties"),source,countryFixture(temp.root.toPath()),translated) }
        assertEquals(before,second.imported.names.map { it.id })
        assertEquals(ukrainianTranslationId(3,"третє"),before[2])
    }
    @Test fun structuralMismatchAndInvalidVariantsAreDifferent() {
        val db=baseline(); val names=write("empty.tsv",""); val translated=tsv()
        Files.writeString(translated,Files.readString(translated).replace("Місто","Олтинко`л"))
        fun load() = CatalogDatabase.connect(db,true).use { UkrainianImporter(date).load(it,Path.of("catalog-tool/model.properties"),names,countryFixture(temp.root.toPath()),translated) }
        assertFalse(load().imported.names.any { it.cityId==1L })
        Files.writeString(translated,Files.readString(translated).replace("Город","Другое"))
        assertThrows(IllegalArgumentException::class.java) { load() }
    }
    @Test fun dedupOrderingPlayableIdentityAndThresholds() {
        val db=baseline();val translated=tsv()
        Files.writeString(translated,Files.readString(translated)+"6\t106\tШестой\tШосте\tdraft\n")
        val names=write("names.tsv",listOf(row(11,1,"Київ",preferred="1",short="1"),row(12,1,"Києве",preferred="1"),
            row(13,1,"Києве"),row(14,2,"Київ")).joinToString("\n"))
        val result=CatalogDatabase.connect(db,true).use { UkrainianImporter(date).load(it,Path.of("catalog-tool/model.properties"),names,countryFixture(temp.root.toPath()),translated) }
        assertEquals("Києве",result.imported.names.single { it.cityId==1L && it.canonical }.display)
        assertEquals(2,result.imported.names.count { it.parsed.key=="київ" })
        assertTrue(result.decisions.any { it.last()=="duplicate_key" })
        assertEquals(listOf(1,2,3,3),listOf(.675,.4585,.288127,.1).map(model.model::difficulty))
        assertEquals("uk",model.model.centers.single().language)
        assertNotEquals(ukrainianTranslationId(1,"місто"),ukrainianTranslationId(2,"місто"))
    }
    @Test fun publishPreservesBaselineAndRejectsCorruptProvenance() {
        val cities=write("cities.tsv",MutableList(19) { "" }.also {
            it[0]="1";it[1]="City";it[2]="City";it[4]="50";it[5]="30";it[7]="PPLC";it[8]="RU";it[14]="6000"
        }.joinToString("\t"))
        val names=write("names.tsv",listOf("101\t1\tru\tГород\t\t\t\t\t\t",row(201,1,"Місто"),
            row(301,8000000,"Українська країна",preferred="1"),row(302,8000000,"Коротка",short="1"),
            row(303,8000000,"Історична",historic="1")).joinToString("\n"))
        val info=countryFixture(temp.root.toPath())
        val ru=ImportLanguageProfile(GameLanguageProfiles.russian,ModelSnapshot.load(Path.of("catalog-tool/model.properties"),Path.of("catalog-tool/cultural-centers.tsv")),null,date)
        val baseline=MultilanguageCatalogTool().build(cities,names,info,listOf(ru),"fixture-ru",temp.root.toPath().resolve("ru"))
        val translated=write("translations.tsv","geonameid\tru_name_id\tru_display_name\tuk_display_name\treview_status\n1\t101\tГород\tПереклад\tdraft\n")
        val hash=fileHash(baseline)
        val db=UkrainianCatalogTool().add(baseline,cities,names,info,translated,model,"fixture-uk",temp.root.toPath().resolve("combined"))
        assertEquals(hash,fileHash(baseline))
        CatalogDatabase.connect(db).use { c ->
            val metadata=CatalogDatabase.validate(c)
            assertEquals("ru,uk",metadata["languages"])
            assertEquals("Українська країна",scalar(c,"SELECT name FROM country_names WHERE languageCode='uk'"))
            assertEquals("Місто",scalar(c,"SELECT displayName FROM city_names WHERE language='uk'"))
            CatalogDatabase.putMetadata(c,mapOf("language.uk.source_translations_sha256" to "invalid"))
            assertThrows(IllegalArgumentException::class.java) { CatalogDatabase.validate(c) }
        }
    }
    @Test fun explicitUkrainianOverrideIsValidatedAndHashed() {
        val db=baseline();val names=write("names.tsv",row(1,1,"Київ"));val translated=tsv()
        val overrides=write("overrides.tsv","alternateNameId\tcityId\tdisplayName\treason\n1\t1\tКиєве\tfixture correction\n")
        fun load()=CatalogDatabase.connect(db,true).use { UkrainianImporter(date).load(it,Path.of("catalog-tool/model.properties"),names,countryFixture(temp.root.toPath()),translated,overrides) }
        val result=load()
        assertEquals("Києве",result.imported.names.first().display)
        assertEquals(fileHash(overrides),result.provenance["source_overrides_sha256"])
        Files.writeString(overrides,Files.readString(overrides).replace("1\t1\t","999\t1\t"))
        assertThrows(IllegalArgumentException::class.java) { load() }
    }
}
