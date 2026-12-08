package com.cosmicpickle.citychain.catalog

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class PriorityAuditTest {
    @get:Rule val temp = TemporaryFolder()
    private fun load(cities: List<String>, names: List<String>): QualityReport {
        val directory = temp.root.toPath()
        val cityFile = Files.writeString(directory.resolve("cities.txt"), cities.joinToString("\n"))
        val nameFile = Files.writeString(directory.resolve("names.txt"), names.joinToString("\n"))
        return QualityReport("test").also { Importer(it).load(cityFile, nameFile, null) }
    }

    @Test fun inventorySurvivesEarlyCityAndNameRejections() {
        val cities = listOf(priorityCity(code="PPLC"), priorityCity("2",lat="NaN"), priorityCity("3",country="x"),
            priorityCity("bad"), priorityCity("5").split('\t').take(8).joinToString("\t")) + (6..12).map { priorityCity(it.toString()) }
        val names = listOf(priorityName(),priorityName("20","2"),priorityName("30","3"),priorityName("50","5"),
            priorityName("60","6",language="en"),priorityName("70","7",historic="1"),priorityName("bad","8"),
            "90\t9\tru\tBroken",priorityName("100","10",preferred="bad"),priorityName("110","11",display="ьъый"),
            priorityName("120","12",display="Paris"),"bad",priorityName("9990","999"))
        val report = load(cities, names)
        val audit = report.priorityAudit
        assertEquals(12, audit.cities.size)
        assertEquals(1, audit.cities.count { it.included })
        val expected = mapOf("2" to "cities.bad_coordinates", "3" to "cities.bad_attributes", "bad" to "cities.bad_id",
            "5" to "cities.bad_fields", "6" to "no_ru_candidates", "7" to "all_ru_candidates_rejected")
        expected.forEach { (id, reason) -> assertEquals(id, reason, audit.cities.single { it.rawId == id }.reason) }
        for (id in listOf("2","3","5")) assertEquals("parent_city_rejected", audit.cities.single { it.rawId == id }.names.single().reason)
        assertEquals("names.bad_id", audit.cities.single { it.rawId == "8" }.names.single().reason)
        assertEquals("names.bad_fields", audit.cities.single { it.rawId == "9" }.names.single().reason)
        assertEquals("names.bad_flags", audit.cities.single { it.rawId == "10" }.names.single().reason)
        assertEquals("names.no_playable_letter", audit.cities.single { it.rawId == "11" }.names.single().reason)
        assertEquals("names.invalid_name", audit.cities.single { it.rawId == "12" }.names.single().reason)
        assertFalse(audit.cities.any { it.rawId == "999" })
        val directory = Files.createDirectory(temp.root.toPath().resolve("audit"))
        audit.write(directory)
        assertTrue(Files.readString(directory.resolve(PriorityAudit.EXCLUSIONS)).contains("Недопустимые координаты"))
        assertEquals(13, Files.readAllLines(directory.resolve(PriorityAudit.COVERAGE)).size)
    }

    @Test fun completeFileExceedsSampleLimitAndTracesMergedNames() {
        val names = listOf(priorityName(), priorityName("11",display="Орёл"),priorityName("12",display="Орел",preferred="1")) +
            (100..249).map { priorityName(it.toString(),display="Историческое",historic="1") }
        val first = load(listOf(priorityCity()), names)
        assertEquals(100, first.examples.getValue("names.historic").size)
        val city = first.priorityAudit.cities.single()
        assertEquals(153, city.names.size)
        assertEquals(150, city.names.count { it.outcome == "excluded" })
        assertEquals(2, city.names.count { it.outcome == "accepted" })
        val merged = city.names.single { it.outcome == "merged" }
        assertEquals(11L, merged.id); assertEquals(12L, merged.retainedId)
        assertTrue(first.priorityAudit.summary()["coverage_complete"] as Boolean)
        val out1 = Files.createDirectory(temp.root.toPath().resolve("one"))
        val out2 = Files.createDirectory(temp.root.toPath().resolve("two"))
        first.priorityAudit.write(out1)
        load(listOf(priorityCity()), names).priorityAudit.write(out2)
        for (file in listOf(PriorityAudit.EXCLUSIONS, PriorityAudit.COVERAGE)) assertEquals(Files.readString(out1.resolve(file)), Files.readString(out2.resolve(file)))
        val issues = Files.readAllLines(out1.resolve(PriorityAudit.EXCLUSIONS))
        assertEquals(152, issues.size) // header + 150 excluded + one merged
        assertEquals(150, issues.count { it.contains("\tnames.historic\t") })
        assertEquals(1, issues.count { it.contains("\tduplicate_normalized_key\t") })
    }

    @Test fun emptyFilesAndReversibleEscaping() {
        val report = load(listOf(priorityCity(code="PPL")), listOf(priorityName()))
        val directory = Files.createDirectory(temp.root.toPath().resolve("empty"))
        report.priorityAudit.write(directory)
        assertEquals(1, Files.readAllLines(directory.resolve(PriorityAudit.EXCLUSIONS)).size)
        assertEquals(1, Files.readAllLines(directory.resolve(PriorityAudit.COVERAGE)).size)
        assertEquals("a\\\\t\\t\\r\\nЯ", priorityTsvEscape("a\\t\t\r\nЯ"))
    }
}
