package com.cosmicpickle.citychain.data.statistics

import com.cosmicpickle.citychain.domain.model.Difficulty

data class ModeStatistics(
    val starts: Long = 0,
    val wins: Long = 0,
    val points: Long = 0,
    val activeNanos: Long = 0,
    val cities: Long = 0,
    val noLifeLossWins: Long = 0,
    val damage: Long = 0,
    val attacks: Long = 0,
    val matches: Long = 0,
    val endingShields: Long = 0,
    val lengthShields: Long = 0,
    val countryShields: Long = 0,
    val shieldRemovalNanos: Long = 0,
    val timedShieldCount: Long = 0,
) {
    val averageShieldRemovalNanos: Long?
        get() = if (timedShieldCount > 0) shieldRemovalNanos / timedShieldCount else null

    internal fun addFinalized(party: ModeSessionResult, reward: SessionReward): ModeStatistics {
        val won = reward.outcome == SessionOutcome.Victory
        return copy(
            wins = wins + if (won) 1 else 0,
            points = Math.addExact(points, reward.score),
            activeNanos = Math.addExact(activeNanos, party.activeNanos),
            cities = Math.addExact(cities, party.cities),
            noLifeLossWins = noLifeLossWins + if (won && party.mode == Difficulty.Medium && party.noLifeLost) 1 else 0,
            damage = Math.addExact(damage, party.damage),
            attacks = Math.addExact(attacks, party.attacks),
            matches = Math.addExact(matches, party.matches),
            endingShields = Math.addExact(endingShields, party.endingShields),
            lengthShields = Math.addExact(lengthShields, party.lengthShields),
            countryShields = Math.addExact(countryShields, party.countryShields),
            shieldRemovalNanos = Math.addExact(shieldRemovalNanos, party.shieldRemovalNanos),
            timedShieldCount = Math.addExact(timedShieldCount, party.timedShieldCount),
        )
    }
}

internal data class ModeSessionResult(
    val mode: Difficulty,
    val generation: Long,
    val activeNanos: Long,
    val cities: Long,
    val noLifeLost: Boolean,
    val damage: Long,
    val attacks: Long,
    val matches: Long,
    val endingShields: Long,
    val lengthShields: Long,
    val countryShields: Long,
    val shieldRemovalNanos: Long,
    val timedShieldCount: Long,
)
