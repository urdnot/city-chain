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

class PriorityReleaseTest {
    @get:Rule val temp = TemporaryFolder()
    private val model = Path.of("catalog-tool/model.properties")
    private val centers = Path.of("catalog-tool/cultural-centers.tsv")
    private val tool = CatalogTool()
    private fun build(label: String = "candidate", cities: List<String> = listOf(priorityCity(code="PPLC")),
        names: List<String> = listOf(priorityName(), priorityName("11",display="Москова",historic="1")),
        beforeReport: (Path, Connection) -> Unit = { _, _ -> }): Path {
        val cityFile = Files.writeString(temp.root.toPath().resolve("cities.txt"), cities.joinToString("\n"))
        val nameFile = Files.writeString(temp.root.toPath().resolve("names.txt"), names.joinToString("\n"))
        return tool.build(cityFile, nameFile, centers, model, null, label, temp.root.toPath().resolve(label), countryFixture(temp.root.toPath()), COUNTRY_TEST_DATE, beforeReport)
    }

    @Test fun completeCoverageCanHaveExcludedAliasesAndPolicyProvenance() {
        val db = build()
        val metadata = tool.validate(db)
        assertEquals(IMPORT_POLICY_VERSION, metadata["import_policy_version"])
        assertEquals("catalog-tool-4", metadata["generator_version"])
        assertEquals("3", metadata["schema_version"])
        val directory = db.parent
        val report = Files.readString(directory.resolve("quality-report.json"))
        assertTrue(report.contains("\"coverage_complete\": true"))
        assertTrue(report.contains("\"rejected_names\": 1"))
        assertTrue(report.contains(fileHash(directory.resolve(PriorityAudit.EXCLUSIONS))))
        assertTrue(Files.readString(directory.resolve(PriorityAudit.EXCLUSIONS)).contains("\tnames.historic\t"))
        assertEquals(fileHash(db), Files.readString(directory.resolve("database.sha256")).substringBefore(' '))
        assertTrue(Files.readString(directory.resolve("quality-report.md")).contains("разговорные имена принимаются"))
    }

    @Test fun incompleteCoverageReconcilesAndCliReportsMissing() {
        val db = build(cities=listOf(priorityCity(code="PPLC"), priorityCity("2")), names=listOf(priorityName(), priorityName("20","2",language="en")))
        val coverage = Files.readAllLines(db.parent.resolve(PriorityAudit.COVERAGE)).drop(1).map { it.split('\t') }
        assertEquals(setOf("1","2"), coverage.map { it[0] }.toSet())
        assertEquals("true", coverage.single { it[0] == "1" }[5])
        assertEquals("no_ru_candidates", coverage.single { it[0] == "2" }[12])
        assertTrue(Files.readString(db.parent.resolve("quality-report.json")).contains("\"coverage_complete\": false"))
        val out = ByteArrayOutputStream()
        val err = ByteArrayOutputStream()
        val code = runCli(arrayOf("build", "--cities", temp.root.toPath().resolve("cities.txt").toString(), "--alternate-names",
            temp.root.toPath().resolve("names.txt").toString(), "--centers", centers.toString(), "--model", model.toString(),
            "--country-info", countryFixture(temp.root.toPath()).toString(), "--country-names-as-of", COUNTRY_TEST_DATE.toString(), "--catalog-version", "cli", "--output-dir", temp.root.toPath().resolve("cli").toString()), PrintStream(out), PrintStream(err))
        assertEquals(err.toString(), 0, code)
        assertTrue(out.toString().contains("PPLA: 0/1, missing=1"))
        assertTrue(out.toString().contains("coverage_complete=false"))
    }

    @Test fun identityMismatchWithEqualCountCannotPublish() {
        val failure = assertThrows(IllegalArgumentException::class.java) {
            build(label="mismatch", beforeReport = { _, db ->
                val before = CatalogDatabase.count(db,"SELECT COUNT(*) FROM cities")
                db.createStatement().use { s ->
                    s.execute("PRAGMA foreign_keys=OFF")
                    s.execute("UPDATE cities SET id=999 WHERE id=1")
                    s.execute("UPDATE city_names SET cityId=999 WHERE cityId=1")
                }
                assertEquals(before, CatalogDatabase.count(db,"SELECT COUNT(*) FROM cities"))
            })
        }
        assertTrue(failure.message!!.contains("identity mismatch"))
        assertFalse(Files.exists(temp.root.toPath().resolve("mismatch")))
        Files.list(temp.root.toPath()).use { paths ->
            val incomplete = paths.filter { it.fileName.toString().startsWith(".mismatch.incomplete-") }.findFirst().get()
            assertTrue(Files.exists(incomplete.resolve("priority-city-exclusions.partial.tsv")))
        }
    }

    @Test fun auditWriteFailureAndBadUtf8DoNotPublish() {
        assertThrows(Exception::class.java) {
            build(label="write-failed", beforeReport = { directory, _ -> Files.createDirectory(directory.resolve(PriorityAudit.EXCLUSIONS)); Unit })
        }
        assertFalse(Files.exists(temp.root.toPath().resolve("write-failed")))
        val cityFile = Files.writeString(temp.root.toPath().resolve("valid-cities.txt"), priorityCity())
        val namesFile = Files.write(temp.root.toPath().resolve("invalid-names.txt"), byteArrayOf(0xff.toByte()))
        assertThrows(Exception::class.java) { tool.build(cityFile,namesFile,centers,model,null,"utf-failed",temp.root.toPath().resolve("utf-failed"),countryFixture(temp.root.toPath()),COUNTRY_TEST_DATE) }
        assertFalse(Files.exists(temp.root.toPath().resolve("utf-failed")))
        Files.list(temp.root.toPath()).use { paths ->
            val incomplete = paths.filter { it.fileName.toString().startsWith(".utf-failed.incomplete-") }.findFirst().get()
            assertTrue(Files.readString(incomplete.resolve("priority-city-exclusions.partial.tsv")).contains("audit_incomplete"))
        }
    }

    @Test fun recalculationRetainsPolicyWithoutPretendingToReimport() {
        val db = build()
        val updated = tool.recalculate(db,centers,model,"recalc",temp.root.toPath().resolve("recalc"))
        assertEquals(IMPORT_POLICY_VERSION, tool.validate(updated)["import_policy_version"])
        assertTrue(Files.readString(updated.parent.resolve("quality-report.json")).contains("\"evaluated\": false"))
        assertFalse(Files.exists(updated.parent.resolve(PriorityAudit.COVERAGE)))
        CatalogDatabase.connect(db).use { c -> c.createStatement().use { s ->
            s.execute("DELETE FROM catalog_metadata WHERE key='import_policy_version'")
            s.execute("UPDATE catalog_metadata SET value='catalog-tool-1' WHERE key='generator_version'")
        } }
        assertNull(tool.validate(db)["import_policy_version"])
        val legacy = tool.recalculate(db,centers,model,"legacy-recalc",temp.root.toPath().resolve("legacy-recalc"))
        assertNull(tool.validate(legacy)["import_policy_version"])
        assertTrue(Files.readString(legacy.parent.resolve("quality-report.md")).contains("Legacy-политика"))
    }
}
