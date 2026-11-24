package com.example.citygame.ui.about

import com.example.citygame.domain.model.GameLanguage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class AboutDocumentTest {
    @Test fun suppliedTranslationsPreserveTextStrongAndSourceLink() {
        for (code in listOf("ru", "en", "uk")) {
            val raw = javaClass.getResourceAsStream("/about-$code.md")!!.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val document = parseAboutMarkdown(raw)
            assertEquals(4, document.paragraphs.size)
            val plain = document.paragraphs.joinToString("\n\n") { it.text }
            val expected = raw.replace("\r\n", "\n").trim().replace("**City Chain**", "City Chain")
                .replace("[GeoNames](https://www.geonames.org/)", "GeoNames")
            assertEquals(expected, plain)
            assertEquals(AboutSpan(0, 10), document.paragraphs.first().spans.single())
            val links = document.paragraphs.flatMap { p -> p.spans.filter { it.url != null }.map { p.text.substring(it.start, it.endExclusive) to it.url } }
            assertEquals(listOf("GeoNames" to "https://www.geonames.org/"), links)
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
            assertEquals(4, loader.load(language).paragraphs.size)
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
