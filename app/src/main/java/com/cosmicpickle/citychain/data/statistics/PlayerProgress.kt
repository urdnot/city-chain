package com.cosmicpickle.citychain.data.statistics

import com.cosmicpickle.citychain.domain.model.Difficulty

data class AchievementProgress(val amount: Long = 0, val earned: Boolean = false) {
    init { require(amount >= 0) }
}

data class PlayerProgress(
    val totalXp: Long = 0,
    val sessions: Map<Difficulty, Long> = emptyMap(),
    val achievements: Map<String, AchievementProgress> = emptyMap(),
    val modeStatistics: Map<Difficulty, ModeStatistics> = emptyMap(),
    val earnedOrder: List<String> = emptyList(),
) {
    init {
        require(totalXp >= 0 && sessions.values.all { it >= 0 })
        require(achievements.keys.all { it.matches(Regex("[a-zA-Z0-9_-]+")) })
    }

    fun sessionsFor(difficulty: Difficulty): Long = sessions[difficulty] ?: 0

    fun statisticsFor(difficulty: Difficulty): ModeStatistics = modeStatistics[difficulty] ?: ModeStatistics()
}

internal enum class AchievementState { Earned, Started, Hidden }

internal data class AchievementCard(
    val definition: AchievementDefinition,
    val progress: AchievementProgress,
) {
    val state: AchievementState
        get() = when {
            progress.earned -> AchievementState.Earned
            definition.goal != null && progress.amount > 0 -> AchievementState.Started
            else -> AchievementState.Hidden
        }

    val visibleAmount: Long?
        get() = definition.goal?.takeUnless { state == AchievementState.Hidden }?.let {
            if (progress.earned) it else minOf(progress.amount, it)
        }

    val fraction: Float? get() = visibleAmount?.let { it.toFloat() / requireNotNull(definition.goal) }
}

internal fun AchievementDefinition.progressAt(
    achievements: Map<String, AchievementProgress>,
    level: Int,
): AchievementProgress {
    if (metric != Metric.Level) return achievements[id] ?: AchievementProgress()
    if (level <= 1) return AchievementProgress()
    val target = requireNotNull(goal)
    return AchievementProgress(minOf(level.toLong(), target), level >= target)
}

internal fun PlayerProgress.cards(level: Int): List<AchievementCard> {
    val groups = achievementCatalog.map { AchievementCard(it, it.progressAt(achievements, level)) }
        .groupBy { it.state }
    // Both sorts are stable, so ties and awards without a known position retain catalog order.
    val started = groups[AchievementState.Started].orEmpty().sortedWith { a, b ->
        // Compare exact ratios. Both the visible amounts and the goals are bounded by the catalog.
        val left = requireNotNull(a.visibleAmount) * requireNotNull(b.definition.goal)
        val right = requireNotNull(b.visibleAmount) * requireNotNull(a.definition.goal)
        right.compareTo(left)
    }
    val positions = earnedOrder.distinct().withIndex().associate { it.value to it.index }
    val earned = groups[AchievementState.Earned].orEmpty().sortedBy { positions[it.definition.id] ?: Int.MAX_VALUE }
    return started + earned + groups[AchievementState.Hidden].orEmpty()
}

internal fun newlyEarnedAchievementIds(
    previous: Map<String, AchievementProgress>,
    previousLevel: Int,
    current: Map<String, AchievementProgress>,
    currentLevel: Int,
): List<String> = achievementCatalog.mapNotNull { definition ->
    definition.id.takeIf {
        definition.progressAt(current, currentLevel).earned && !definition.progressAt(previous, previousLevel).earned
    }
}
