package com.cosmicpickle.citychain.data.catalog

import androidx.test.platform.app.InstrumentationRegistry
import com.cosmicpickle.citychain.domain.catalog.AICandidateQuery
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.domain.search.CityNameResolver
import com.cosmicpickle.citychain.domain.search.NameResolution
import org.junit.Assert.*
import org.junit.Test

class PublishedCatalogRuntimeTest {
    @Test fun currentAssetRussianEnglishUkrainianViewsRelease() {
        val provider=AndroidCatalogProvider(InstrumentationRegistry.getInstrumentation().targetContext)
        for((language,key) in listOf(GameLanguage.Russian to "москва",GameLanguage.English to "london",GameLanguage.Ukrainian to "київ")) {
            assertEquals(0,provider.retainedViewCount)
            val view=provider.getOrOpen(language)
            try {
                assertTrue(view.ownsPayload)
                assertTrue(view.playerLookup.findExact(key).isNotEmpty())
                assertEquals(language,view.playerLookup.language)
                val (homonym, excluded, retained) = when (language) {
                    GameLanguage.Russian -> Triple("подгорное", "508362", "1494790")
                    GameLanguage.Ukrainian -> Triple("подгорне", "508362", "1494790")
                    GameLanguage.English -> Triple("akhisar", "752489", "324698")
                    else -> error("Unexpected catalog language")
                }
                val matches = view.playerLookup.findExact(homonym).map { it.name.cityId }
                assertTrue(retained in matches)
                assertFalse(excluded in matches)
                val correction = CityNameResolver(view.playerLookup).resolve(homonym + homonym.last())
                assertTrue(correction is NameResolution.Fuzzy)
                val suggested = (correction as NameResolution.Fuzzy).candidates.map { it.name.cityId }
                assertTrue(retained in suggested)
                assertFalse(excluded in suggested)
                assertNull(view.gameplayLookup.find(excluded))
                val totals = when (language) {
                    GameLanguage.English -> listOf(315, 2743, 31503)
                    GameLanguage.Russian -> listOf(375, 3016, 34609)
                    GameLanguage.Ukrainian -> listOf(318, 2399, 34609)
                    else -> error("Unexpected catalog language")
                }
                totals.forEachIndexed { index, expected ->
                    val ids = mutableSetOf<String>()
                    view.aiStore.visitCandidates(AICandidateQuery(null, index + 1)) { candidate ->
                        assertTrue(candidate.data.difficulty in 1..(index + 1))
                        assertTrue(ids.add(candidate.cityId))
                    }
                    assertFalse(excluded in ids)
                    assertEquals(expected, ids.size)
                }
            } finally { view.close() }
            assertFalse(view.ownsPayload);assertEquals(0,provider.retainedViewCount)
        }
    }
    @Test fun partialAndLegacyPublishedEnvelopesAreRejected() = SmallCatalog.withFile { _,manifest ->
        for(change in listOf("schema_version" to "2","format_version" to "2","schema_version" to "1","format_version" to "1","languages" to "ru,en")) {
            assertThrows(IllegalArgumentException::class.java) { manifest.copy(metadata=manifest.metadata+change) }
        }
    }
}
