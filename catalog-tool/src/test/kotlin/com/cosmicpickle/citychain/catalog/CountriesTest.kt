package com.cosmicpickle.citychain.catalog

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate

val COUNTRY_TEST_DATE: LocalDate = LocalDate.of(2026,11,12)
fun countryFixture(directory: Path): Path = Files.writeString(directory.resolve("countries.tsv"),
    listOf("RU","DE","MK").mapIndexed { i,code -> MutableList(19){""}.also { it[0]=code;it[16]=(8000000+i).toString() }.joinToString("\t") }.joinToString("\n"))

class CountriesTest {
    @get:Rule val temp=TemporaryFolder()
    private fun path(name:String)=temp.root.toPath().resolve(name)
    private fun name(id:Long,text:String,preferred:String="",short:String="",colloquial:String="",historic:String="",from:String="",to:String="")=
        listOf("$id","8000000","ru",text,preferred,short,colloquial,historic,from,to)
    private fun select(rows:List<List<String>>,codes:Set<String> = setOf("RU","ZZ")): CountrySelection {
        val importer=CountryImport(countryFixture(temp.root.toPath()),COUNTRY_TEST_DATE)
        rows.forEachIndexed { i,r -> importer.accept(i+1L,r) }
        return importer.finish(codes,"a".repeat(64))
    }
    @Test fun flagsDatesPunctuationAndOrderAreDeterministic() {
        val rows=listOf(name(10,"Северная Македония",preferred="1",from="2019"),
            name(1,"Историческое",preferred="1",short="1",historic="1"),name(2,"Истекшее",to="2000"),
            name(3,"Будущее",from="2030"),name(4,"Плохое",from="bad"),name(5,"Страна",preferred="true"),
            name(6," "),name(7,"A (Острова)"),name(8,"Короткое",short="1"))
        val first=select(rows); val second=select(rows.reversed())
        assertEquals(first.selected,second.selected); assertEquals(10L,first.selected.getValue("RU").id)
        assertFalse(first.selected.containsKey("ZZ"))
        assertEquals(setOf("historic","outside_period","invalid_period","invalid_flags","invalid_name"),first.candidates.mapNotNull{it.rejection}.toSet())
        assertEquals("A (Острова)",select(listOf(name(7,"A (Острова)"))).selected.getValue("RU").name)
    }
    @Test fun tieBreaksShortColloquialAndId() {
        assertEquals(3L,select(listOf(name(1,"Длинное"),name(3,"Краткое",short="1"))).selected.getValue("RU").id)
        assertEquals(5L,select(listOf(name(1,"Разговорное",colloquial="1"),name(5,"Обычное"))).selected.getValue("RU").id)
        assertEquals(1L,select(listOf(name(2,"Второе"),name(1,"Первое"))).selected.getValue("RU").id)
    }
    @Test fun inclusivePartialDatesAndInvalidInputs() {
        assertEquals(LocalDate.of(2024,2,29),CountryImport.boundary("2024-02",true))
        assertEquals(LocalDate.of(2019,1,1),CountryImport.boundary("2019",false))
        assertEquals(1,select(listOf(name(1,"Имя",from="2026-11-12",to="2026-11-12"))).selected.size)
        assertEquals("invalid_period",select(listOf(name(1,"Имя",from="2027",to="2026"))).candidates.single().rejection)
        assertEquals("invalid_period",select(listOf(name(1,"Имя",from="2026-02-30"))).candidates.single().rejection)
        assertThrows(IllegalArgumentException::class.java) { select(listOf(name(1,"Имя"),name(1,"Другое"))) }
        assertThrows(IllegalArgumentException::class.java) { select(listOf(listOf("bad"))) }
        val info=countryFixture(temp.root.toPath()); Files.writeString(info,Files.readString(info)+"\n"+Files.readAllLines(info).first())
        assertThrows(IllegalArgumentException::class.java) { CountryImport(info,COUNTRY_TEST_DATE) }
        val bad=Files.write(path("bad.tsv"),byteArrayOf(0xc3.toByte(),0x28))
        assertThrows(java.nio.charset.MalformedInputException::class.java) { CountryImport(bad,COUNTRY_TEST_DATE) }
    }
    @Test fun enrichmentPreservesGameRowsAndRecalculationPreservesCountries() {
        val tool=CatalogTool()
        // This legacy RU-only command must use a RU-only fixture, not the growing production package.
        val cities=Files.writeString(path("baseline-cities.tsv"),listOf("RU","ZZ").mapIndexed { index,code ->
            MutableList(19) { "" }.also { it[0]="${index+1}";it[4]="55";it[5]="37";it[7]="PPLC";it[8]=code;it[14]="6000" }.joinToString("\t")
        }.joinToString("\n"))
        val baselineNames=Files.writeString(path("baseline-names.tsv"),listOf("Москва","Вена").mapIndexed { index,text ->
            listOf("${index+101}","${index+1}","ru",text,"","","","","","").joinToString("\t")
        }.joinToString("\n"))
        val input=tool.build(cities,baselineNames,Path.of("catalog-tool/cultural-centers.tsv"),Path.of("catalog-tool/model.properties"),
            null,"countries-baseline",path("baseline"),countryFixture(temp.root.toPath()),COUNTRY_TEST_DATE)
        val hash=fileHash(input)
        val names=Files.writeString(path("names.tsv"),name(5,"Россия",preferred="1").joinToString("\t"))
        val db=tool.enrichCountries(input,countryFixture(temp.root.toPath()),names,COUNTRY_TEST_DATE,"countries-test",path("out"))
        assertEquals(hash,fileHash(input))
        CatalogDatabase.connect(db,true).use { c ->
            assertEquals(1L,CatalogDatabase.count(c,"SELECT COUNT(*) FROM country_names"))
            assertEquals("3",CatalogDatabase.metadata(c)["schema_version"])
            assertEquals("Россия",c.createStatement().use { s -> s.executeQuery("SELECT name FROM country_names WHERE countryCode='RU'").use { r -> r.next();r.getString(1) } })
        }
        assertThrows(IllegalArgumentException::class.java) { tool.enrichCountries(input,countryFixture(temp.root.toPath()),names,COUNTRY_TEST_DATE,"dup",path("out")) }
        val again=tool.enrichCountries(db,countryFixture(temp.root.toPath()),names,COUNTRY_TEST_DATE,"countries-again",path("again"))
        val recalc=tool.recalculate(again,Path.of("catalog-tool/cultural-centers.tsv"),Path.of("catalog-tool/model.properties"),"countries-recalc",path("recalc"))
        CatalogDatabase.connect(recalc,true).use { c -> assertEquals(1L,CatalogDatabase.count(c,"SELECT COUNT(*) FROM country_names")) }
        assertTrue(Files.readString(path("out/country-names-coverage.tsv")).contains("no_country_mapping"))
        assertTrue(Files.readString(path("out/country-name-candidates.tsv")).contains("selected"))
    }
    @Test fun fullBuildSharedStreamKeysFallbackAndLegacyRecalculation() {
        val city=MutableList(19){""}.also { it[0]="1";it[4]="55.75";it[5]="37.61";it[7]="PPLC";it[8]="RU";it[14]="10000000" }
        val cities=Files.writeString(path("cities.txt"),city.joinToString("\t"))
        val names=Files.writeString(path("names.txt"),listOf("10","1","ru","Москва","1","","","","","").joinToString("\t")+"\n"+name(20,"Россия").joinToString("\t"))
        val tool=CatalogTool()
        val db=tool.build(cities,names,Path.of("catalog-tool/cultural-centers.tsv"),Path.of("catalog-tool/model.properties"),null,"built",path("built"),countryFixture(temp.root.toPath()),COUNTRY_TEST_DATE)
        CatalogDatabase.connect(db).use { c ->
            assertEquals(1L,CatalogDatabase.count(c,"SELECT COUNT(*) FROM country_names"))
            assertThrows(java.sql.SQLException::class.java) { c.createStatement().use { it.execute("INSERT INTO country_names VALUES ('RU','ru','Дубль')") } }
            c.createStatement().use { it.executeUpdate("DELETE FROM country_names") }
            assertEquals("RU",c.createStatement().use { s -> s.executeQuery("SELECT COALESCE(n.name,c.countryCode) FROM cities c LEFT JOIN country_names n ON n.countryCode=c.countryCode AND n.languageCode='ru'").use { r -> r.next();r.getString(1) } })
            c.createStatement().use { it.execute("INSERT INTO country_names VALUES ('RU','ru','')") }
            assertThrows(IllegalArgumentException::class.java) { CatalogDatabase.validate(c) }
            c.createStatement().use { it.execute("DROP TABLE country_names") }
            assertThrows(IllegalArgumentException::class.java) { CatalogDatabase.validate(c) }
            CatalogDatabase.putMetadata(c,mapOf("schema_version" to "1"))
            CatalogDatabase.validate(c)
        }
        val recalculated=tool.recalculate(db,Path.of("catalog-tool/cultural-centers.tsv"),Path.of("catalog-tool/model.properties"),"legacy-recalc",path("legacy"))
        assertEquals("1",tool.validate(recalculated)["schema_version"])
        val upgraded=tool.enrichCountries(db,countryFixture(temp.root.toPath()),names,COUNTRY_TEST_DATE,"legacy-upgrade",path("upgraded"))
        assertEquals("3",tool.validate(upgraded)["schema_version"])
        val hash=fileHash(db)
        val bad=Files.writeString(path("bad-names.txt"),"truncated")
        assertThrows(IllegalArgumentException::class.java) { tool.enrichCountries(db,countryFixture(temp.root.toPath()),bad,COUNTRY_TEST_DATE,"bad",path("failed")) }
        assertFalse(Files.exists(path("failed"))); assertEquals(hash,fileHash(db))
    }
}
