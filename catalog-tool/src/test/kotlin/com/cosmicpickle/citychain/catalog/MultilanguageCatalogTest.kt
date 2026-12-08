package com.cosmicpickle.citychain.catalog

import com.cosmicpickle.citychain.domain.language.*
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.catalog.CatalogLanguages
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path

class MultilanguageCatalogTest {
    @get:Rule val temp = TemporaryFolder()
    private fun file(name: String, content: String) = Files.writeString(temp.root.toPath().resolve(name), content)
    private val fake get() = com.cosmicpickle.citychain.testing.syntheticCatalogProfile()
    private val registry get() = GameLanguageRegistry(listOf(GameLanguageProfiles.russian,fake))
    private fun configs(): List<ImportLanguageProfile> {
        val ru = ModelSnapshot.load(Path.of("catalog-tool/model.properties"),Path.of("catalog-tool/cultural-centers.tsv"))
        val second = ModelSnapshot.fromBytes(ru.modelBytes,strictUtf8(ru.centerBytes).replace("\nru\t","\nen\t").toByteArray())
        return listOf(ImportLanguageProfile(GameLanguageProfiles.russian,ru,null,COUNTRY_TEST_DATE),
            ImportLanguageProfile(fake,second,null,COUNTRY_TEST_DATE))
    }
    @Test fun excludeByIdentityAndRestore() {
        val header = "geonameId\treason\n"
        val path = file("exclude.tsv", header + "2\tdistrict\n999\tabsent\n")
        val db = build(path,"filtered","Тула")
        assertEquals(listOf(listOf("1")), rows(db,"SELECT cityId FROM city_names WHERE displayName='Тула'"))
        assertTrue(rows(db,"SELECT * FROM city_names WHERE cityId=2").isEmpty())
        assertTrue(rows(db,"SELECT * FROM cities WHERE id=2").isEmpty())
        val report = Files.readString(db.parent.resolve("city-exclusions-report.tsv"))
        assertTrue(report.contains("999\tabsent"))
        assertEquals(fileHash(db),fileHash(build(path,"repeat","Тула")))
        Files.writeString(path,header)
        CatalogDatabase.connect(db,true).use { c ->
            assertThrows(IllegalArgumentException::class.java) {
                CityExclusions.load(path).checkBaseline(c,CatalogDatabase.metadata(c))
            }
        }
        assertTrue(rows(build(path,"restored"),"SELECT * FROM city_names WHERE cityId=2").size >= 2)
        Files.writeString(path,header+"0\tbad")
        assertThrows(IllegalArgumentException::class.java) { build(path,"invalid") }
        assertFalse(Files.exists(temp.root.toPath().resolve("invalid")))
    }

    @Test fun validateExclusionFile() {
        val header = "geonameId\treason\n"
        val path = file("ids","\uFEFF"+header.trimEnd()+"\r\n123\tрайон\r\n")
        assertTrue(CityExclusions.load(path).skip(123,"test"))
        for (text in listOf("", "wrong", header+"1\t ", header+"1\ta\n1\tb", header+"9223372036854775808\ta", header+"1\ta\tb")) {
            Files.writeString(path,text)
            assertThrows(IllegalArgumentException::class.java) { CityExclusions.load(path) }
        }
        Files.write(path,byteArrayOf(-1))
        assertThrows(IllegalArgumentException::class.java) { CityExclusions.load(path) }
        assertThrows(java.io.IOException::class.java) { CityExclusions.load(path.resolveSibling("missing")) }
    }

    private fun build(exclusions: Path = CityExclusions.defaultPath, output: String = "mixed", first: String = "Москва"): Path {
        val cities = (1..3).joinToString("\n") { id -> MutableList(19){""}.also {
            it[0]="$id";it[4]="55";it[5]="37";it[7]="PPLC";it[8]="RU";it[14]="10000"
        }.joinToString("\t") }
        val names = listOf(
            listOf("10","1","ru",first), listOf("11","2","ru","Тула"),
            listOf("20","2","en","Qxxq"),listOf("21","3","en","Xqqx"),
            listOf("22","2","en","Qzzq"),
            listOf("30","8000000","ru","Россия"),listOf("31","8000000","en","Qxxz"),
            listOf("32","8000000","en","Historic","1","","","1")
        ).joinToString("\n") { (it + List(10-it.size){""}).joinToString("\t") }
        return MultilanguageCatalogTool(registry,exclusions).build(file("cities.tsv",cities),file("names.tsv",names),
            countryFixture(temp.root.toPath()),configs(),"mixed-1",temp.root.toPath().resolve(output))
    }
    private fun rows(db: Path, query: String) = CatalogDatabase.connect(db,true).use { c -> c.createStatement().use { s ->
        s.executeQuery(query).use { r -> buildList { while(r.next()) add((1..r.metaData.columnCount).map { r.getString(it) }) } }
    } }

