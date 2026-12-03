package com.example.citygame.data.catalog

import androidx.test.platform.app.InstrumentationRegistry
import com.example.citygame.domain.catalog.AICandidateQuery
import com.example.citygame.domain.model.GameLanguage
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
                val totals = when (language) {
                    GameLanguage.English -> listOf(315, 2750, 31717)
                    GameLanguage.Russian -> listOf(375, 3020, 34831)
                    GameLanguage.Ukrainian -> listOf(318, 2400, 34831)
                    else -> error("Unexpected catalog language")
                }
                totals.forEachIndexed { index, expected ->
                    val ids = mutableSetOf<String>()
                    view.aiStore.visitCandidates(AICandidateQuery(null, index + 1)) { candidate ->
                        assertTrue(candidate.data.difficulty in 1..(index + 1))
                        assertTrue(ids.add(candidate.cityId))
                    }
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
