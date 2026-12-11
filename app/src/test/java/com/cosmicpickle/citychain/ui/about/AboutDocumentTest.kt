package com.cosmicpickle.citychain.ui.about

import com.cosmicpickle.citychain.domain.model.GameLanguage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.xpath.XPathFactory

class AboutDocumentTest {
    @Test fun suppliedTranslationsPreserveTextStrongAndAttributionLinks() {
        val licenseUrl = "https://creativecommons.org/licenses/by/4.0/"
        val policyUrl = javaClass.getResourceAsStream("/link.xml")!!.use {
            val xml = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it)
            XPathFactory.newInstance().newXPath().evaluate("/resources/string[@name='url_privacy_policy']", xml)
        }
        val labels = mapOf("ru" to "Политика конфиденциальности", "en" to "Privacy Policy", "uk" to "Політика конфіденційності")
        val titles = mapOf("ru" to "Города", "en" to "City Chain", "uk" to "Міста")
        for ((code, label) in labels) {
            val title = titles.getValue(code)
            val raw = javaClass.getResourceAsStream("/about-$code.md")!!.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val document = parseAboutMarkdown(raw)
            assertEquals(5, document.paragraphs.size)
            assertEquals(label, document.paragraphs.last().text)
            val plain = document.paragraphs.joinToString("\n\n") { it.text }
            val expected = raw.replace("\r\n", "\n").trim().replace("**$title**", title)
                .replace("[GeoNames](https://www.geonames.org/)", "GeoNames")
                .replace("[CC BY 4.0]($licenseUrl)", "CC BY 4.0")
                .replace("[$label]($policyUrl)", label)
            assertEquals(expected, plain)
            assertFalse(plain.contains(licenseUrl))
            assertFalse(plain.contains(policyUrl))
            assertTrue(document.paragraphs.first().text.startsWith("$title "))
            assertEquals(AboutSpan(0, title.length), document.paragraphs.first().spans.single())
            val links = document.paragraphs.flatMap { p -> p.spans.filter { it.url != null }.map { p.text.substring(it.start, it.endExclusive) to it.url } }
            assertEquals(listOf("GeoNames" to "https://www.geonames.org/", "CC BY 4.0" to licenseUrl, label to policyUrl), links)
        }
    }

    @Test fun unicodeBlankLinesAndUnmatchedMarkersRemainReadable() {
        val parsed = parseAboutMarkdown("**Київ** і ґанок.\r\n \r\n[Дані](https://www.geonames.org/) — текст.\r\n\r\n**без пари та [без посилання]")
        assertEquals(listOf("Київ і ґанок.", "Дані — текст.", "**без пари та [без посилання]"), parsed.paragraphs.map { it.text })
        assertEquals("Київ", parsed.paragraphs[0].text.substring(0, parsed.paragraphs[0].spans.single().endExclusive))
        assertTrue(parsed.paragraphs.last().spans.isEmpty())
        assertTrue(parseAboutMarkdown(" \r\n ").paragraphs.isEmpty())
    }

    @Test fun loaderReadsCorrectUtf8SourcesOffCallerThread() = runBlocking {
        val caller = Thread.currentThread()
        val paths = mutableListOf<String>()
        val loader = AboutDocumentLoader { path ->
            assertNotSame(caller, Thread.currentThread())
            paths.add(path)
            javaClass.getResourceAsStream("/" + path.substringAfter('/'))!!.bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
        for (language in listOf(GameLanguage.Russian, GameLanguage.English, GameLanguage.Ukrainian)) {
            assertEquals(5, loader.load(language).paragraphs.size)
        }
        assertEquals(listOf("about/about-ru.md", "about/about-en.md", "about/about-uk.md"), paths)
    }

    @Test fun loaderPropagatesReadFailureForScreenRetry() = runBlocking {
        try {
            AboutDocumentLoader { throw IOException("missing asset") }.load(GameLanguage.Russian)
            fail("Expected read failure")
        } catch (expected: IOException) { assertEquals("missing asset", expected.message) }
    }
}
