package com.cosmicpickle.citychain.ui

import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class EnglishResourcesTest {
    private val resources = listOf(File("src/main/res"), File("app/src/main/res")).first { it.isDirectory }
    private val placeholder = Regex("%\\d+\\$[a-zA-Z]")

    private fun read(folder: String): Map<String, Map<String, String>> {
        val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        val result = mutableMapOf<String, Map<String, String>>()
        for (file in listOf("strings.xml", "statistics.xml", "milestones.xml")) {
            val nodes = parser.parse(File(resources, "$folder/$file")).documentElement.childNodes
            for (index in 0 until nodes.length) {
                val node = nodes.item(index) as? Element ?: continue
                if (node.tagName !in listOf("string", "plurals")) continue
                val key = node.tagName + "/" + node.getAttribute("name")
                val values = mutableMapOf<String, String>()
                if (node.tagName == "string") {
                    values["other"] = node.textContent
                } else {
                    val items = node.getElementsByTagName("item")
                    for (i in 0 until items.length) {
                        val item = items.item(i) as Element
                        val quantity = item.getAttribute("quantity")
                        assertNull("$folder duplicate $key/$quantity", values.put(quantity, item.textContent))
                    }
                    val required = if (folder == "values") setOf("one", "other")
                        else setOf("one", "few", "many", "other")
                    assertEquals("$folder/$key", required, values.keys)
                }
                values.forEach { (quantity, text) -> assertTrue("$folder/$key/$quantity", text.isNotBlank()) }
                assertNull("$folder duplicate $key", result.put(key, values))
            }
        }
        return result
    }

    private fun arguments(text: String) = placeholder.findAll(text).map { it.value }.sorted().toList()

    @Test fun allLocalesMatchEnglishKeysAndFormatArguments() {
        val english = read("values")
        for (folder in listOf("values-ru", "values-uk")) {
            val translated = read(folder)
            assertEquals(folder, english.keys, translated.keys)
            translated.forEach { (key, forms) ->
                val base = english.getValue(key)
                forms.forEach { (quantity, text) ->
                    val reference = base[quantity] ?: base.getValue("other")
                    assertEquals("$folder/$key/$quantity", arguments(reference), arguments(text))
                }
            }
        }
    }

    @Test fun launcherAndAchievementsLabelsUseTheExpectedLanguage() {
        fun checkLabels(folder: String, appName: String, achievements: String) {
            val texts = read(folder)
            assertEquals(folder, appName, texts.getValue("string/app_name").values.single())
            assertEquals(folder, achievements, texts.getValue("string/scores").values.single())
        }
        checkLabels("values", "City Chain", "Achievements")
        checkLabels("values-ru", "Города", "Достижения")
        checkLabels("values-uk", "Міста", "Досягнення")
    }
}
