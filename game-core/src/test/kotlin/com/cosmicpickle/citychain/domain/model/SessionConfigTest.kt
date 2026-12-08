package com.cosmicpickle.citychain.domain.model

import org.junit.Assert.*
import org.junit.Test

class SessionConfigTest {
    @Test fun supportsEachExistingDifficultyWithoutChangingTheSelectedConfig() {
        Difficulty.entries.forEach { difficulty ->
            val config = SessionConfig(GameLanguage.Russian, difficulty, "rules-1", "catalog-1")
            assertEquals(difficulty, config.difficulty)
            assertEquals(GameLanguage.Russian, config.language)
        }
    }

    @Test fun rejectsBlankVersionsAndSessionIdentifiers() {
        listOf("", " ", "\t\n").forEach { blank ->
            assertThrows(IllegalArgumentException::class.java) {
                SessionConfig(GameLanguage.Russian, Difficulty.Easy, blank, "catalog-1")
            }
            assertThrows(IllegalArgumentException::class.java) {
                SessionConfig(GameLanguage.Russian, Difficulty.Easy, "rules-1", blank)
            }
            assertThrows(IllegalArgumentException::class.java) { requireSessionId(blank) }
        }
    }
}