    @Test fun unionAndIndependentNamesCountriesAndMetadata() {
        val db = build()
        CatalogDatabase.connect(db,true).use { c ->
            val metadata = CatalogDatabase.validate(c,registry)
            assertEquals(listOf(GameLanguage.Russian,GameLanguage.English),CatalogLanguages.read(metadata).map { it.language })
            assertEquals(3,CatalogDatabase.count(c,"SELECT COUNT(*) FROM cities").toInt())
            assertEquals(4,CatalogDatabase.count(c,"SELECT COUNT(*) FROM city_names WHERE isCanonical=1").toInt())
            assertEquals(0,CatalogDatabase.count(c,"SELECT COUNT(*) FROM city_names WHERE cityId=3 AND language='ru'").toInt())
            assertEquals(2,CatalogDatabase.count(c,"SELECT COUNT(*) FROM country_names").toInt())
            assertEquals("2",metadata["language.en.count.cities"])
        }
        val exported = Files.createDirectories(Path.of("catalog-tool/build/test-fixtures/catalog"))
        Files.copy(db,exported.resolve("synthetic-mixed.sqlite"),java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        Files.copy(db.parent.resolve("catalog-manifest.json"),exported.resolve("synthetic-mixed-manifest.json"),java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        assertTrue(Files.exists(db.parent.resolve("catalog-manifest.json")))
        assertTrue(Files.exists(db.parent.resolve("en/priority-city-coverage.tsv")))
        assertTrue(Files.readString(db.parent.resolve("en/country-name-candidates.tsv")).contains("historic"))
        val report=Files.readString(db.parent.resolve("en/quality-report.json"))
        val distribution=Regex("\"difficulty_canonical\"\\s*:\\s*\\{([^}]*)}").find(report)!!.groupValues[1]
        assertEquals(2,Regex(":\\s*(\\d+)").findAll(distribution).sumOf { it.groupValues[1].toInt() })
    }

    @Test fun recalculateOnlySecondLanguageAndFailureNeverPublishes() {
        val db=build(); val before=fileHash(db)
        val names=rows(db,"SELECT nameId,cityId,language,displayName,normalizedKey,lastStart,lastEnd FROM city_names ORDER BY nameId")
        val ru=rows(db,"SELECT * FROM city_names WHERE language='ru' ORDER BY nameId")
        val old=configs().last()
        val changed=old.copy(snapshot=ModelSnapshot.fromBytes(strictUtf8(old.snapshot.modelBytes).replace("bonus.pplc=0.5","bonus.pplc=0.9").toByteArray(),old.snapshot.centerBytes))
        val tool=MultilanguageCatalogTool(registry)
        val result=tool.recalculate(db,listOf(changed),"mixed-2",temp.root.toPath().resolve("recalculated"))
        assertEquals(ru,rows(result,"SELECT * FROM city_names WHERE language='ru' ORDER BY nameId"))
        assertNotEquals(rows(db,"SELECT familiarityRank FROM city_names WHERE language='en' ORDER BY nameId"),
            rows(result,"SELECT familiarityRank FROM city_names WHERE language='en' ORDER BY nameId"))
        assertEquals(names,rows(result,"SELECT nameId,cityId,language,displayName,normalizedKey,lastStart,lastEnd FROM city_names ORDER BY nameId"))
        assertEquals(rows(db,"SELECT * FROM cities ORDER BY id"),rows(result,"SELECT * FROM cities ORDER BY id"))
        assertEquals(before,fileHash(db))
        val failed=temp.root.toPath().resolve("failed")
        assertThrows(IllegalStateException::class.java) { tool.recalculate(db,listOf(changed),"mixed-failed",failed) { error("injected transaction failure") } }
        assertFalse(Files.exists(failed));assertEquals(before,fileHash(db))
        val unsupported=temp.root.toPath().resolve("unsupported")
        assertThrows(IllegalArgumentException::class.java) {
            MultilanguageCatalogTool().recalculate(db,listOf(changed),"unsupported",unsupported)
        }
        assertFalse(Files.exists(unsupported))
    }

    @Test fun cliProfileConfigurationAndUnavailableLanguagesAreExplicit() {
        build()
        val configuration=file("profiles.properties","ru.model=catalog-tool/model.properties\nru.centers=catalog-tool/cultural-centers.tsv\nru.countryNamesAsOf=2026-11-12\n")
        val output=temp.root.toPath().resolve("cli-ru")
        val args=arrayOf("build","--languages","ru","--profile-config",configuration.toString(),
            "--cities",temp.root.toPath().resolve("cities.tsv").toString(),
            "--alternate-names",temp.root.toPath().resolve("names.tsv").toString(),
            "--country-info",temp.root.toPath().resolve("countries.tsv").toString(),
            "--catalog-version","cli-1","--output-dir",output.toString())
        val sink=java.io.PrintStream(java.io.ByteArrayOutputStream())
        assertEquals(0,runCli(args,sink,sink));assertTrue(Files.exists(output.resolve("catalog-manifest.json")))
        assertEquals(1,runCli(args+arrayOf("--model","catalog-tool/model.properties"),sink,sink))
        val unsupported=temp.root.toPath().resolve("cli-unsupported")
        assertEquals(1,runCli(args.map { when(it) { "ru" -> "uk"; output.toString() -> unsupported.toString();else -> it } }.toTypedArray(),sink,sink))
        assertFalse(Files.exists(unsupported))
        val noCenters=configs().first().snapshot
        assertThrows(IllegalArgumentException::class.java) { ImportLanguageProfile(fake,noCenters,null,COUNTRY_TEST_DATE) }
    }
}
