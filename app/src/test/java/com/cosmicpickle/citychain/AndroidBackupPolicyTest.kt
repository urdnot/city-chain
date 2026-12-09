package com.cosmicpickle.citychain

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element

class AndroidBackupPolicyTest {
    private val main = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }
    private val android = "http://schemas.android.com/apk/res/android"
    private val domains = setOf(
        "root", "file", "database", "sharedpref", "external",
        "device_root", "device_file", "device_database", "device_sharedpref",
    )

    private fun xml(path: String) = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    }.newDocumentBuilder().parse(main.resolve(path)).documentElement

    private fun Element.children() =
        (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }

    private fun assertExcluded(section: Element) {
        val rules = section.children()
        val excluded = rules.map { rule ->
            assertEquals(section.tagName, "exclude", rule.tagName)
            assertEquals(section.tagName, ".", rule.getAttribute("path"))
            rule.getAttribute("domain")
        }
        assertEquals(section.tagName, domains, excluded.toSet())
    }

    @Test fun manifestDisablesBackupAndReferencesBothRuleFormats() {
        val app = xml("AndroidManifest.xml").children().single { it.tagName == "application" }
        assertEquals("false", app.getAttributeNS(android, "allowBackup"))
        assertEquals("@xml/backup_rules", app.getAttributeNS(android, "fullBackupContent"))
        assertEquals("@xml/data_extraction_rules", app.getAttributeNS(android, "dataExtractionRules"))
    }

    @Test fun legacyBackupExcludesEveryDomain() {
        val root = xml("res/xml/backup_rules.xml")
        assertEquals("full-backup-content", root.tagName)
        assertExcluded(root)
    }

    @Test fun cloudAndDeviceTransferIndependentlyExcludeEveryDomain() {
        val root = xml("res/xml/data_extraction_rules.xml")
        assertEquals("data-extraction-rules", root.tagName)
        val sections = root.children()
        assertEquals(listOf("cloud-backup", "device-transfer"), sections.map { it.tagName }.sorted())
        sections.forEach(::assertExcluded)
    }
}
