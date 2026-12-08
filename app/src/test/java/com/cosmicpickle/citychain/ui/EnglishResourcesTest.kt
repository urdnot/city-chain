package com.cosmicpickle.citychain.ui

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class EnglishResourcesTest {
    @Test fun allProductionKeysAndFormatArgumentsHaveEnglishTranslations() {
        val resources = listOf(File("src/main/res"), File("app/src/main/res")).first { it.isDirectory }
        fun strings(folder: String): Map<String, String> {
            val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(resources, "$folder/strings.xml")).getElementsByTagName("string")
            return (0 until nodes.length).associate { index -> val node = nodes.item(index); node.attributes.getNamedItem("name").nodeValue to node.textContent }
        }
        val ru = strings("values"); val en = strings("values-en")
        assertEquals(ru.keys, en.keys)
        val placeholder = Regex("%[0-9]+\\\$[sd]")
        ru.forEach { (key, text) ->
            assertTrue(key, en.getValue(key).isNotBlank())
            assertEquals(key, placeholder.findAll(text).map { it.value }.toList(), placeholder.findAll(en.getValue(key)).map { it.value }.toList())
        }
    }
}
