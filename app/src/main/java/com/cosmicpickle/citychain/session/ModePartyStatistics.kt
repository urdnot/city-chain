package com.cosmicpickle.citychain.session

import com.cosmicpickle.citychain.data.statistics.ModeSessionResult
import com.cosmicpickle.citychain.data.statistics.PartyAchievements
import com.cosmicpickle.citychain.domain.model.BattleShield
import com.cosmicpickle.citychain.domain.model.GameSession
import com.cosmicpickle.citychain.domain.model.HistoryActionOrigin
import com.cosmicpickle.citychain.domain.model.Move

internal data class ModePartyStatistics(
    val generation: Long,
    val activeNanos: Long = 0,
    val attacks: Long = 0,
    val matches: Long = 0,
    val lastShieldRemovedAtNanos: Long? = null,
    val achievements: PartyAchievements? = null,
) {
    init {
        require(generation >= 0 && activeNanos >= 0 && attacks >= 0 && matches in 0..attacks)
        require(lastShieldRemovedAtNanos == null || lastShieldRemovedAtNanos in 0..activeNanos)
    }

    fun accept(previous: GameSession?, next: GameSession, move: Move, elapsed: Long): ModePartyStatistics {
        val before = previous?.battle ?: return this
        val after = next.battle ?: return this
        if (!move.isIndependentAnswer || before.health == 0 || next.revision <= previous.revision) return this
        val shieldRemoved = after.removed > before.removed
        return copy(activeNanos = elapsed, attacks = attacks + 1,
            matches = matches + if (move.gameLetter in before.attackEndings) 1 else 0,
            lastShieldRemovedAtNanos = if (shieldRemoved) elapsed else lastShieldRemovedAtNanos)
    }

    fun result(session: GameSession): ModeSessionResult {
        val battle = session.battle
        val removed = battle?.shields?.take(battle.removed).orEmpty()
        return ModeSessionResult(
            mode = session.config.difficulty,
            generation = generation,
            activeNanos = activeNanos,
            cities = session.history.moves.count(Move::isIndependentAnswer).toLong(),
            noLifeLost = session.actions.history.none { it.origin == HistoryActionOrigin.LifeLost },
            damage = (battle?.let { it.maximumHealth - it.health } ?: 0).toLong(),
            attacks = attacks,
            matches = matches,
            endingShields = removed.count { it is BattleShield.Ending }.toLong(),
            lengthShields = removed.count { it is BattleShield.Length }.toLong(),
            countryShields = removed.count { it is BattleShield.Country }.toLong(),
            // Consecutive removal intervals sum to the active time at the last removal.
            shieldRemovalNanos = lastShieldRemovedAtNanos ?: 0,
            timedShieldCount = if (lastShieldRemovedAtNanos != null) removed.size.toLong() else 0,
        )
    }
}

internal class ModeActiveClock {
    private var elapsed = 0L
    private var runningSince: Long? = null

    fun restore(savedNanos: Long) {
        elapsed = savedNanos
        runningSince = null
    }

    fun duration(now: Long): Long = elapsed + (runningSince?.let { now - it } ?: 0L)

    fun update(running: Boolean, now: Long) {
        if (running == (runningSince != null)) return
        elapsed = duration(now)
        runningSince = now.takeIf { running }
    }
}
