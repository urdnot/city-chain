package com.cosmicpickle.citychain.catalog

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path

internal fun priorityCity(id: String = "1", code: String = "PPLA", lat: String = "55.75", country: String = "RU"): String {
    val fields = MutableList(19) { "" }
    fields[0] = id; fields[1] = "Source $id"; fields[4] = lat; fields[5] = "37.61"
    fields[6] = "P"; fields[7] = code; fields[8] = country; fields[14] = "100000"
    return fields.joinToString("\t")
}
internal fun priorityName(id: String = "10", cityId: String = "1", display: String = "Москва", preferred: String = "",
    short: String = "", colloquial: String = "", historic: String = "", from: String = "", to: String = "", language: String = "ru") =
    listOf(id,cityId,language,display,preferred,short,colloquial,historic,from,to).joinToString("\t")

class PriorityImportTest {
    @get:Rule val temp = TemporaryFolder()
    private fun load(cities: List<String>, names: List<String>): ImportedCatalog {
        val cityFile = temp.root.toPath().resolve("cities.txt")
        val nameFile = temp.root.toPath().resolve("names.txt")
        Files.writeString(cityFile, cities.joinToString("\n")); Files.writeString(nameFile, names.joinToString("\n"))
        return Importer(QualityReport("test")).load(cityFile, nameFile, null)
    }

    @Test fun priorityMatrixAndCanonicalOrder() {
        for (code in listOf("PPLC","PPLA","PPLA2","PPLA3","PPLA4","PPLA5","PPL")) {
            val names = listOf(priorityName(), priorityName("11", display="Ереван", preferred="1", from="1936"),
                priorityName("12", display="Эривань", historic="1", to="1936"), priorityName("13",display="Столица",colloquial="1"),
                priorityName("14",display="Городок",to="not-a-date"), priorityName("15",display="Орёл"),
                priorityName("16",display="Орел"), priorityName("17",display="Мск", short="1"))
            val result = load(listOf(priorityCity(code=code)), names)
            val expected = if (code in listOf("PPLC","PPLA")) setOf(10L,11L,13L,14L,15L,17L) else setOf(10L,15L,17L)
            assertEquals(code, expected, result.names.map { it.id }.toSet())
            assertEquals(if (isPriorityCity(code)) 11L else 10L, result.names.single { it.canonical }.id)
            assertEquals(result.names, load(listOf(priorityCity(code=code)), names.reversed()).names)
        }
    }

    @Test fun priorityDoesNotBypassFlagsLanguageOrGameRules() {
        val names = listOf(priorityName(), priorityName("11",display="Paris"), priorityName("12",display="ьъый"),
            priorityName("13",display="Деревня",preferred="true"), priorityName("14",language="en"),
            priorityName("15",display="Старое",historic="1",preferred="1",colloquial="1",from="before",to="after"))
        assertEquals(listOf(10L), load(listOf(priorityCity()), names).names.map { it.id })
    }
}
