package com.cosmicpickle.citychain.data.statistics

import com.cosmicpickle.citychain.domain.model.Difficulty
import org.junit.Assert.*
import org.junit.Test

class PlayerProgressTest {
    @Test fun initialProgressIsIndependentOfGameScores() {
        val progress = PlayerProgress()
        assertEquals(0L, progress.totalXp)
        assertTrue(Difficulty.entries.all { progress.sessionsFor(it) == 0L })
        assertEquals(10, progress.cards().size)
        assertEquals(10, progress.cards().map { it.definition.id }.toSet().size)
        assertTrue(progress.cards().all { it.state == AchievementState.Hidden && it.fraction == null })
    }

    @Test fun sortByStateAndPreserveCompleteProgress() {
        val definitions = listOf(
            AchievementDefinition("hidden", 0, 0), AchievementDefinition("started", 0, 0, 10),
            AchievementDefinition("earned", 0, 0, 10), AchievementDefinition("second", 0, 0, 5),
        )
        val progress = PlayerProgress(1000, achievements = mapOf(
            "started" to AchievementProgress(3), "earned" to AchievementProgress(1, true),
            "second" to AchievementProgress(6),
        ))
        val cards = progress.cards(definitions)
        assertEquals(listOf("earned", "started", "second", "hidden"), cards.map { it.definition.id })
        assertEquals(listOf(1f, .3f, 1f, null), cards.map { it.fraction })
    }
}
