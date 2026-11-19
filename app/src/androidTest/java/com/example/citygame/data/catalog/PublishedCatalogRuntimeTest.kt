package com.example.citygame.data.catalog

import androidx.test.platform.app.InstrumentationRegistry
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
            } finally { view.close() }
            assertFalse(view.ownsPayload);assertEquals(0,provider.retainedViewCount)
        }
    }
    @Test fun partialAndLegacyPublishedEnvelopesAreRejected() = SmallCatalog.withFile { _,manifest ->
        for(change in listOf("schema_version" to "1","format_version" to "1","languages" to "ru,en")) {
            assertThrows(IllegalArgumentException::class.java) { manifest.copy(metadata=manifest.metadata+change) }
        }
    }
}
