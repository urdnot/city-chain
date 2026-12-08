package com.cosmicpickle.citychain.domain.language

import com.cosmicpickle.citychain.domain.model.GameLanguage
import org.junit.Assert.*
import org.junit.Test

class GameLanguageProfilesTest {
    @Test fun stableCodesAndAvailabilityAreIndependent() {
        assertEquals(listOf("ru", "uk", "en", "es"), GameLanguage.entries.map { it.code })
        for (language in GameLanguage.entries) assertEquals(language, GameLanguage.fromCode(language.code))
        for (code in listOf(null, "", "Russian", "RU", "fr", "1")) assertNull(GameLanguage.fromCode(code))
        assertEquals(listOf(GameLanguage.Russian, GameLanguage.English, GameLanguage.Ukrainian), GameLanguageProfiles.production.languages)
        assertSame(GameLanguageProfiles.ukrainian, GameLanguageProfiles.production.find(GameLanguage.Ukrainian))
        assertThrows(UnsupportedGameLanguage::class.java) { GameLanguageProfiles.production.require(GameLanguage.Spanish) }
    }

    @Test fun versionsDuplicatesAndRegistryOrderAreExplicit() {
        val ru = GameLanguageProfiles.russian
        val other = ru.copy(language = GameLanguage.Spanish, rulesVersion = "fixture-rules")
        val registry = GameLanguageRegistry(listOf(other, ru))
        assertEquals(listOf(GameLanguage.Spanish, GameLanguage.Russian), registry.languages)
        assertSame(other, registry.require(GameLanguage.Spanish, "fixture-rules", ru.normalizationVersion))
        assertThrows(IllegalArgumentException::class.java) { registry.require(GameLanguage.Spanish, ru.rulesVersion) }
        assertThrows(IllegalArgumentException::class.java) { registry.require(GameLanguage.Russian, normalizationVersion = "other") }
        assertThrows(IllegalArgumentException::class.java) { GameLanguageRegistry(listOf(ru, ru)) }
    }
}
