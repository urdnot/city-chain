package com.cosmicpickle.citychain.data.catalog

import com.cosmicpickle.citychain.domain.ai.testScoreTargets
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.catalog.AICandidateQuery
import com.cosmicpickle.citychain.testing.syntheticCatalogProfiles
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

class MultilanguageCatalogTest {
    private fun fixture(action: (File,CatalogManifest) -> Unit) {
        val ins=InstrumentationRegistry.getInstrumentation()
        val file=File(ins.targetContext.cacheDir,"mixed-${UUID.randomUUID()}.sqlite")
        try {
            ins.context.assets.open("synthetic-mixed.sqlite").use { source -> file.outputStream().use { source.copyTo(it) } }
            val json=ins.context.assets.open("synthetic-mixed-manifest.json").bufferedReader().use { JSONObject(it.readText()) }
            action(file,CatalogManifest.parse(json))
        } finally { file.delete() }
    }

    @Test fun selectedViewsRemainIndependentAndShareOnlyVerifiedFile() = fixture { file,manifest ->
        val directory=File(file.parentFile,"views-${UUID.randomUUID()}")
        val source=TestCatalogSource(file,manifest)
        val provider=AndroidCatalogProvider(CatalogInstaller(directory,source,syntheticCatalogProfiles()))
        val ru=provider.getOrOpen(GameLanguage.Russian)
        val other=provider.getOrOpen(GameLanguage.English)
        try {
            assertSame(ru,provider.getOrOpen(GameLanguage.Russian))
            assertSame(other,provider.getOrOpen(GameLanguage.English))
            assertNotSame(ru.repository,other.repository)
            assertEquals(ru.databaseFile,other.databaseFile)
            assertNotNull(ru.gameplayLookup.find("1")); assertNotNull(ru.gameplayLookup.find("2")); assertNull(ru.gameplayLookup.find("3"))
            assertNull(other.gameplayLookup.find("1")); assertNotNull(other.gameplayLookup.find("2")); assertNotNull(other.gameplayLookup.find("3"))
            assertEquals("1",ru.playerLookup.findExact("москва").single().name.cityId)
            assertEquals("2",other.playerLookup.findExact("москва").single().name.cityId)
            assertTrue(ru.playerLookup.findExact("qxxq").isEmpty())
            assertEquals("2",other.playerLookup.findSimilar("qxx",1,null).single().name.cityId)
            assertNull(ru.gameplayLookup.find("3")); assertNotNull(other.gameplayLookup.find("3"))
            assertEquals("Россия",ru.read { ru.repository.loadCities(listOf("2")).getValue("2").city }.countryNames["ru"])
            assertEquals("Qxxz",other.read { other.repository.loadCities(listOf("2")).getValue("2").city }.countryNames["en"])
            val ids=mutableListOf<String>()
            other.aiStore.visitCandidates(AICandidateQuery(null,3)) { ids.add(it.cityId); assertEquals(GameLanguage.English,it.data.language) }
            assertEquals(setOf("2","3"),ids.toSet())
            assertEquals(GameLanguage.English,other.sessionConfig(Difficulty.Easy).language)
            val engine=other.newEngine(testScoreTargets, com.cosmicpickle.citychain.domain.ai.RandomSource { 0.999999 })
            assertTrue(engine.startSession(com.cosmicpickle.citychain.domain.engine.CommandHeader("mixed-start","mixed-session",0),
                other.sessionConfig(Difficulty.Easy)) is com.cosmicpickle.citychain.domain.engine.EngineResult.Applied)
            assertEquals(GameLanguage.English,engine.snapshot()!!.config.language)
            ru.close()
            assertFalse(ru.ownsPayload)
            assertEquals(1,provider.retainedViewCount)
            assertEquals("3",other.playerLookup.findExact("xqqx").single().name.cityId)
            other.close()
            assertFalse(other.ownsPayload)
            assertEquals(0,provider.retainedViewCount)
            provider.getOrOpen(GameLanguage.English).use { reopened ->
                assertNotSame(other,reopened)
                assertEquals("3",reopened.playerLookup.findExact("xqqx").single().name.cityId)
            }
            provider.getOrOpen(GameLanguage.Russian).use { reopened ->
                assertEquals("1",reopened.playerLookup.findExact("москва").single().name.cityId)
            }
            assertEquals(0,provider.retainedViewCount)
            provider.getOrOpen(GameLanguage.Ukrainian).use { ukrainian ->
                assertTrue(ukrainian.playerLookup.findExact("київ").isNotEmpty())
            }
            assertThrows(IllegalArgumentException::class.java) { provider.getOrOpen(GameLanguage.Spanish) }
        } finally { ru.close();other.close();directory.deleteRecursively() }
    }

    @Test fun envelopeRejectsUnknownFormatFileAndInconsistentLanguageCounts() = fixture { _,manifest ->
        assertThrows(IllegalArgumentException::class.java) { manifest.copy(sha256="wrong") }
        assertThrows(IllegalArgumentException::class.java) { manifest.copy(canonical=manifest.cities) }
        assertThrows(IllegalArgumentException::class.java) { manifest.copy(metadata=manifest.metadata+("language.en.count.names" to "999")) }
        val ins=InstrumentationRegistry.getInstrumentation()
        val raw=ins.context.assets.open("synthetic-mixed-manifest.json").bufferedReader().use { it.readText() }
        val extraLevel = JSONObject(raw).apply { getJSONObject("difficulty_canonical").put("4", 0) }
        val extraLanguageLevel = JSONObject(raw).apply {
            getJSONObject("languages").getJSONObject("ru").getJSONObject("difficulty_canonical").put("4", 0)
        }
        for (invalid in listOf(extraLevel, extraLanguageLevel, JSONObject(raw).put("format_version",99),JSONObject(raw).put("file","../other.sqlite")))
            assertThrows(IllegalArgumentException::class.java) { CatalogManifest.parse(invalid) }
    }
}
