package com.cosmicpickle.citychain.data.statistics

import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.domain.model.Difficulty

data class AchievementProgress(val amount: Long = 0, val earned: Boolean = false) {
    init { require(amount >= 0) }
}

data class PlayerProgress(
    val totalXp: Long = 0,
    val sessions: Map<Difficulty, Long> = emptyMap(),
    val achievements: Map<String, AchievementProgress> = emptyMap(),
    val modeStatistics: Map<Difficulty, ModeStatistics> = emptyMap(),
) {
    init {
        require(totalXp >= 0 && sessions.values.all { it >= 0 })
        require(achievements.keys.all { it.matches(Regex("[a-zA-Z0-9_-]+")) })
    }

    fun sessionsFor(difficulty: Difficulty): Long = sessions[difficulty] ?: 0

    fun statisticsFor(difficulty: Difficulty): ModeStatistics = modeStatistics[difficulty] ?: ModeStatistics()
}

internal data class AchievementDefinition(
    val id: String,
    val description: Int,
    val icon: Int,
    val goal: Long? = null,
) {
    init { require(goal == null || goal > 0) }
}

internal enum class AchievementState { Earned, Started, Hidden }

internal data class AchievementCard(
    val definition: AchievementDefinition,
    val progress: AchievementProgress,
) {
    val state: AchievementState
        get() = when {
            progress.earned -> AchievementState.Earned
            progress.amount > 0 -> AchievementState.Started
            else -> AchievementState.Hidden
        }

    val fraction: Float?
        get() = definition.goal?.let { goal ->
            if (progress.earned) 1f else (progress.amount.toDouble() / goal).coerceIn(0.0, 1.0).toFloat()
        }
}

internal val placeholderAchievements = (1..10).map {
    AchievementDefinition("test_${it.toString().padStart(2, '0')}", R.string.progress_test_achievement, R.drawable.ic_achievement_locked)
}

internal fun PlayerProgress.cards(definitions: List<AchievementDefinition> = placeholderAchievements): List<AchievementCard> =
    definitions.map { AchievementCard(it, achievements[it.id] ?: AchievementProgress()) }.sortedBy { it.state }
