package com.cosmicpickle.citychain.data.statistics

import android.content.res.Resources
import com.cosmicpickle.citychain.R
import kotlin.math.pow
import kotlin.math.roundToLong

internal data class ExperienceLevel(
    val level: Int,
    val rankIndex: Int,
    val earnedInLevel: Long,
    val requiredForLevel: Long?,
) {
    val remainingXp: Long? get() = requiredForLevel?.minus(earnedInLevel)
    val fraction: Float get() = requiredForLevel?.let { (earnedInLevel.toDouble() / it).toFloat() } ?: 1f
}

internal class ExperienceRules(
    baseXp: Int,
    val initialLevel: Int,
    val maxLevel: Int,
    earlyGrowth: Double,
    lateGrowth: Double,
    transitionLevel: Int,
    roundingStep: Int,
) {
    init {
        require(initialLevel == 1 && maxLevel in 1..100)
        require(baseXp > 0 && roundingStep > 0 && transitionLevel >= initialLevel)
        require(earlyGrowth.isFinite() && earlyGrowth >= 1 && lateGrowth.isFinite() && lateGrowth >= 1)
    }

    val thresholds: List<Long> = buildList {
        add(0L)
        for (level in initialLevel until maxLevel) {
            val cost = baseXp * earlyGrowth.pow(minOf(level - 1, transitionLevel - 1)) *
                lateGrowth.pow(maxOf(0, level - transitionLevel))
            require(cost.isFinite())
            val rounded = Math.multiplyExact((cost / roundingStep).roundToLong(), roundingStep.toLong())
            require(rounded > 0)
            add(Math.addExact(last(), rounded))
        }
    }

    fun at(xp: Long): ExperienceLevel {
        require(xp >= 0)
        val index = thresholds.indexOfLast { it <= xp }
        val level = initialLevel + index
        val rank = level / 10
        val start = thresholds[index]
        val required = thresholds.getOrNull(index + 1)?.minus(start)
        return ExperienceLevel(level, rank, if (required == null) 0 else xp - start, required)
    }

    companion object {
        fun from(resources: Resources) = ExperienceRules(
            resources.getInteger(R.integer.progression_base_xp),
            resources.getInteger(R.integer.progression_initial_level),
            resources.getInteger(R.integer.progression_max_level),
            resources.getString(R.string.progression_growth_early).toDouble(),
            resources.getString(R.string.progression_growth_late).toDouble(),
            resources.getInteger(R.integer.progression_growth_transition_level),
            resources.getInteger(R.integer.progression_rounding_step),
        )
    }
}
