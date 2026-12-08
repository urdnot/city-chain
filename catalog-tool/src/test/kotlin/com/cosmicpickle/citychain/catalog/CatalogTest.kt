package com.cosmicpickle.citychain.catalog

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection

class CatalogTest {
    @get:Rule val temp = TemporaryFolder()
    private val centers = Path.of("catalog-tool/cultural-centers.tsv")
    private val model = Path.of("catalog-tool/model.properties")
    private val tool = CatalogTool()
    private fun path(name: String) = temp.root.toPath().resolve(name)
    private fun source(name: String, text: String): Path = Files.writeString(path(name), text)
    private fun city(id: Long = 1, population: String = "3066", lat: String = "55.7558", country: String = "RU", code: String = "PPLA"): String {
        val f = MutableList(19) { "" }
        f[0]="$id"; f[1]="Source"; f[4]=lat; f[5]="37.6173"; f[6]="P"; f[7]=code; f[8]=country; f[14]=population
        return f.joinToString("\t")
    }
    private fun name(id: Long = 10, city: Long = 1, display: String = "Москва", language: String = "ru", preferred: String = "", short: String = "", colloquial: String = "", historic: String = "", from: String = "", to: String = "") =
        listOf("$id","$city",language,display,preferred,short,colloquial,historic,from,to).joinToString("\t")
    private fun imported(cities: List<String>, names: List<String>, report: QualityReport = QualityReport("test"), overrides: Path? = null): ImportedCatalog =
        Importer(report).load(source("cities.txt", cities.joinToString("\n")), source("names.txt", names.joinToString("\n")), overrides)
    private fun build(output: String = "release", cities: List<String> = listOf(city(),city(2,"0")), names: List<String> = listOf(name(),name(11,1,"Москова"),name(12,2,"Москва"))): Path =
        tool.build(source("cities.txt",cities.joinToString("\n")),source("names.txt",names.joinToString("\n")),centers,model,null,"fixture-v1",path(output),countryFixture(temp.root.toPath()),COUNTRY_TEST_DATE)
    private fun rows(connection: Connection, sql: String): List<List<String?>> = connection.createStatement().use { s -> s.executeQuery(sql).use { r ->
        buildList { while(r.next()) add((1..r.metaData.columnCount).map { r.getString(it) }) }
    } }
    private fun snapshot(db: Path, includeRanks: Boolean = true): List<List<String?>> = CatalogDatabase.connect(db,true).use { c ->
        rows(c,"SELECT * FROM cities ORDER BY id") + rows(c,if(includeRanks) "SELECT * FROM city_names ORDER BY nameId" else "SELECT nameId,cityId,language,displayName,normalizedKey,firstLetter,lastLetter,lastStart,lastEnd,isCanonical FROM city_names ORDER BY nameId")
    }

    @Test fun smallPopulationFallbackAndUnknownStatusPreserved() {
        val report=QualityReport("test")
        val catalog = imported(listOf(city(),city(2,"0"),city(3,"-1"),city(4,""),city(5,"bad"),city(6,"1",code="UNKNOWN")), (1L..6L).map { name(it+10,it) }, report)
        assertEquals(3066L,catalog.cities.first().population)
        assertEquals(listOf(5000L,5000L,5000L,5000L), catalog.cities.drop(1).take(4).map { it.population })
        assertEquals("UNKNOWN",catalog.cities.last().featureCode)
        assertEquals(4L,report.counters["cities.population_fallback"])
    }
    @Test fun invalidCitiesAndMissingRuAreCounted() {
        val report=QualityReport("test")
        val catalog=imported(listOf(city(),city(2,lat="NaN"),city(3,country="x"),city(4),"bad"),listOf(name(),name(11,4,language="en")),report)
        assertEquals(listOf(1L),catalog.cities.map { it.id })
        listOf("cities.bad_coordinates","cities.bad_attributes","cities.bad_fields","cities.no_usable_ru").forEach { assertEquals(1L,report.counters[it]) }
    }
    @Test fun flagsDatesAndInvalidNamesAreFiltered() {
        val report=QualityReport("test")
        val catalog=imported(listOf(city(code="PPL")),listOf(name(),name(11,historic="1"),name(12,colloquial="1"),name(13,from="1900"),name(14,to="2020"),name(15,preferred="true"),name(16,display="Paris"),name(17,display="ьъый"),name(18,short="1",display="Мск"),name(19,city=999),name(20,language="en"),"bad"),report)
        assertEquals(setOf(10L,18L),catalog.names.map { it.id }.toSet())
        assertEquals(2L,report.counters["names.dated"])
        listOf("names.historic","names.colloquial","names.bad_flags","names.invalid_name","names.no_playable_letter","names.outside_cities","names.other_language","names.bad_fields").forEach { assertEquals(it,1L,report.counters[it]) }
    }
    @Test fun canonicalDedupHomonymsAndOrderAreStable() {
        val cities=listOf(city(),city(2))
        val names=listOf(name(20,display="Орёл"),name(21,display="Орел",preferred="1"),name(22,display="Москва",preferred="1",short="1"),name(23,display="Тула",preferred="1"),name(24,2,"Тула"))
        val first=imported(cities,names)
        val second=imported(cities.reversed(),names.reversed())
        assertEquals(first.cities.map { it.copy(sourceLine=0) },second.cities.map { it.copy(sourceLine=0) }); assertEquals(first.names.map { it.copy(sourceLine=0) },second.names.map { it.copy(sourceLine=0) })
        assertEquals(21L,first.names.single { it.cityId==1L && it.canonical }.id)
        assertFalse(first.names.any { it.id==20L })
        assertEquals(2,first.names.count { it.parsed.key=="тула" })
    }
    @Test fun unshortPreferredWinsBeforeId() {
        val catalog=imported(listOf(city()),listOf(name(1,display="Тула",preferred="1",short="1"),name(2,display="Москва",preferred="1")))
        assertEquals(2L,catalog.names.single { it.canonical }.id)
    }
    @Test fun decomposedDisplayAndUtf16RangeArePreserved() {
        val display="  Орeл" // Latin e is deliberately invalid.
        assertNull(parseName(display))
        val raw="  Орё\u043bь "
        val catalog=imported(listOf(city()),listOf(name(display=raw),name(11,display="Орeл")))
        val n=catalog.names.single()
        assertEquals(raw,n.display); assertEquals("орель",n.parsed.key)
        val decomposed="Орё\u043bе\u0308"
        val parsed=parseName(decomposed)!!
        assertEquals(decomposed.length,parsed.end); assertEquals(2,parsed.end-parsed.start)
    }
    @Test fun overridesAreAuditedAndValidated() {
        val overrides=source("overrides.tsv","alternateNameId\tcityId\tdisplayName\treason\n10\t1\tМосква\tПроверено\n")
        val report=QualityReport("test")
        val catalog=imported(listOf(city()),listOf(name(display="Moscow")),report,overrides)
        assertEquals("Москва",catalog.names.single().display); assertEquals(10L,catalog.names.single().id)
        assertEquals(1,report.corrections.size)
        Files.writeString(overrides,"alternateNameId\tcityId\tdisplayName\treason\n99\t1\tМосква\tПричина\n")
        assertThrows(IllegalArgumentException::class.java) { imported(listOf(city()),listOf(name()),overrides=overrides) }
        Files.writeString(overrides,"alternateNameId\tcityId\tdisplayName\treason\n10\t2\tМосква\tПричина\n")
        assertThrows(IllegalArgumentException::class.java) { imported(listOf(city()),listOf(name()),overrides=overrides) }
        Files.writeString(overrides,"alternateNameId\tcityId\tdisplayName\treason\n10\t1\tМосква\t\n")
        assertThrows(IllegalArgumentException::class.java) { imported(listOf(city()),listOf(name()),overrides=overrides) }
    }
    @Test fun duplicateIdsEmptyOutputAndEncodingFail() {
        assertThrows(IllegalArgumentException::class.java) { imported(listOf(city(),city()),listOf(name())) }
        assertThrows(IllegalArgumentException::class.java) { imported(listOf(city()),listOf(name(),name())) }
        assertThrows(IllegalArgumentException::class.java) { imported(listOf(city()),listOf(name(language="en"))) }
        val bad=Files.write(path("utf8.txt"),byteArrayOf(0xc3.toByte(),0x28))
        assertThrows(java.nio.charset.MalformedInputException::class.java) { Importer(QualityReport("test")).load(bad,source("ok.txt",name()),null) }
    }
    @Test fun completeBuildMetadataReportAndDeterminism() {
        val first=build(); val second=build("repeat")
        assertEquals(snapshot(first),snapshot(second))
        assertEquals(tool.validate(first),tool.validate(second))
        val metadata=tool.validate(first)
        assertEquals(fileHash(path("cities.txt")),metadata["source_cities_sha256"])
        assertEquals(fileHash(path("names.txt")),metadata["source_names_sha256"])
        val report=Files.readString(first.parent.resolve("quality-report.json"))
        val distribution = Regex("\"difficulty_canonical\"\\s*:\\s*\\{([^}]*)}").find(report)!!.groupValues[1]
        assertEquals(listOf("1","2","3"), Regex("\"(\\d+)\"").findAll(distribution).map { it.groupValues[1] }.toList())
        assertTrue(report.contains("idx_city_names_lookup")); assertTrue(report.contains("idx_city_names_ai")); assertTrue(report.contains("idx_city_names_unique"))
        assertEquals(2,Files.readAllLines(first.parent.resolve("population-fallbacks.tsv")).size)
        assertFalse(Files.exists(Path.of("$first-wal")))
        CatalogDatabase.connect(first,true).use { c -> assertEquals(2L,CatalogDatabase.count(c,"SELECT COUNT(*) FROM cities")); assertEquals(3L,CatalogDatabase.count(c,"SELECT COUNT(*) FROM city_names")) }
    }
    @Test fun sqlConstraintsRejectInvalidDataAndAllowDifficultyThree() {
        val db=build()
        CatalogDatabase.connect(db).use { c ->
            listOf("UPDATE city_names SET difficulty=4", "UPDATE city_names SET familiarityRank=2", "UPDATE city_names SET lastEnd=lastStart", "UPDATE city_names SET cityId=999", "UPDATE city_names SET isCanonical=1 WHERE nameId=11", "UPDATE city_names SET normalizedKey='москва' WHERE nameId=11").forEach { sql ->
                assertThrows(java.sql.SQLException::class.java) { c.createStatement().use { it.executeUpdate(sql) } }
            }
            c.createStatement().use { it.executeUpdate("UPDATE city_names SET difficulty=3,familiarityRank=0.05") }
            assertEquals(3L,CatalogDatabase.count(c,"SELECT COUNT(*) FROM city_names WHERE difficulty=3"))
        }
    }
    @Test fun validateRejectsEachBrokenInvariant() {
        val mutations=listOf("UPDATE city_names SET normalizedKey='wrong' WHERE nameId=10", "UPDATE city_names SET firstLetter='a' WHERE nameId=10", "UPDATE city_names SET lastLetter='я' WHERE nameId=10", "UPDATE city_names SET lastEnd=999 WHERE nameId=10", "UPDATE city_names SET displayName='Paris' WHERE nameId=10", "UPDATE city_names SET isCanonical=0 WHERE nameId=10", "UPDATE city_names SET familiarityRank=0.9 WHERE nameId=11", "UPDATE city_names SET difficulty=3 WHERE cityId=1", "UPDATE catalog_metadata SET value='999' WHERE key='schema_version'", "DELETE FROM catalog_metadata WHERE key='license'", "DROP INDEX idx_city_names_lookup", "UPDATE cities SET featureCode='' WHERE id=1")
        mutations.forEachIndexed { index,sql ->
            val db=build("broken-$index")
            CatalogDatabase.connect(db).use { c -> c.createStatement().use { it.execute(sql) } }
            assertThrows("Mutation: $sql",Exception::class.java) { tool.validate(db) }
        }
    }
    @Test fun validateRejectsOrphanAndDuplicateKeysAndMissingDatabase() {
        val db=build()
        CatalogDatabase.connect(db).use { c -> c.createStatement().use { s -> s.execute("PRAGMA foreign_keys=OFF"); s.execute("UPDATE city_names SET cityId=999 WHERE nameId=12") } }
        assertThrows(Exception::class.java) { tool.validate(db) }
        assertThrows(Exception::class.java) { tool.validate(path("missing.sqlite")) }
        assertFalse(Files.exists(path("missing.sqlite")))
    }
    @Test fun recalculateWithoutSourcesPreservesEveryNonModelColumn() {
        val db=build(); val originalHash=fileHash(db); val originalData=snapshot(db,false)
        Files.delete(path("cities.txt")); Files.delete(path("names.txt"))
        val changed=source("changed.properties",Files.readString(model).replace("weight.status=0.35","weight.status=0.0").replace("weight.distance=0.20","weight.distance=0.0").replace("weight.population=0.45","weight.population=1.0"))
        val updated=tool.recalculate(db,centers,changed,"fixture-v2",path("recalculated"))
        assertEquals(originalData,snapshot(updated,false)); assertEquals(originalHash,fileHash(db))
        assertEquals("fixture-v1",tool.validate(updated)["parent_catalog_version"])
        assertEquals(tool.validate(db)["source_names_sha256"],tool.validate(updated)["source_names_sha256"])
        CatalogDatabase.connect(updated,true).use { c -> assertEquals(3L,CatalogDatabase.count(c,"SELECT COUNT(*) FROM city_names WHERE difficulty=3 AND familiarityRank=0")) }
        assertFalse(Files.exists(Path.of("$updated-wal")))
    }
    @Test fun legacyToV4PreservesCountriesNamesSchemaAndSourceAndRejectsAlgorithmSpoofing() {
        val db = build(cities = listOf(city(code="PPLC"), city(2,code="PPLA")))
        val current = ModelSnapshot.load(model, centers)
        val legacyBytes = current.modelBytes.toString(Charsets.UTF_8).lineSequence()
            .filterNot { it.startsWith("bonus.pplc=") }.joinToString("\n")
            .replace("difficulty.easy=0.675", "difficulty.easy=0.6").toByteArray()
        val legacy = ModelSnapshot.fromBytes(legacyBytes, current.centerBytes, LEGACY_ALGORITHM_VERSION)
        CatalogDatabase.connect(db).use { c ->
            val meta = CatalogDatabase.metadata(c) + mapOf("algorithm_version" to LEGACY_ALGORITHM_VERSION,
                "generator_version" to "catalog-tool-3", "model_config" to strictUtf8(legacyBytes), "model_sha256" to digestHex(legacyBytes))
            CatalogDatabase.recalculate(c, legacy.model, meta)
            c.createStatement().use { it.execute("INSERT INTO country_names VALUES ('RU','ru','Россия')") }
        }
        assertEquals(LEGACY_ALGORITHM_VERSION, tool.validate(db)["algorithm_version"])
        val sourceHash = fileHash(db)
        val oldData = snapshot(db, false)
        fun ddl(path: Path) = CatalogDatabase.connect(path,true).use { rows(it,"SELECT type,name,sql FROM sqlite_master WHERE name NOT LIKE 'sqlite_%' ORDER BY type,name") }
        val originalDdl = ddl(db)
        Files.delete(path("cities.txt")); Files.delete(path("names.txt"))
        val updated = tool.recalculate(db,centers,model,"bonus-v4",path("bonus-v4"))
        assertEquals(sourceHash,fileHash(db)); assertEquals(oldData,snapshot(updated,false)); assertEquals(originalDdl,ddl(updated))
        assertEquals(sourceHash,tool.validate(updated)["source_catalog_sha256"])
        assertEquals("fixture-v1",tool.validate(updated)["parent_catalog_version"])
        assertEquals(ALGORITHM_VERSION,tool.validate(updated)["algorithm_version"])
        CatalogDatabase.connect(updated,true).use { c ->
            assertEquals(listOf(listOf("RU","ru","Россия")),rows(c,"SELECT * FROM country_names"))
            assertEquals(2L,CatalogDatabase.count(c,"SELECT COUNT(*) FROM city_names WHERE cityId=1 AND difficulty=1"))
            assertEquals(1L,CatalogDatabase.count(c,"SELECT COUNT(DISTINCT familiarityRank) FROM city_names WHERE cityId=1"))
            assertEquals(.775,rows(c,"SELECT familiarityRank FROM city_names WHERE nameId=10").single().single()!!.toDouble(),1e-15)
        }
        CatalogDatabase.connect(db).use { c -> c.createStatement().use { it.execute("UPDATE catalog_metadata SET value='$ALGORITHM_VERSION' WHERE key='algorithm_version'") } }
        assertThrows(IllegalArgumentException::class.java) { tool.validate(db) }
        CatalogDatabase.connect(updated).use { c -> c.createStatement().use { it.execute("UPDATE catalog_metadata SET value='$LEGACY_ALGORITHM_VERSION' WHERE key='algorithm_version'") } }
        assertThrows(IllegalArgumentException::class.java) { tool.validate(updated) }
    }
    @Test fun failedRecalculationRollsBackAndDoesNotPublish() {
        val db=build(); val originalHash=fileHash(db)
        assertThrows(IllegalStateException::class.java) { tool.recalculate(db,centers,model,"v2",path("failed")) { error("Injected failure") } }
        assertEquals(originalHash,fileHash(db)); assertFalse(Files.exists(path("failed")))
        val incomplete=Files.list(temp.root.toPath()).use { paths -> paths.filter { it.fileName.toString().startsWith(".failed.incomplete-") }.findFirst().get() }
        assertEquals(snapshot(db),snapshot(incomplete.resolve("cities-ru.sqlite")))
        assertEquals(tool.validate(db),tool.validate(incomplete.resolve("cities-ru.sqlite")))
    }
    @Test fun invalidOutputConfigAndIncompatibleRecalculationAreSafe() {
        val db=build(); val hash=fileHash(db)
        assertThrows(Exception::class.java) { build() }
        assertThrows(Exception::class.java) { tool.recalculate(db,centers,model,"v2",db.parent) }
        assertThrows(Exception::class.java) { tool.recalculate(db,centers,model,"fixture-v1",path("same-version")) }
        val badModel=source("bad.properties","wrong=1")
        assertThrows(Exception::class.java) { tool.recalculate(db,centers,badModel,"v2",path("bad-config")) }
        assertFalse(Files.exists(path("bad-config"))); assertEquals(hash,fileHash(db))
        CatalogDatabase.connect(db).use { c -> c.createStatement().use { it.execute("UPDATE catalog_metadata SET value='99' WHERE key='schema_version'") } }
        assertThrows(Exception::class.java) { tool.recalculate(db,centers,model,"v2",path("incompatible")) }
    }
    @Test fun cliHelpArgumentsExitCodesAndSuccessfulValidate() {
        val out=ByteArrayOutputStream(); val err=ByteArrayOutputStream()
        val stdout=PrintStream(out); val stderr=PrintStream(err)
        assertEquals(0,runCli(arrayOf("--help"),stdout,stderr)); assertTrue(out.toString().contains("recalculate"))
        listOf(emptyArray<String>(),arrayOf("unknown"),arrayOf("build"),arrayOf("validate","--wrong","x"),arrayOf("validate","--input","x","--input","y"),arrayOf("validate","--input")).forEach { assertEquals(1,runCli(it,stdout,stderr)) }
        val db=build()
        assertEquals(0,runCli(arrayOf("validate","--input",db.toString()),stdout,stderr))
        assertEquals(1,runCli(arrayOf("validate","--input",path("missing").toString()),stdout,stderr))
    }
    @Test fun readOnlySourceConnectionAndInvalidOutputParent() {
        val db=build()
        CatalogDatabase.connect(db,true).use { c ->
            assertThrows(java.sql.SQLException::class.java) { c.createStatement().use { it.execute("DELETE FROM cities") } }
        }
        val parentFile=source("not-a-directory","keep")
        assertThrows(Exception::class.java) { tool.recalculate(db,centers,model,"v2",parentFile.resolve("output")) }
        assertEquals("keep",Files.readString(parentFile))
        val sourceHash=fileHash(db)
        assertThrows(Exception::class.java) {
            tool.build(path("cities.txt"),source("invalid-utf8-names", "bad"),centers,model,null,"bad",path("empty-output"),countryFixture(temp.root.toPath()),COUNTRY_TEST_DATE)
        }
        assertFalse(Files.exists(path("empty-output")))
        assertEquals(sourceHash,fileHash(db))
    }
    @Test fun recalculationSnapshotIncludesUncheckpointedWal() {
        val db=build()
        CatalogDatabase.connect(db).use { live ->
            live.createStatement().use { s ->
                s.execute("PRAGMA journal_mode=WAL")
                s.execute("PRAGMA wal_autocheckpoint=0")
                s.execute("UPDATE catalog_metadata SET value='fixture-wal' WHERE key='catalog_version'")
            }
            assertTrue(Files.exists(Path.of("$db-wal")))
            val updated=tool.recalculate(db,centers,model,"v2",path("wal-snapshot"))
            assertEquals("fixture-wal",tool.validate(updated)["parent_catalog_version"])
            assertEquals(snapshot(db),snapshot(updated))
            assertFalse(Files.exists(Path.of("$updated-wal")))
        }
    }
}
